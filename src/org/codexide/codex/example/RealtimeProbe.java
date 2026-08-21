package org.codexide.codex.example;

import org.codexide.codex.CodexClientOptions;
import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.Capabilities;
import org.codexide.codex.model.ClientInfo;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.rpc.JsonRpcException;
import org.codexide.json.JSONObject;

/**
 * Probes the codex app-server for the EXPERIMENTAL {@code thread/realtime/*} client methods,
 * which are absent from the protocol schema snapshot bundled in {@code protocol/}. A JSON-RPC
 * error {@code -32601} (method not found) means the method does not exist; any other error
 * (typically {@code -32602} invalid params, with serde listing the missing fields) proves the
 * method exists and hints at its parameter shape.
 *
 * <p>
 * Requires the {@code codex} CLI on the PATH (or {@code CODEX_EXECUTABLE}). Usage:
 *
 * <pre>
 *   java org.codexide.codex.example.RealtimeProbe
 * </pre>
 *
 * All notifications received during the probe are printed raw, so a successful
 * {@code thread/realtime/start} shows the resulting {@code thread/realtime/started} payload
 * (including the audio sample rate of any {@code outputAudio/delta} chunks).
 */
public final class RealtimeProbe {

    /** Method-not-found per JSON-RPC 2.0. */
    private static final int METHOD_NOT_FOUND = -32601;

    private static final long CALL_TIMEOUT_MS = 15000L;

    private RealtimeProbe() {
    }

