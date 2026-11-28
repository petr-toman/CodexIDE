package org.codexide.codex.api;

import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Configuration, requirements, external-agent migration, and feedback methods.
 */
public final class ConfigApi {

    private final JsonRpcPeer peer;

    public ConfigApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public JSONObject read() {
        return peer.call("config/read", new JSONObject());
    }

    /** Resolve project configuration using the same working directory as the conversation. */
    public JSONObject read(final String cwd) {
        final JSONObject params = new JSONObject();
        params.putOpt("cwd", cwd);
        params.put("includeLayers", false);
        return peer.call("config/read", params);
    }

    public JSONObject valueWrite(final String keyPath, final Object value) {
        return valueWrite(keyPath, value, "replace");
    }

    public JSONObject valueWrite(final String keyPath, final Object value, final String mergeStrategy) {
        final JSONObject params = new JSONObject();
        params.put("keyPath", keyPath);
        params.put("value", value);
        params.put("mergeStrategy", mergeStrategy);
        return peer.call("config/value/write", params);
    }

    public JSONObject batchWrite(final JSONObject params) {
        return peer.call("config/batchWrite", params == null ? new JSONObject() : params);
    }

    /**
     * Reads effective admin requirements. {@code result.requirements} is null
     * when none are configured.
     */
    public JSONObject requirementsRead() {
        return peer.call("configRequirements/read", new JSONObject());
    }

    public JSONObject externalAgentConfigDetect(final JSONObject params) {
        return peer.call("externalAgentConfig/detect", params == null ? new JSONObject() : params);
    }

    public JSONObject externalAgentConfigImport(final JSONObject params) {
        return peer.call("externalAgentConfig/import", params == null ? new JSONObject() : params);
    }

    public JSONObject feedbackUpload(final JSONObject params) {
        return peer.call("feedback/upload", params == null ? new JSONObject() : params);
    }
}
