package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Authenticated account info returned by {@code account/read}.
 */
public final class Account {

    private final String type;
    private final String email;
    private final String planType;
    private final boolean requiresOpenaiAuth;
    private final JSONObject raw;

    private Account(final String type, final String email, final String planType, final boolean requiresOpenaiAuth, final JSONObject raw) {
        this.type = type;
        this.email = email;
        this.planType = planType;
        this.requiresOpenaiAuth = requiresOpenaiAuth;
        this.raw = raw;
    }

    public String type() {
        return type;
    }

    public String email() {
        return email;
    }

    public String planType() {
        return planType;
    }

    public boolean requiresOpenaiAuth() {
        return requiresOpenaiAuth;
    }

    public boolean isLoggedIn() {
        return type != null;
    }

    public JSONObject raw() {
        return raw;
    }

    /**
     * Parses the full {@code account/read} result, which wraps an optional {@code account} object
     * plus {@code requiresOpenaiAuth}.
     */
    public static Account fromResult(final JSONObject result) {
        if (result == null) {
            return null;
        }
        final boolean requiresAuth = result.optBoolean("requiresOpenaiAuth", false);
        final JSONObject account = result.optJSONObject("account");
        final String type = account == null ? null : JsonSupport.optStringOrNull(account, "type");
        final String email = account == null ? null : JsonSupport.optStringOrNull(account, "email");
        final String planType = account == null ? null : JsonSupport.optStringOrNull(account, "planType");
        return new Account(type, email, planType, requiresAuth, result);
    }
}
