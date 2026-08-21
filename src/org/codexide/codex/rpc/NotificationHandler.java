package org.codexide.codex.rpc;

import org.codexide.json.JSONObject;

/**
 * Receives server-initiated notifications (JSON-RPC messages with a method but
 * no id). Delivered in order on the transport reader thread.
 */
public interface NotificationHandler {

    void onNotification(String method, JSONObject params);
}
