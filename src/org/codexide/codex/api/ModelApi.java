package org.codexide.codex.api;

import org.codexide.codex.model.Model;
import org.codexide.codex.model.Page;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Model and feature discovery methods.
 */
public final class ModelApi {

    private final JsonRpcPeer peer;

    public ModelApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public Page<Model> list() {
        return list(20, false);
    }

    public Page<Model> list(final int limit, final boolean includeHidden) {
        final JSONObject params = new JSONObject();
        params.put("limit", limit);
        params.put("includeHidden", includeHidden);
        final JSONObject result = peer.call("model/list", params);
        return Page.fromJson(result, ModelFactories.MODEL);
    }

    /** Experimental: requires capabilities.experimentalApi. */
    public JSONObject modelProviderCapabilitiesRead(final JSONObject params) {
        return peer.call("modelProvider/capabilities/read", params);
    }

    public Page<JSONObject> experimentalFeatureList(final int limit) {
        final JSONObject params = new JSONObject();
        params.put("limit", limit);
        final JSONObject result = peer.call("experimentalFeature/list", params);
        return Page.fromJson(result, ModelFactories.RAW);
    }

    public JSONObject experimentalFeatureEnablementSet(final JSONObject params) {
        return peer.call("experimentalFeature/enablement/set", params);
    }

    /** Experimental: requires capabilities.experimentalApi. */
    public Page<JSONObject> collaborationModeList() {
        final JSONObject result = peer.call("collaborationMode/list", new JSONObject());
        return Page.fromJson(result, ModelFactories.RAW);
    }
}