    public static void main(final String[] args) throws Exception {
        final CodexClientOptions options = new CodexClientOptions();
        final String codexExecutable = System.getenv("CODEX_EXECUTABLE");
        if (codexExecutable != null && !codexExecutable.isEmpty()) {
            options.executable(codexExecutable);
        }
        // Runtime enablement/set of realtime_conversation was observed to be a no-op; the flag
        // has to be on when the codex process starts for threads to support realtime.
        options.addArgument("-c").addArgument("features.realtime_conversation=true");

        final CodexHarnessClient client = CodexHarnessClient.spawn(options, null);
        try {
            client.addListener(new CodexEventListener() {
                @Override
                public void onOtherNotification(final String method, final JSONObject params) {
                    System.out.println("[notification] " + method + " " + params);
                }

                @Override
                public void onRealtimeStarted(final String threadId, final JSONObject params) {
                    System.out.println("[realtime/started] " + params);
                }

                @Override
                public void onRealtimeError(final String threadId, final String message, final JSONObject params) {
                    System.out.println("[realtime/error] " + params);
                }

                @Override
                public void onRealtimeClosed(final String threadId, final String reason, final JSONObject params) {
                    System.out.println("[realtime/closed] " + params);
                }

                @Override
                public void onRealtimeOutputAudioDelta(final String threadId, final JSONObject params) {
                    final JSONObject audio = params.optJSONObject("audio");
                    if (audio != null) {
                        // Print the format only, not the base64 payload.
                        System.out.println("[realtime/outputAudio] sampleRate=" + audio.opt("sampleRate")
                                + " numChannels=" + audio.opt("numChannels")
                                + " samplesPerChannel=" + audio.opt("samplesPerChannel"));
                    }
                }

                @Override
                public void onRealtimeTranscriptDelta(final String threadId, final String role,
                                                      final String delta, final JSONObject params) {
                    System.out.println("[realtime/transcript] role=" + role + " delta=" + delta);
                }
            });
            client.start();
            client.initialize(new ClientInfo("codex_realtime_probe", "Codex Realtime Probe", "0.1.0"),
                    new Capabilities().experimentalApi(true));
            System.out.println("Initialized with experimentalApi=true.");

            final CodexThread thread = client.threads().start(new ThreadStartParams());
            final String threadId = thread.id();
            System.out.println("Thread started: " + threadId);

            // Confirmed surface (from the server's "unknown variant" list): start, appendAudio,
            // appendText, appendSpeech, stop, listVoices. Empty params reveal required fields.
            final String[] candidates = {
                    "thread/realtime/start",
                    "thread/realtime/appendAudio",
                    "thread/realtime/appendText",
                    "thread/realtime/appendSpeech",
                    "thread/realtime/stop",
                    "thread/realtime/listVoices",
            };
            System.out.println("\n=== Pass 1: empty params (lists required fields) ===");
            for (final String method : candidates) {
                probe(client, method, new JSONObject());
            }

            System.out.println("\n=== Pass 2: listVoices with threadId ===");
            final JSONObject threadParams = new JSONObject();
            threadParams.put("threadId", threadId);
            probe(client, "thread/realtime/listVoices", threadParams);

            System.out.println("\n=== Pass 3: start with threadId + websocket + outputModality ===");
            final JSONObject transport = new JSONObject();
            transport.put("type", "websocket");
            final JSONObject startParams = new JSONObject();
            startParams.put("threadId", threadId);
            startParams.put("transport", transport);
            startParams.put("outputModality", "audio");
            probe(client, "thread/realtime/start", startParams);

            // Give any realtime notifications a moment to arrive before stopping.
            Thread.sleep(5000L);

            System.out.println("\n=== Pass 4: stop ===");
            probe(client, "thread/realtime/stop", threadParams);

            // The realtime_conversation feature flag gates thread-level support; threads created
            // while it is off answer "does not support realtime conversation". Enable it at
            // runtime, start a fresh thread, and run a full start/appendAudio/stop cycle.
            System.out.println("\n=== Pass 5: enable realtime_conversation + fresh thread ===");
            final JSONObject enablement = new JSONObject();
            enablement.put("realtime_conversation", true);
            final JSONObject enableParams = new JSONObject();
            enableParams.put("enablement", enablement);
            probe(client, "experimentalFeature/enablement/set", enableParams);

            final CodexThread realtimeThread = client.threads().start(new ThreadStartParams());
            final String realtimeThreadId = realtimeThread.id();
            System.out.println("Fresh thread: " + realtimeThreadId);

            final JSONObject startParams2 = new JSONObject();
            startParams2.put("threadId", realtimeThreadId);
            startParams2.put("transport", transport);
            startParams2.put("outputModality", "audio");
            probe(client, "thread/realtime/start", startParams2);
            Thread.sleep(8000L);

            // 100 ms of PCM16 mono 24 kHz silence.
            final JSONObject audio = new JSONObject();
            audio.put("data", java.util.Base64.getEncoder().encodeToString(new byte[4800]));
            audio.put("sampleRate", 24000);
            audio.put("numChannels", 1);
            audio.put("samplesPerChannel", 2400);
            final JSONObject appendParams = new JSONObject();
            appendParams.put("threadId", realtimeThreadId);
            appendParams.put("audio", audio);
            probe(client, "thread/realtime/appendAudio", appendParams);
            Thread.sleep(5000L);

            final JSONObject stopParams = new JSONObject();
            stopParams.put("threadId", realtimeThreadId);
            probe(client, "thread/realtime/stop", stopParams);
            Thread.sleep(2000L);
        } finally {
            client.close();
            // close() has been observed to hang on process teardown; the probe is done.
            System.exit(0);
        }
    }

    private static void probe(final CodexHarnessClient client, final String method, final JSONObject params) {
        try {
            final JSONObject result = client.peer().call(method, params, CALL_TIMEOUT_MS);
            System.out.println("[EXISTS/OK]      " + method + " -> " + result);
        } catch (final JsonRpcException ex) {
            final int code = ex.error() == null ? 0 : ex.error().code();
            final String message = ex.error() == null ? ex.getMessage() : ex.error().message();
            if (code == METHOD_NOT_FOUND) {
                System.out.println("[ABSENT]         " + method);
            } else {
                System.out.println("[EXISTS/ERROR]   " + method + " code=" + code + " message=" + message);
            }
        } catch (final RuntimeException ex) {
            System.out.println("[TRANSPORT-FAIL] " + method + " " + ex);
        }
    }
}
