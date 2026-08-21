package org.codexide.codex.api;

import org.codexide.codex.model.RealtimeAudioChunk;
import org.codexide.codex.model.RealtimeStartOptions;
import org.codexide.codex.rpc.JsonRpcException;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * EXPERIMENTAL realtime (voice) session methods ({@code thread/realtime/*}).
 *
 * <p>
 * These client methods are absent from the protocol schema snapshot bundled in
 * {@code protocol/} (only the server notifications and the supporting types are documented
 * there); the names below were confirmed against a live codex by {@code RealtimeProbe} (the
 * server's "unknown variant" error helpfully lists every method it accepts, including
 * {@code appendText}, {@code appendSpeech} and {@code listVoices}). Session events and output
 * audio arrive as {@code thread/realtime/*} notifications on the regular listener.
 */
public final class RealtimeApi {

    /** Starts a realtime session on a thread ({@code threadId}, {@code transport}, {@code outputModality}). */
    public static final String METHOD_START = "thread/realtime/start";
    /** Streams one microphone audio chunk into the active session. */
    public static final String METHOD_APPEND_AUDIO = "thread/realtime/appendAudio";
    /** Stops the active realtime session. */
    public static final String METHOD_STOP = "thread/realtime/stop";
    /** Sends a text message into the active realtime session. */
    public static final String METHOD_APPEND_TEXT = "thread/realtime/appendText";
    /** Lists the available realtime voices. */
    public static final String METHOD_LIST_VOICES = "thread/realtime/listVoices";

    /** Method-not-found per JSON-RPC 2.0: the server does not expose the method at all. */
    private static final int METHOD_NOT_FOUND = -32601;

    private static final long PROBE_TIMEOUT_MS = 15000L;

    private final JsonRpcPeer peer;

    public RealtimeApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    /**
     * Starts a realtime session on {@code threadId} using the websocket transport (the server
     * opens the upstream connection itself; audio transits over the app-server's stdio). The
     * session outcome arrives via the {@code thread/realtime/started} (or {@code .../error})
     * notification.
     */
    public JSONObject start(final String threadId, final RealtimeStartOptions options) {
        final JSONObject transport = new JSONObject();
        transport.put("type", "websocket");
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("transport", transport);
        if (options != null) {
            options.applyTo(params);
        }
        // Required field; "audio" is the natural default for a voice session.
        if (params.opt("outputModality") == null) {
            params.put("outputModality", "audio");
        }
        return peer.call(METHOD_START, params);
    }

    /** Streams one microphone chunk into the active session. */
    public void appendAudio(final String threadId, final RealtimeAudioChunk chunk) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("audio", chunk.toJson());
        peer.call(METHOD_APPEND_AUDIO, params);
    }

    /** Stops the active realtime session; the server answers with {@code thread/realtime/closed}. */
    public void stop(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        peer.call(METHOD_STOP, params);
    }

    /**
     * Whether the connected codex exposes the realtime start method. Calls {@code METHOD_START}
     * with empty params: {@code threadId} is required, so the call cannot start a session. The
     * serde-based server rejects an unknown method with {@code -32600} "unknown variant ..."
     * (not the standard {@code -32601}), so the classification looks at the message: "missing
     * field" proves the method exists, "unknown variant" proves it does not. A transport
     * failure also reports {@code false}.
     */
    public boolean probeSupport() {
        try {
            peer.call(METHOD_START, new JSONObject(), PROBE_TIMEOUT_MS);
            return true;
        } catch (final JsonRpcException ex) {
            if (ex.error() == null) {
                return false;
            }
            if (ex.error().code() == METHOD_NOT_FOUND) {
                return false;
            }
            final String message = ex.error().message();
            return message == null || !message.contains("unknown variant");
        } catch (final RuntimeException ex) {
            return false;
        }
    }
}
