package org.codexide.audio;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * Speaker playback loop for the realtime (voice) mode: PCM16 little-endian chunks received from
 * the server are queued by {@link #enqueue} (any thread) and written to the default output line
 * by a dedicated daemon thread ({@code codex-audio-playback}); {@code SourceDataLine.write}
 * blocks at the natural playback rate, so the queue acts as the jitter buffer.
 *
 * <p>
 * The output line is opened lazily on the first chunk, with the sample rate and channel count
 * carried by that chunk (the server is the source of truth for the format). A speaking-state
 * callback reports when playback starts and when the queue has drained, driving both the UI
 * indicator and the half-duplex microphone mute.
 */
public final class AudioPlaybackLoop {

    private static final Logger LOGGER = Logger.getLogger(AudioPlaybackLoop.class.getName());

    /** Idle poll before the speaking state decays to false. */
    private static final long DRAIN_POLL_MILLIS = 300L;

    /** One queued PCM chunk with its format (the format may change mid-stream in theory). */
    private static final class Chunk {
        final byte[] pcm;
        final int sampleRate;
        final int numChannels;

        Chunk(final byte[] pcm, final int sampleRate, final int numChannels) {
            this.pcm = pcm;
            this.sampleRate = sampleRate;
            this.numChannels = numChannels;
        }
    }

    private final Consumer<Boolean> speakingListener;
    private final Consumer<Exception> errorHandler;
    private final LinkedBlockingQueue<Chunk> queue = new LinkedBlockingQueue<Chunk>();

    private volatile boolean running;
    private SourceDataLine line;
    private int lineSampleRate;
    private int lineChannels;
    private Thread playbackThread;
    private volatile boolean speaking;

    /**
     * @param speakingListener notified (on the playback thread) with {@code true} when audio
     *        starts playing and {@code false} once the queue has drained; may be null
     * @param errorHandler notified (on the playback thread) when the output device fails; may be null
     */
    public AudioPlaybackLoop(final Consumer<Boolean> speakingListener, final Consumer<Exception> errorHandler) {
        this.speakingListener = speakingListener;
        this.errorHandler = errorHandler;
    }

    /** Starts the playback thread (the output line itself opens on the first chunk). */
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        playbackThread = new Thread(new Runnable() {
            @Override
            public void run() {
                playbackLoop();
            }
        }, "codex-audio-playback");
        playbackThread.setDaemon(true);
        playbackThread.start();
    }

    public boolean isRunning() {
        return running;
    }

    /** Queues one PCM16LE chunk for playback. Callable from any thread; no-op when stopped. */
    public void enqueue(final byte[] pcm, final int sampleRate, final int numChannels) {
        if (!running || pcm == null || pcm.length == 0 || sampleRate <= 0) {
            return;
        }
        queue.offer(new Chunk(pcm, sampleRate, Math.max(1, numChannels)));
    }

    /** Discards all queued audio (barge-in / interruption) without stopping the loop. */
    public void flush() {
        queue.clear();
        final SourceDataLine current = line;
        if (current != null) {
            try {
                current.flush();
            } catch (final RuntimeException ex) {
                LOGGER.log(Level.FINE, "Error flushing the output line", ex);
            }
        }
    }

    /** Stops the playback thread immediately, dropping any queued audio. Idempotent. */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        queue.clear();
        if (playbackThread != null) {
            playbackThread.interrupt();
            playbackThread = null;
        }
        closeLine();
    }

    private void playbackLoop() {
        try {
            while (running) {
                final Chunk chunk;
                try {
                    chunk = queue.poll(DRAIN_POLL_MILLIS, TimeUnit.MILLISECONDS);
                } catch (final InterruptedException ex) {
                    return;
                }
                if (chunk == null) {
                    if (speaking && queue.isEmpty()) {
                        setSpeaking(false);
                    }
                    continue;
                }
                if (!ensureLine(chunk.sampleRate, chunk.numChannels)) {
                    return;
                }
                setSpeaking(true);
                try {
                    line.write(chunk.pcm, 0, chunk.pcm.length);
                } catch (final RuntimeException ex) {
                    if (running) {
                        LOGGER.log(Level.WARNING, "Audio playback failed", ex);
                        if (errorHandler != null) {
                            errorHandler.accept(ex);
                        }
                    }
                    return;
                }
            }
        } finally {
            setSpeaking(false);
            closeLine();
        }
    }

    /** Opens (or re-opens on a format change) the output line for the chunk's format. */
    private boolean ensureLine(final int sampleRate, final int numChannels) {
        if (line != null && lineSampleRate == sampleRate && lineChannels == numChannels) {
            return true;
        }
        closeLine();
        final AudioFormat format = new AudioFormat(sampleRate, 16, numChannels, true, false);
        try {
            final DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
            final SourceDataLine opened = (SourceDataLine) AudioSystem.getLine(info);
            opened.open(format);
            opened.start();
            line = opened;
            lineSampleRate = sampleRate;
            lineChannels = numChannels;
            return true;
        } catch (final LineUnavailableException | IllegalArgumentException ex) {
            LOGGER.log(Level.WARNING, "Audio output unavailable", ex);
            if (errorHandler != null) {
                errorHandler.accept(ex);
            }
            return false;
        }
    }

    private void closeLine() {
        final SourceDataLine current = line;
        line = null;
        if (current != null) {
            try {
                current.stop();
                current.close();
            } catch (final RuntimeException ex) {
                LOGGER.log(Level.FINE, "Error closing the output line", ex);
            }
        }
    }

    private void setSpeaking(final boolean value) {
        if (speaking == value) {
            return;
        }
        speaking = value;
        if (speakingListener != null) {
            try {
                speakingListener.accept(Boolean.valueOf(value));
            } catch (final RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Speaking listener failed", ex);
            }
        }
    }
}
