package org.codexide;

import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.audio.AudioCaptureLoop;
import org.codexide.audio.AudioPlaybackLoop;
import org.codexide.codex.model.RealtimeAudioChunk;
import org.codexide.json.JSONObject;

/**
 * Voice-mode session controller, one per {@link CodexChatComposite}: drives the EXPERIMENTAL
 * {@code thread/realtime/*} session (start/close via {@code RealtimeApi}) and owns the audio
 * pipeline ({@link AudioCaptureLoop} microphone → {@code appendAudio}; {@code outputAudio/delta} →
 * {@link AudioPlaybackLoop} speakers).
 *
 * <p>
 * State machine: {@code IDLE → STARTING → ACTIVE → CLOSING → IDLE}. Transitions run off the SWT
 * thread (start/close RPCs on the session executor, notifications on the transport reader thread);
 * the composite is only ever touched through {@code postInfo}/{@code asyncExec}. Echo mitigation is
 * half-duplex: the microphone is muted while the assistant audio is playing.
 */
final class RealtimeSessionController {

    enum State {
        IDLE, STARTING, ACTIVE, CLOSING
    }

    private static final Logger LOGGER = Logger.getLogger(RealtimeSessionController.class.getName());

    /** OpenAI realtime PCM16 default; the playback side follows the server chunks instead. */
    private static final int CAPTURE_SAMPLE_RATE = 24000;

    private final CodexUiSession session;
    private final CodexChatComposite chat;

    /** Guarded by {@code this}. */
    private State state = State.IDLE;
    private AudioCaptureLoop capture;
    private AudioPlaybackLoop playback;

    /** True while assistant audio is playing (drives the mic mute and the UI indicator). */
    private volatile boolean speaking;

    RealtimeSessionController(final CodexUiSession session, final CodexChatComposite chat) {
        this.session = session;
        this.chat = chat;
    }

    synchronized State state() {
        return state;
    }

    /** UI-triggered toggle: starts a session when idle, closes it otherwise. */
    void toggle() {
        final State current = state();
        if (current == State.IDLE) {
            startSession();
        } else if (current == State.ACTIVE) {
            stopSession();
        }
        // STARTING/CLOSING: ignore clicks while a transition is in flight.
    }

