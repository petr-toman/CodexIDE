package org.codexide.codex.model;

import java.util.Iterator;

import org.codexide.json.JSONObject;

/**
 * Structured error classification carried on a failed turn. Per the protocol
 * schema, {@code codexErrorInfo} is a {@code oneOf}: it is either a bare string
 * enum (for example {@code contextWindowExceeded}, {@code usageLimitExceeded},
 * {@code unauthorized}, {@code other}, ...), or a single-key object whose key is
 * the variant tag (for example {@code httpConnectionFailed},
 * {@code responseStreamConnectionFailed}, {@code responseStreamDisconnected},
 * {@code responseTooManyFailedAttempts} or {@code activeTurnNotSteerable}).
 *
 * <p>{@link #type()} always exposes the variant tag. When the variant carries an
 * upstream HTTP status it is available through {@link #httpStatusCode()}. The
 * {@code activeTurnNotSteerable} variant exposes its kind through
 * {@link #turnKind()}.
 */
public final class CodexErrorInfo {

    private final String type;
    private final Integer httpStatusCode;
    private final String turnKind;
    private final JSONObject raw;

    private CodexErrorInfo(final String type,
                           final Integer httpStatusCode,
                           final String turnKind,
                           final JSONObject raw) {
        this.type = type;
        this.httpStatusCode = httpStatusCode;
        this.turnKind = turnKind;
        this.raw = raw;
    }

    public String type() {
        return type;
    }

    public Integer httpStatusCode() {
        return httpStatusCode;
    }

    public String turnKind() {
        return turnKind;
    }

    /**
     * The variant payload object for object-shaped variants, or {@code null} for
     * the bare-string variant.
     */
    public JSONObject raw() {
        return raw;
    }

    /**
     * Parses the {@code codexErrorInfo} value. The argument may be a
     * {@link String} (bare enum variant) or a {@link JSONObject} (tagged
     * single-key variant). Returns {@code null} when the value is absent or JSON
     * null.
     */
    public static CodexErrorInfo fromJson(final Object value) {
        if (value == null || value == JSONObject.NULL) {
            return null;
        }
        if (value instanceof String) {
            return new CodexErrorInfo((String) value, null, null, null);
        }
        if (value instanceof JSONObject) {
            final JSONObject object = (JSONObject) value;
            final Iterator<String> keys = object.keys();
            if (!keys.hasNext()) {
                return null;
            }
            final String tag = keys.next();
            final JSONObject payload = object.optJSONObject(tag);
            final Integer httpStatusCode = JsonSupport.optIntOrNull(payload, "httpStatusCode");
            final String turnKind = JsonSupport.optStringOrNull(payload, "turnKind");
            return new CodexErrorInfo(tag, httpStatusCode, turnKind, payload);
        }
        return null;
    }

    @Override
    public String toString() {
        final StringBuilder builder = new StringBuilder();
        builder.append(type);
        if (httpStatusCode != null) {
            builder.append(" (httpStatusCode=").append(httpStatusCode).append(')');
        }
        if (turnKind != null) {
            builder.append(" (turnKind=").append(turnKind).append(')');
        }
        return builder.toString();
    }
}
