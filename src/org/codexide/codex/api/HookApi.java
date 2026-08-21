package org.codexide.codex.api;

import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * API for the {@code hooks/list} RPC method.
 */
public final class HookApi {

    private final JsonRpcPeer peer;

    public HookApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    /**
     * Returns the list of configured hooks grouped by working directory.
     * The response contains a {@code data} array of {@code HooksListEntry} objects.
     */
    public JSONObject list() {
        return peer.call("hooks/list", new JSONObject());
    }
}
