package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/** Remote-control connection state and identity. */
public final class RemoteControlStatus {
    public enum State { DISABLED, CONNECTING, CONNECTED, ERRORED, UNKNOWN }

    private final String installationId;
    private final String serverName;
    private final String environmentId;
    private final String stateWire;
    private final State state;
    private final JSONObject raw;

    private RemoteControlStatus(final JSONObject object) {
        this.installationId = JsonSupport.optStringOrNull(object, "installationId");
        this.serverName = JsonSupport.optStringOrNull(object, "serverName");
        this.environmentId = JsonSupport.optStringOrNull(object, "environmentId");
        this.stateWire = JsonSupport.optStringOrNull(object, "status");
        this.state = state(stateWire);
        this.raw = object;
    }

    public static RemoteControlStatus fromJson(final JSONObject object) {
        return object == null ? null : new RemoteControlStatus(object);
    }

    private static State state(final String value) {
        if ("disabled".equals(value)) { return State.DISABLED; }
        if ("connecting".equals(value)) { return State.CONNECTING; }
        if ("connected".equals(value)) { return State.CONNECTED; }
        if ("errored".equals(value)) { return State.ERRORED; }
        return State.UNKNOWN;
    }

    public String installationId() { return installationId; }
    public String serverName() { return serverName; }
    public String environmentId() { return environmentId; }
    public String stateWire() { return stateWire; }
    public State state() { return state; }
    public JSONObject raw() { return raw; }
}
