package org.codexide.codex.api;

import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Windows sandbox methods ({@code windowsSandbox/readiness},
 * {@code windowsSandbox/setupStart}).
 */
public final class WindowsSandboxApi {

    /** {@code windowsSandbox/readiness} status values. */
    public static final String READY = "ready";
    public static final String NOT_CONFIGURED = "notConfigured";
    public static final String UPDATE_REQUIRED = "updateRequired";

    private final JsonRpcPeer peer;

    public WindowsSandboxApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    /**
     * Whether the Windows sandbox is usable: {@link #READY},
     * {@link #NOT_CONFIGURED} or {@link #UPDATE_REQUIRED}.
     */
    public String readiness() {
        final JSONObject result = peer.call("windowsSandbox/readiness", new JSONObject());
        return result.optString("status", null);
    }

    /**
     * Starts sandbox setup. {@code mode} is {@code "elevated"} or
     * {@code "unelevated"}. Returns whether setup actually started; completion
     * arrives via the {@code windowsSandbox/setupCompleted} notification
     * ({@code success} + optional {@code error}).
     */
    public boolean setupStart(final String mode) {
        final JSONObject params = new JSONObject();
        params.put("mode", mode);
        final JSONObject result = peer.call("windowsSandbox/setupStart", params);
        return result.optBoolean("started", false);
    }
}
