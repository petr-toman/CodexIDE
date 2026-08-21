package org.codexide;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.audio.AudioTranscriptionClient;
import org.codexide.audio.AudioTranscriptionPreferences;
import org.codexide.audio.AudioTranscriptionSettings;
import org.codexide.audio.PushToTalkRecorder;

/** Coordinates microphone capture, transcription and insertion into one chat composer. */
final class PushToTalkController {

    enum State {
        IDLE, RECORDING, TRANSCRIBING
    }

    private static final Logger LOGGER = Logger.getLogger(PushToTalkController.class.getName());
    private static final int MAX_RECORDING_MILLIS = 60000;

    private final CodexChatComposite chat;
    private final PushToTalkRecorder recorder = new PushToTalkRecorder();
    private final AudioTranscriptionClient transcriptionClient = new AudioTranscriptionClient();
    private final ExecutorService audioExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(final Runnable runnable) {
            final Thread thread = new Thread(runnable, "codex-audio-transcription");
            thread.setDaemon(true);
            return thread;
        }
    });

    /** Guarded by {@code this}. */
    private State state = State.IDLE;
    private int recordingGeneration;

    PushToTalkController(final CodexChatComposite chat) {
        this.chat = chat;
    }

    synchronized State state() {
        return state;
    }

    void startRecording() {
        final AudioTranscriptionSettings settings = AudioTranscriptionPreferences.load();
        if (!settings.isConfigured()) {
            chat.postInfo("🎤 Configure Audio Transcription in Eclipse preferences before using push-to-talk.");
            return;
        }
        final int generation;
        synchronized (this) {
            if (state != State.IDLE) {
                return;
            }
            try {
                recorder.start(settings.audioInputDeviceId());
            } catch (final Exception ex) {
                LOGGER.log(Level.WARNING, "Unable to start push-to-talk recording", ex);
                chat.postInfo("🎤 Microphone unavailable: " + safeMessage(ex));
                return;
            }
            state = State.RECORDING;
            recordingGeneration++;
            generation = recordingGeneration;
        }
        publishState();
        chat.getDisplay().timerExec(MAX_RECORDING_MILLIS, new Runnable() {
            @Override
            public void run() {
                if (!chat.isDisposed() && isCurrentRecording(generation)) {
                    stopAndTranscribe();
                }
            }
        });
    }

    void stopAndTranscribe() {
        final AudioTranscriptionSettings settings;
        final int generation;
        synchronized (this) {
            if (state != State.RECORDING) {
                return;
            }
            settings = AudioTranscriptionPreferences.load();
            state = State.TRANSCRIBING;
            generation = recordingGeneration;
        }
        publishState();
        try {
            audioExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        final byte[] wav = recorder.stop();
                        if (wav.length <= 44) {
                            chat.postInfo("🎤 No audio was recorded.");
                            return;
                        }
                        final String transcript = transcriptionClient.transcribe(wav, settings);
                        chat.asyncExec(new Runnable() {
                            @Override
                            public void run() {
                                if (isCurrentTranscription(generation)) {
                                    chat.insertTranscription(transcript);
                                }
                            }
                        });
                    } catch (final InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        LOGGER.log(Level.FINE, "Push-to-talk transcription was interrupted", ex);
                        chat.postInfo("🎤 Transcription interrupted.");
                    } catch (final Exception ex) {
                        LOGGER.log(Level.WARNING, "Push-to-talk recording or transcription failed", ex);
                        chat.postInfo("🎤 Audio transcription failed: " + safeMessage(ex));
                    } finally {
                        final boolean publishIdle;
                        synchronized (PushToTalkController.this) {
                            publishIdle = recordingGeneration == generation;
                            if (publishIdle) {
                                state = State.IDLE;
                            }
                        }
                        if (publishIdle) {
                            publishState();
                        }
                    }
                }
            });
        } catch (final RejectedExecutionException ex) {
            recorder.cancel();
            synchronized (this) {
                state = State.IDLE;
            }
            publishState();
        }
    }

    void cancelCurrent() {
        synchronized (this) {
            recordingGeneration++;
            recorder.cancel();
            state = State.IDLE;
        }
        publishState();
    }

    void disposeQuietly() {
        synchronized (this) {
            recordingGeneration++;
            recorder.cancel();
            state = State.IDLE;
        }
        audioExecutor.shutdownNow();
    }

    private synchronized boolean isCurrentRecording(final int generation) {
        return state == State.RECORDING && recordingGeneration == generation;
    }

    private synchronized boolean isCurrentTranscription(final int generation) {
        return state == State.TRANSCRIBING && recordingGeneration == generation;
    }

    private void publishState() {
        final State current = state();
        chat.asyncExec(new Runnable() {
            @Override
            public void run() {
                chat.updatePushToTalkButton(current);
            }
        });
    }

    private static String safeMessage(final Exception error) {
        final String message = error.getMessage();
        return message == null || message.trim().isEmpty() ? error.getClass().getSimpleName() : message;
    }
}
