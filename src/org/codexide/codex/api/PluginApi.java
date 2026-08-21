package org.codexide.codex.api;

import org.codexide.codex.model.Page;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Plugin, marketplace, and app (connector) methods.
 */
public final class PluginApi {

    private final JsonRpcPeer peer;

    public PluginApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public JSONObject marketplaceAdd(final JSONObject params) {
        return peer.call("marketplace/add", params == null ? new JSONObject() : params);
    }

    /**
     * Refreshes a configured Git marketplace, or all when {@code name} is null.
     */
    public JSONObject marketplaceUpgrade(final String name) {
        final JSONObject params = new JSONObject();
        params.putOpt("marketplace", name);
        return peer.call("marketplace/upgrade", params);
    }

    public Page<JSONObject> list() {
        final JSONObject result = peer.call("plugin/list", new JSONObject());
        return Page.fromJson(result, ModelFactories.RAW);
    }

    public JSONObject read(final JSONObject params) {
        return peer.call("plugin/read", params == null ? new JSONObject() : params);
    }

    public JSONObject install(final JSONObject params) {
        return peer.call("plugin/install", params == null ? new JSONObject() : params);
    }

    public JSONObject uninstall(final JSONObject params) {
        return peer.call("plugin/uninstall", params == null ? new JSONObject() : params);
    }

    public Page<JSONObject> appList() {
        final JSONObject result = peer.call("app/list", new JSONObject());
        return Page.fromJson(result, ModelFactories.RAW);
    }
}