    private void startSession() {
        final String threadId = chat.threadId;
        if (threadId == null || session.client() == null) {
            return;
        }
        synchronized (this) {
            if (state != State.IDLE) {
                return;
            }
            state = State.STARTING;
        }
        publishState();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().realtime().start(threadId, null);
                    // ACTIVE is entered when thread/realtime/started arrives.
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to start the realtime session", ex);
                    chat.postInfo("🎤 Voice mode failed to start: " + ex.getMessage());
                    synchronized (RealtimeSessionController.this) {
                        state = State.IDLE;
                    }
                    publishState();
                }
            }
        });
    }

    private void stopSession() {
        final String threadId = chat.threadId;
        synchronized (this) {
            if (state != State.ACTIVE && state != State.STARTING) {
                return;
            }
            state = State.CLOSING;
            stopAudioLocked();
        }
        publishState();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().realtime().stop(threadId);
                    // IDLE is entered when thread/realtime/closed arrives.
                } catch (final Exception ex) {
                    LOGGER.log(Level.FINE, "Unable to stop the realtime session", ex);
                }
                // Whether or not the server answered, the local session is over.
                synchronized (RealtimeSessionController.this) {
                    state = State.IDLE;
                }
                publishState();
            }
        });
    }

    /** Composite dispose: stop the audio immediately and close the session best-effort. */
    void disposeQuietly() {
        final String threadId = chat.threadId;
        final boolean wasLive;
        synchronized (this) {
            wasLive = state == State.ACTIVE || state == State.STARTING;
            state = State.IDLE;
            stopAudioLocked();
        }
        if (wasLive && threadId != null && session.client() != null) {
            session.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        session.client().realtime().stop(threadId);
                    } catch (final Exception ex) {
                        LOGGER.log(Level.FINE, "Unable to stop the realtime session on dispose", ex);
                    }
                }
            });
        }
    }

    // ------------------------------------------------------------------
    // Notifications (transport reader thread, via UiListener)
    // ------------------------------------------------------------------

    void onStarted(final JSONObject params) {
        final String threadId = chat.threadId;
        synchronized (this) {
            if (state != State.STARTING && state != State.ACTIVE) {
                return;
            }
            state = State.ACTIVE;

            playback = new AudioPlaybackLoop(speaking -> onSpeakingChanged(speaking.booleanValue()), error -> onAudioError("Audio output error: " + error.getMessage()));
            playback.start();

            capture = new AudioCaptureLoop(CAPTURE_SAMPLE_RATE, chunk -> sendChunk(threadId, chunk), error -> onAudioError("Microphone error: " + error.getMessage()));
            if (!capture.start()) {
                capture = null;
                // Session stays usable for listening; the user just cannot talk.
                chat.postInfo("🎤 No microphone available; voice input disabled.");
            }
        }
        chat.postInfo("🎤 Voice mode on (use a headset to avoid echo)");
        publishState();
    }

    /** Runs on the capture send thread; blocks on the JSON-RPC response, never on SWT. */
    private void sendChunk(final String threadId, final byte[] pcm) {
        if (state() != State.ACTIVE || session.client() == null) {
            return;
        }
        try {
            session.client().realtime().appendAudio(threadId, RealtimeAudioChunk.of(pcm, CAPTURE_SAMPLE_RATE, 1));
        } catch (final Exception ex) {
            LOGGER.log(Level.FINE, "Unable to stream a microphone chunk", ex);
        }
    }

    void onOutputAudio(final JSONObject params) {
        final RealtimeAudioChunk chunk = RealtimeAudioChunk.fromJson(params.optJSONObject("audio"));
        if (chunk == null) {
            return;
        }
        final AudioPlaybackLoop current;
        synchronized (this) {
            current = playback;
        }
        if (current != null) {
            current.enqueue(chunk.pcmBytes(), chunk.sampleRate(), chunk.numChannels());
        }
    }

    void onError(final String message) {
        chat.postInfo("🎤 Voice mode error: " + (message == null ? "(no message)" : message));
        synchronized (this) {
            state = State.IDLE;
            stopAudioLocked();
        }
        publishState();
    }

    void onClosed(final String reason) {
        final boolean wasLive;
        synchronized (this) {
            wasLive = state != State.IDLE;
            state = State.IDLE;
            stopAudioLocked();
        }
        if (wasLive) {
            chat.postInfo("🎤 Voice mode off" + (reason == null || reason.isEmpty() ? "" : " (" + reason + ")"));
        }
        publishState();
    }

    // ------------------------------------------------------------------
    // Audio plumbing
    // ------------------------------------------------------------------

    /** Half-duplex: mute the microphone while the assistant audio is playing. */
    private void onSpeakingChanged(final boolean nowSpeaking) {
        speaking = nowSpeaking;
        final AudioCaptureLoop current;
        synchronized (this) {
            current = capture;
        }
        if (current != null) {
            current.setMuted(nowSpeaking);
        }
        publishState();
    }

    private void onAudioError(final String message) {
        chat.postInfo("🎤 " + message);
    }

    /** Caller holds {@code this}. */
    private void stopAudioLocked() {
        speaking = false;
        if (capture != null) {
            capture.stop();
            capture = null;
        }
        if (playback != null) {
            playback.stop();
            playback = null;
        }
    }

    /** Pushes the current state to the composite's mic button on the UI thread. */
    private void publishState() {
        final State current = state();
        final boolean nowSpeaking = speaking && current == State.ACTIVE;
        chat.asyncExec(new Runnable() {
            @Override
            public void run() {
                chat.updateMicButton(current, nowSpeaking);
            }
        });
    }
}
