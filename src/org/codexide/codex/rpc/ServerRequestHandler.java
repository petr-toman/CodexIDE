package org.codexide.codex.rpc;

import org.codexide.json.JSONObject;

/**
 * Handles server-initiated requests (JSON-RPC messages carrying both a method
 * and an id) such as approval prompts. The returned object becomes the
 * {@code result} of the response. Throwing causes an error response to be sent.
 *
 * <p>Handlers are invoked on a worker thread so they may block (for example
 * while awaiting a user decision) without stalling the transport reader.
 * {@code requestId} is the JSON-RPC id of the request (string or number); the
 * {@code serverRequest/resolved} notification references it when a request is
 * answered elsewhere, letting UIs dismiss a now-pointless prompt.
 */
public interface ServerRequestHandler {

    JSONObject onServerRequest(Object requestId, String method, JSONObject params) throws Exception;
}
