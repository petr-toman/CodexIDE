package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Result of the {@code initialize} request.
 */
public final class InitializeResult {

    private final String userAgent;
    private final String platformFamily;
    private final String platformOs;
    private final JSONObject raw;

    private InitializeResult(final String userAgent,
                             final String platformFamily,
                             final String platformOs,
                             final JSONObject raw) {
        this.userAgent = userAgent;
        this.platformFamily = platformFamily;
        this.platformOs = platformOs;
        this.raw = raw;
    }

    public String userAgent() {
        return userAgent;
    }

    public String platformFamily() {
        return platformFamily;
    }

    public String platformOs() {
        return platformOs;
    }

    /** The full result object, for fields not surfaced as typed accessors. */
    public JSONObject raw() {
        return raw;
    }

    public static InitializeResult fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new InitializeResult(
                JsonSupport.optStringOrNull(object, "userAgent"),
                JsonSupport.optStringOrNull(object, "platformFamily"),
                JsonSupport.optStringOrNull(object, "platformOs"),
                object);
    }
}
