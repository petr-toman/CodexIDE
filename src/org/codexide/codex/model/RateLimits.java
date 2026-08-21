package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Rate-limit snapshot returned by {@code account/rateLimits/read} and the
 * {@code account/rateLimits/updated} notification. The primary/secondary
 * windows are exposed as raw objects since their shape is identical.
 */
public final class RateLimits {

    private final String limitId;
    private final String limitName;
    private final JSONObject primary;
    private final JSONObject secondary;
    private final String rateLimitReachedType;
    private final JSONObject raw;

    private RateLimits(final JSONObject object) {
        this.limitId = JsonSupport.optStringOrNull(object, "limitId");
        this.limitName = JsonSupport.optStringOrNull(object, "limitName");
        this.primary = object.optJSONObject("primary");
        this.secondary = object.optJSONObject("secondary");
        this.rateLimitReachedType = JsonSupport.optStringOrNull(object, "rateLimitReachedType");
        this.raw = object;
    }

    public static RateLimits fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new RateLimits(object);
    }

    public String limitId() {
        return limitId;
    }

    public String limitName() {
        return limitName;
    }

    public JSONObject primary() {
        return primary;
    }

    public JSONObject secondary() {
        return secondary;
    }

    public String rateLimitReachedType() {
        return rateLimitReachedType;
    }

    public JSONObject raw() {
        return raw;
    }
}
