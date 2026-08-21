package org.codexide.audio;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/**
 * Microphone capture loop for the realtime (voice) mode: reads PCM16 mono little-endian audio
 * from the default capture device in ~100 ms slices and hands each slice to a consumer on a
 * dedicated daemon thread ({@code codex-audio-capture}).
 *
 * <p>
 * The consumer runs on a second daemon thread ({@code codex-audio-send}), fed through a bounded
 * queue that drops the oldest slice when full: the capture thread never blocks on a slow RPC and
 * the microphone line never overflows. The consumer typically wraps the chunk into a JSON-RPC
 * request; it must never be the SWT thread.
 *
 * <p>
 * {@link #setMuted(boolean)} implements the half-duplex echo mitigation: while the assistant is
 * speaking, captured slices are discarded at the source (the line keeps draining so no stale
 * audio bursts out on unmute).
 */
public final class AudioCaptureLoop {

    private static final Logger LOGGER = Logger.getLogger(AudioCaptureLoop.class.getName());

    /** Slice duration read from the line per loop iteration. */
    private static final int SLICE_MILLIS = 100;

    /** Bounded backlog before the oldest slice is dropped (~2 s of audio). */
    private static final int QUEUE_CAPACITY = 20;

    private final int sampleRate;
    private final Consumer<byte[]> chunkConsumer;
    private final Consumer<Exception> errorHandler;
    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<byte[]>(QUEUE_CAPACITY);

    private volatile boolean muted;
    private volatile boolean running;
    private TargetDataLine line;
    private Thread captureThread;
    private Thread sendThread;

    /**
     * @param sampleRate sample rate in Hz (e.g. 24000 for the OpenAI realtime PCM16 format)
     * @param chunkConsumer receives each captured PCM16LE mono slice on the send thread
     * @param errorHandler notified (on the capture thread) when the microphone is unavailable
     */
    public AudioCaptureLoop(final int sampleRate, final Consumer<byte[]> chunkConsumer,
                            final Consumer<Exception> errorHandler) {
        this.sampleRate = sampleRate;
        this.chunkConsumer = chunkConsumer;
        this.errorHandler = errorHandler;
    }

    /** PCM16 mono little-endian at this loop's sample rate. */
    public AudioFormat format() {
        return new AudioFormat(sampleRate, 16, 1, true, false);
    }

    public int sampleRate() {
        return sampleRate;
    }

    /** While muted, captured audio is discarded instead of being queued (half-duplex). */
    public void setMuted(final boolean muted) {
        this.muted = muted;
    }

    public boolean isRunning() {
        return running;
    }

    /**
     * Opens the default microphone line and starts the capture and send threads. Returns
     * {@code false} (after notifying the error handler) when no capture line is available;
     * safe to call only once per instance.
     */
    public synchronized boolean start() {
        if (running) {
            return true;
        }
        final AudioFormat format = format();
        try {
            final DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(format);
            line.start();
        } catch (final LineUnavailableException | IllegalArgumentException ex) {
            LOGGER.log(Level.WARNING, "Microphone unavailable", ex);
            if (errorHandler != null) {
                errorHandler.accept(ex);
            }
            line = null;
            return false;
        }
        running = true;

        captureThread = new Thread(new Runnable() {
            @Override
            public void run() {
                captureLoop();
            }
        }, "codex-audio-capture");
        captureThread.setDaemon(true);
        captureThread.start();

        sendThread = new Thread(new Runnable() {
            @Override
            public void run() {
                sendLoop();
            }
        }, "codex-audio-send");
        sendThread.setDaemon(true);
        sendThread.start();
        return true;
    }

    /** Stops both threads and closes the microphone line. Idempotent. */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        final TargetDataLine current = line;
        if (current != null) {
            // stop()+close() also unblocks a read() pending on the capture thread.
            try {
                current.stop();
                current.close();
            } catch (final RuntimeException ex) {
                LOGGER.log(Level.FINE, "Error closing the microphone line", ex);
            }
            line = null;
        }
        if (captureThread != null) {
            captureThread.interrupt();
            captureThread = null;
        }
        if (sendThread != null) {
            sendThread.interrupt();
            sendThread = null;
        }
        queue.clear();
    }

    private void captureLoop() {
        final TargetDataLine current = line;
        if (current == null) {
            return;
        }
        // 16-bit mono: two bytes per sample.
        final int sliceBytes = Math.max(2, sampleRate * 2 * SLICE_MILLIS / 1000) & ~1;
        final byte[] buffer = new byte[sliceBytes];
        while (running) {
            final int read;
            try {
                read = current.read(buffer, 0, buffer.length);
            } catch (final RuntimeException ex) {
                if (running) {
                    LOGGER.log(Level.WARNING, "Microphone read failed", ex);
                    if (errorHandler != null) {
                        errorHandler.accept(ex);
                    }
                }
                return;
            }
            if (read <= 0) {
                continue;
            }
            if (muted) {
                continue;
            }
            final byte[] chunk = new byte[read];
            System.arraycopy(buffer, 0, chunk, 0, read);
            // Drop the oldest slice rather than block the capture thread.
            while (!queue.offer(chunk)) {
                queue.poll();
            }
        }
    }

    private void sendLoop() {
        while (running) {
            final byte[] chunk;
            try {
                chunk = queue.poll(250, TimeUnit.MILLISECONDS);
            } catch (final InterruptedException ex) {
                return;
            }
            if (chunk == null) {
                continue;
            }
            try {
                chunkConsumer.accept(chunk);
            } catch (final RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Audio chunk consumer failed", ex);
            }
        }
    }
}
