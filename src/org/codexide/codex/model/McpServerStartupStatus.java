package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/** Current startup state for one MCP server. */
public final class McpServerStartupStatus {
    public enum State { STARTING, READY, FAILED, CANCELLED, UNKNOWN }

    private final String name;
    private final State state;
    private final String stateWire;
    private final String error;
    private final String failureReason;
    private final String threadId;
    private final JSONObject raw;

    private McpServerStartupStatus(final JSONObject object) {
        this.name = JsonSupport.optStringOrNull(object, "name");
        this.stateWire = JsonSupport.optStringOrNull(object, "status");
        this.state = state(stateWire);
        this.error = JsonSupport.optStringOrNull(object, "error");
        this.failureReason = JsonSupport.optStringOrNull(object, "failureReason");
        this.threadId = JsonSupport.optStringOrNull(object, "threadId");
        this.raw = object;
    }

    public static McpServerStartupStatus fromJson(final JSONObject object) {
        return object == null ? null : new McpServerStartupStatus(object);
    }

    private static State state(final String value) {
        if ("starting".equals(value)) { return State.STARTING; }
        if ("ready".equals(value)) { return State.READY; }
        if ("failed".equals(value)) { return State.FAILED; }
        if ("cancelled".equals(value)) { return State.CANCELLED; }
        return State.UNKNOWN;
    }

    public String name() { return name; }
    public State state() { return state; }
    public String stateWire() { return stateWire; }
    public String error() { return error; }
    public String failureReason() { return failureReason; }
    public String threadId() { return threadId; }
    public JSONObject raw() { return raw; }
}
