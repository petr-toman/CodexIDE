package org.codexide.codex.api;

import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * MCP server management methods.
 */
public final class McpApi {

    private final JsonRpcPeer peer;

    public McpApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public JSONObject configReload() {
        return peer.call("config/mcpServer/reload", new JSONObject());
    }

    /**
     * Lists MCP servers, tools, resources, and auth status. {@code detail} is
     * {@code "full"} or {@code "toolsAndAuthOnly"}.
     */
    public JSONObject statusList(final String detail, final String cursor, final Integer limit) {
        return statusList(detail, cursor, limit, null);
    }

    public JSONObject statusList(final String detail, final String cursor, final Integer limit,
            final String threadId) {
        final JSONObject params = new JSONObject();
        params.putOpt("threadId", threadId);
        params.putOpt("detail", detail);
        params.putOpt("cursor", cursor);
        params.putOpt("limit", limit);
        return peer.call("mcpServerStatus/list", params);
    }

    public JSONObject resourceRead(final JSONObject params) {
        return peer.call("mcpServer/resource/read", params == null ? new JSONObject() : params);
    }

    public JSONObject toolCall(final JSONObject params) {
        return peer.call("mcpServer/tool/call", params == null ? new JSONObject() : params);
    }

    /**
     * Starts an OAuth login for a configured MCP server. Returns the
     * authorization URL; completion arrives via notification.
     */
    public JSONObject oauthLogin(final JSONObject params) {
        return peer.call("mcpServer/oauth/login", params == null ? new JSONObject() : params);
    }
}
