package org.codexide.codex.event;

import org.codexide.json.JSONObject;

/**
 * A server-initiated {@code item/tool/call}: the agent invokes a dynamic tool
 * that this client registered via {@code ThreadStartParams.dynamicTools}. The
 * client must answer with a {@link DynamicToolCallResult}.
 */
public final class DynamicToolCall {

    private final JSONObject params;

    public DynamicToolCall(final JSONObject params) {
        this.params = params == null ? new JSONObject() : params;
    }

    /** Name of the dynamic tool being invoked. */
    public String tool() {
        return params.optString("tool", null);
    }

    /** Optional tool namespace (may be null). */
    public String namespace() {
        return params.optString("namespace", null);
    }

    public String callId() {
        return params.optString("callId", null);
    }

    public String threadId() {
        return params.optString("threadId", null);
    }

    public String turnId() {
        return params.optString("turnId", null);
    }

    /** Raw tool arguments as sent by the agent (any JSON value, may be null). */
    public Object arguments() {
        return params.opt("arguments");
    }

    public JSONObject params() {
        return params;
    }
}
