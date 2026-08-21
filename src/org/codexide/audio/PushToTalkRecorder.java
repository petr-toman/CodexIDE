package org.codexide.audio;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/** Records one bounded push-to-talk utterance and returns it as an in-memory WAV file. */
public final class PushToTalkRecorder {

    private static final Logger LOGGER = Logger.getLogger(PushToTalkRecorder.class.getName());
    private static final int[] SAMPLE_RATES = {16000, 24000, 48000, 44100};
    private static final int READ_BUFFER_BYTES = 8192;

    private final Object bufferLock = new Object();
    private final ByteArrayOutputStream pcm = new ByteArrayOutputStream();

    private volatile boolean recording;
    private TargetDataLine line;
    private AudioFormat format;
    private Thread captureThread;

    public synchronized void start(final String audioInputDeviceId) throws LineUnavailableException {
        if (recording) {
            return;
        }
        openSupportedLine(audioInputDeviceId);
        synchronized (bufferLock) {
            pcm.reset();
        }
        recording = true;
        line.start();
        captureThread = new Thread(new Runnable() {
            @Override
            public void run() {
                captureLoop();
            }
        }, "codex-push-to-talk-capture");
        captureThread.setDaemon(true);
        captureThread.start();
    }

    public synchronized byte[] stop() throws IOException {
        if (!recording && line == null) {
            return new byte[0];
        }
        recording = false;
        final TargetDataLine current = line;
        line = null;
        if (current != null) {
            try {
                current.stop();
            } finally {
                current.close();
            }
        }
        final Thread thread = captureThread;
        captureThread = null;
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(2000L);
            } catch (final InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while stopping microphone capture.", ex);
            }
        }
        final byte[] captured;
        synchronized (bufferLock) {
            captured = pcm.toByteArray();
        }
        return toWav(captured, format);
    }

    public synchronized void cancel() {
        recording = false;
        final TargetDataLine current = line;
        line = null;
        if (current != null) {
            try {
                current.stop();
                current.close();
            } catch (final RuntimeException ex) {
                LOGGER.log(Level.FINE, "Unable to close the microphone during cancellation", ex);
            }
        }
        final Thread thread = captureThread;
        captureThread = null;
        if (thread != null) {
            thread.interrupt();
        }
        synchronized (bufferLock) {
            pcm.reset();
        }
    }

    public boolean isRecording() {
        return recording;
    }

    private void openSupportedLine(final String audioInputDeviceId) throws LineUnavailableException {
        final Mixer selectedMixer = AudioInputDevices.resolveMixer(audioInputDeviceId);
        LineUnavailableException lastFailure = null;
        final int count = SAMPLE_RATES.length;
        for (int i = 0; i < count; i++) {
            final AudioFormat candidate = new AudioFormat(SAMPLE_RATES[i], 16, 1, true, false);
            final DataLine.Info info = new DataLine.Info(TargetDataLine.class, candidate);
            try {
                final TargetDataLine opened = (TargetDataLine) (selectedMixer == null
                        ? AudioSystem.getLine(info)
                        : selectedMixer.getLine(info));
                opened.open(candidate);
                line = opened;
                format = candidate;
                return;
            } catch (final LineUnavailableException ex) {
                lastFailure = ex;
            } catch (final IllegalArgumentException ex) {
                LOGGER.log(Level.FINE, "Microphone format is not supported: " + SAMPLE_RATES[i], ex);
            }
        }
        if (lastFailure != null) {
            throw lastFailure;
        }
        throw new LineUnavailableException("No supported mono PCM microphone format was found.");
    }

    private void captureLoop() {
        final TargetDataLine current = line;
        if (current == null) {
            return;
        }
        final byte[] chunk = new byte[READ_BUFFER_BYTES];
        while (recording) {
            try {
                final int read = current.read(chunk, 0, chunk.length);
                if (read > 0) {
                    synchronized (bufferLock) {
                        pcm.write(chunk, 0, read);
                    }
                }
            } catch (final RuntimeException ex) {
                if (recording) {
                    LOGGER.log(Level.WARNING, "Microphone capture failed", ex);
                }
                return;
            }
        }
    }

    private static byte[] toWav(final byte[] captured, final AudioFormat audioFormat) throws IOException {
        if (captured == null || captured.length == 0 || audioFormat == null) {
            return new byte[0];
        }
        final ByteArrayInputStream input = new ByteArrayInputStream(captured);
        final long frames = captured.length / audioFormat.getFrameSize();
        final AudioInputStream audio = new AudioInputStream(input, audioFormat, frames);
        final ByteArrayOutputStream wav = new ByteArrayOutputStream(captured.length + 64);
        try {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, wav);
            return wav.toByteArray();
        } finally {
            audio.close();
        }
    }
}
