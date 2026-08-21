package org.codexide.codex.api;

import org.codexide.codex.model.Account;
import org.codexide.codex.model.RateLimits;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Authentication and account methods ({@code account/*}).
 */
public final class AccountApi {

    private final JsonRpcPeer peer;

    public AccountApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public Account read(final boolean refreshToken) {
        final JSONObject params = new JSONObject();
        params.put("refreshToken", refreshToken);
        final JSONObject result = peer.call("account/read", params);
        return Account.fromResult(result);
    }

    /**
     * Logs in with an API key. Completion is delivered via the
     * {@code account/login/completed} notification.
     */
    public JSONObject loginWithApiKey(final String apiKey) {
        final JSONObject params = new JSONObject();
        params.put("type", "apiKey");
        params.put("apiKey", apiKey);
        return loginStart(params);
    }

    /**
     * Starts the ChatGPT browser login. The result contains {@code loginId} and
     * {@code authUrl}.
     */
    public JSONObject loginWithChatGpt() {
        final JSONObject params = new JSONObject();
        params.put("type", "chatgpt");
        return loginStart(params);
    }

    /**
     * Starts the ChatGPT device-code login. The result contains
     * {@code verificationUrl} and {@code userCode}.
     */
    public JSONObject loginWithChatGptDeviceCode() {
        final JSONObject params = new JSONObject();
        params.put("type", "chatgptDeviceCode");
        return loginStart(params);
    }

    /**
     * Logs in with externally managed ChatGPT tokens (experimental).
     */
    public JSONObject loginWithChatGptAuthTokens(final String accessToken,
                                                 final String chatgptAccountId,
                                                 final String chatgptPlanType) {
        final JSONObject params = new JSONObject();
        params.put("type", "chatgptAuthTokens");
        params.put("accessToken", accessToken);
        params.putOpt("chatgptAccountId", chatgptAccountId);
        params.putOpt("chatgptPlanType", chatgptPlanType);
        return loginStart(params);
    }

    public JSONObject loginStart(final JSONObject params) {
        return peer.call("account/login/start", params);
    }

    public void loginCancel(final String loginId) {
        final JSONObject params = new JSONObject();
        params.put("loginId", loginId);
        peer.call("account/login/cancel", params);
    }

    public void logout() {
        peer.call("account/logout", new JSONObject());
    }

    public RateLimits rateLimitsRead() {
        final JSONObject result = peer.call("account/rateLimits/read", new JSONObject());
        return RateLimits.fromJson(result.optJSONObject("rateLimits"));
    }

    /**
     * Asks ChatGPT to email a workspace owner. {@code creditType} is
     * {@code "credits"} or {@code "usage_limit"}. Returns the status string.
     */
    public String sendAddCreditsNudgeEmail(final String creditType) {
        final JSONObject params = new JSONObject();
        params.put("creditType", creditType);
        final JSONObject result = peer.call("account/sendAddCreditsNudgeEmail", params);
        return result.optString("status", null);
    }

    /**
     * Reads account-wide token usage summary (lifetime tokens, daily peak,
     * streaks). Returns the raw response object; the summary is under the
     * {@code summary} key.
     */
    public JSONObject usageRead() {
        return peer.call("account/usage/read", new JSONObject());
    }

    /**
     * Consumes an available rate-limit reset credit. When {@code creditId} is
     * null the backend selects the next available credit. Returns the outcome
     * string ({@code "reset"}, {@code "nothingToReset"}, {@code "noCredit"},
     * or {@code "alreadyRedeemed"}).
     */
    public String rateLimitResetCreditConsume(final String idempotencyKey, final String creditId) {
        final JSONObject params = new JSONObject();
        params.put("idempotencyKey", idempotencyKey);
        if (creditId != null) {
            params.put("creditId", creditId);
        }
        final JSONObject result = peer.call("account/rateLimitResetCredit/consume", params);
        return result.optString("outcome", null);
    }
}
