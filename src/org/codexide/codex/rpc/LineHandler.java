package org.codexide.codex.rpc;

import org.codexide.json.JSONObject;

/**
 * Receives parsed JSON messages and lifecycle callbacks from a
 * {@link JsonlConnection}. Implemented by the JSON-RPC layer.
 */
public interface LineHandler {

    /**
     * Called for every successfully parsed JSON object line.
     */
    void onMessage(JSONObject message);

    /**
     * Called when a line cannot be parsed or another non-fatal read error
     * occurs. The connection keeps running.
     */
    void onTransportError(Throwable error);

    /**
     * Called once when the underlying input stream reaches end-of-stream or the
     * connection is closed.
     */
    void onTransportClosed();
}
