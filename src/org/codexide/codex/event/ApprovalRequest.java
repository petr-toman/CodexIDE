package org.codexide.codex.event;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * A server-initiated approval request (command execution, file change or
 * additional permissions). Typed accessors cover the common fields; the full
 * payload is available via {@link #params()}.
 *
 * <p>The accessors also understand the deprecated legacy approval requests
 * ({@code execCommandApproval}, {@code applyPatchApproval}) whose params use
 * {@code conversationId}/{@code callId} instead of {@code threadId}/{@code
 * itemId} and an array-form {@code command}.
 */
public final class ApprovalRequest {

    private final Object requestId;
    private final String method;
    private final JSONObject params;

    public ApprovalRequest(final String method, final JSONObject params) {
        this(null, method, params);
    }

    public ApprovalRequest(final Object requestId, final String method, final JSONObject params) {
        this.requestId = requestId;
        this.method = method;
        this.params = params == null ? new JSONObject() : params;
    }

    /**
     * JSON-RPC id of the request (string or number), or null when unknown. The
     * {@code serverRequest/resolved} notification carries the same id when the
     * request is answered elsewhere.
     */
    public Object requestId() {
        return requestId;
    }

    public String method() {
        return method;
    }

    public String itemId() {
        return params.optString("itemId", params.optString("callId", null));
    }

    public String threadId() {
        return params.optString("threadId", params.optString("conversationId", null));
    }

    public String turnId() {
        return params.optString("turnId", null);
    }

    public String reason() {
        return params.optString("reason", null);
    }

    /**
     * Command preview for command-execution approvals (may be null). Legacy
     * requests carry the command as an argv array; it is joined with spaces.
     */
    public String command() {
        final Object value = params.opt("command");
        if (value instanceof JSONArray) {
            final JSONArray argv = (JSONArray) value;
            final StringBuilder joined = new StringBuilder();
            final int count = argv.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                if (i > 0) {
                    joined.append(' ');
                }
                joined.append(String.valueOf(argv.opt(i)));
            }
            return joined.toString();
        }
        return params.optString("command", null);
    }

    public String cwd() {
        return params.optString("cwd", null);
    }

    /**
     * Requested permission profile for {@code item/permissions/requestApproval}
     * (null for other approval kinds).
     */
    public JSONObject permissions() {
        return params.optJSONObject("permissions");
    }

    public boolean isFileChange() {
        return method != null && (method.contains("fileChange") || method.contains("applyPatch"));
    }

    public boolean isCommandExecution() {
        return method != null && (method.contains("commandExecution") || method.contains("execCommand"));
    }

    public boolean isPermissions() {
        return method != null && method.contains("permissions");
    }

    public JSONObject params() {
        return params;
    }
}
