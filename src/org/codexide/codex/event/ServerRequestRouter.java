package org.codexide.codex.event;

import org.codexide.codex.rpc.ServerRequestHandler;
import org.codexide.json.JSONObject;

/**
 * Adapts the low-level {@link ServerRequestHandler} to the typed
 * {@link CodexServerRequestHandler}, mapping known methods to the right
 * callback. Approval decisions are converted to their JSON result form.
 *
 * <p>When no handler is set, requests are answered with the interface
 * defaults (decline / unsupported), so the server always receives a valid
 * response and never blocks waiting on the client.
 */
public final class ServerRequestRouter implements ServerRequestHandler {

    /** Answers with the interface defaults when no handler is installed. */
    private static final CodexServerRequestHandler DEFAULT_HANDLER = new CodexServerRequestHandler() {
    };

    private volatile CodexServerRequestHandler handler;

    public void setHandler(final CodexServerRequestHandler handler) {
        this.handler = handler;
    }

    @Override
    public JSONObject onServerRequest(final Object requestId, final String method, final JSONObject params) {
        CodexServerRequestHandler current = handler;
        if (current == null) {
            current = DEFAULT_HANDLER;
        }
        final JSONObject safeParams = params == null ? new JSONObject() : params;
        if (method == null) {
            return current.onOtherServerRequest(method, safeParams);
        }
        if (method.contains("commandExecution") && method.contains("requestApproval")) {
            return current.onCommandApproval(new ApprovalRequest(requestId, method, safeParams)).toResult();
        }
        if (method.contains("fileChange") && method.contains("requestApproval")) {
            return current.onFileChangeApproval(new ApprovalRequest(requestId, method, safeParams)).toResult();
        }
        if (method.contains("permissions") && method.contains("requestApproval")) {
            return current.onPermissionsApproval(new ApprovalRequest(requestId, method, safeParams)).toResult();
        }
        // Legacy Turns (SendUserTurn/SendUserMessage) use the deprecated method
        // names and the legacy ReviewDecision result representation.
        if ("execCommandApproval".equals(method)) {
            return current.onCommandApproval(new ApprovalRequest(requestId, method, safeParams)).toLegacyResult();
        }
        if ("applyPatchApproval".equals(method)) {
            return current.onFileChangeApproval(new ApprovalRequest(requestId, method, safeParams)).toLegacyResult();
        }
        if (method.contains("requestUserInput")) {
            return current.onUserInputRequest(safeParams);
        }
        if ("item/tool/call".equals(method)) {
            return current.onDynamicToolCall(new DynamicToolCall(safeParams)).toResult();
        }
        if (method.contains("elicitation")) {
            return current.onMcpElicitation(new ElicitationRequest(requestId, safeParams)).toResult();
        }
        if (method.contains("chatgptAuthTokens") && method.contains("refresh")) {
            return current.onAuthTokensRefresh(safeParams);
        }
        return current.onOtherServerRequest(method, safeParams);
    }
}
