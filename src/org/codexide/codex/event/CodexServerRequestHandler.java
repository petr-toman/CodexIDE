package org.codexide.codex.event;

import org.codexide.json.JSONObject;

/**
 * Handles server-initiated requests from the App Server: approval prompts, user
 * input prompts, dynamic tool calls, MCP elicitations and externally managed
 * ChatGPT token refreshes. Defaults decline approvals and return valid
 * "unsupported" results, so implementations override only what they support and
 * the server is never left waiting on a malformed response.
 */
public interface CodexServerRequestHandler {

    /**
     * Command-execution approval request ({@code
     * item/commandExecution/requestApproval}, or the deprecated {@code
     * execCommandApproval}). Default declines.
     */
    default ApprovalDecision onCommandApproval(final ApprovalRequest request) {
        return ApprovalDecision.decline();
    }

    /**
     * File-change approval request ({@code item/fileChange/requestApproval}, or
     * the deprecated {@code applyPatchApproval}). Default declines.
     */
    default ApprovalDecision onFileChangeApproval(final ApprovalRequest request) {
        return ApprovalDecision.decline();
    }

    /**
     * {@code item/permissions/requestApproval}: the agent asks for additional
     * sandbox permissions (filesystem entries, network access). The requested
     * profile is available via {@link ApprovalRequest#permissions()}; grant it
     * with {@link PermissionsDecision#grantForTurn(JSONObject)} or refuse with
     * {@link PermissionsDecision#deny()}. Default denies (grants nothing).
     */
    default PermissionsDecision onPermissionsApproval(final ApprovalRequest request) {
        return PermissionsDecision.deny();
    }

    /**
     * {@code item/tool/call}: the agent invokes a dynamic tool registered by
     * this client via {@code ThreadStartParams.dynamicTools}. Clients that
     * register dynamic tools must override this. Default returns a failed call
     * result telling the agent the tool is unavailable.
     */
    default DynamicToolCallResult onDynamicToolCall(final DynamicToolCall call) {
        return DynamicToolCallResult.failureText(
                "Dynamic tool \"" + call.tool() + "\" is not implemented by this client.");
    }

    /**
     * {@code mcpServer/elicitation/request}: an MCP server asks the user for
     * input (a form or a URL to visit). Default declines.
     */
    default ElicitationOutcome onMcpElicitation(final ElicitationRequest request) {
        return ElicitationOutcome.decline();
    }

    /**
     * {@code item/tool/requestUserInput}. Return the answer object expected by
     * the server. Default returns an empty object.
     */
    default JSONObject onUserInputRequest(final JSONObject params) {
        return new JSONObject();
    }

    /**
     * {@code account/chatgptAuthTokens/refresh}. Return refreshed tokens. Default
     * returns an empty object.
     */
    default JSONObject onAuthTokensRefresh(final JSONObject params) {
        return new JSONObject();
    }

    /**
     * Fallback for any other server-initiated request. Default returns an empty
     * result object.
     */
    default JSONObject onOtherServerRequest(final String method, final JSONObject params) {
        return new JSONObject();
    }
}
