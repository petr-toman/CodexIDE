package org.codexide.codex.event;

import org.codexide.json.JSONObject;

/**
 * A decision returned in response to {@code item/permissions/requestApproval}.
 * The response echoes the granted permission profile (usually the requested
 * one) with a {@code turn} or {@code session} scope; denying grants an empty
 * profile.
 *
 * <p>Serialized as {@code { "permissions": <profile>, "scope": <scope> }} per
 * the {@code PermissionsRequestApprovalResponse} schema.
 */
public final class PermissionsDecision {

    private final JSONObject permissions;
    private final String scope;

    private PermissionsDecision(final JSONObject permissions, final String scope) {
        this.permissions = permissions == null ? new JSONObject() : permissions;
        this.scope = scope;
    }

    /** Grants the given profile for the current turn only. */
    public static PermissionsDecision grantForTurn(final JSONObject permissions) {
        return new PermissionsDecision(permissions, "turn");
    }

    /** Grants the given profile for the remainder of the session. */
    public static PermissionsDecision grantForSession(final JSONObject permissions) {
        return new PermissionsDecision(permissions, "session");
    }

    /** Grants nothing (an empty permission profile). */
    public static PermissionsDecision deny() {
        return new PermissionsDecision(new JSONObject(), null);
    }

    public JSONObject toResult() {
        final JSONObject result = new JSONObject();
        result.put("permissions", permissions);
        if (scope != null) {
            result.put("scope", scope);
        }
        return result;
    }
}
