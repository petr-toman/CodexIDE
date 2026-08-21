package org.codexide.audio;

/**
 * Manual test for the audio pipeline, runnable outside Eclipse: captures the microphone and
 * plays it straight back on the speakers for ten seconds (use a headset to avoid feedback).
 *
 * <pre>
 *   java org.codexide.audio.AudioLoopbackTest [sampleRate]
 * </pre>
 */
public final class AudioLoopbackTest {

    private AudioLoopbackTest() {
    }

    public static void main(final String[] args) throws Exception {
        final int sampleRate = args.length > 0 ? Integer.parseInt(args[0]) : 24000;
        final AudioPlaybackLoop playback = new AudioPlaybackLoop(
                speaking -> System.out.println("[speaking] " + speaking),
                error -> System.out.println("[playback error] " + error));
        playback.start();
        final AudioCaptureLoop capture = new AudioCaptureLoop(sampleRate,
                chunk -> playback.enqueue(chunk, sampleRate, 1),
                error -> System.out.println("[capture error] " + error));
        if (!capture.start()) {
            System.out.println("No microphone available.");
            playback.stop();
            return;
        }
        System.out.println("Loopback running at " + sampleRate + " Hz for 10 s (use a headset)");
        Thread.sleep(10000L);
        capture.stop();
        playback.stop();
        System.out.println("Done.");
    }
}
