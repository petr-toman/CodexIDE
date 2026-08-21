package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Error detail on a failed turn: {@code { message, codexErrorInfo?, additionalDetails? }}.
 */
public final class TurnError {

    private final String message;
    private final CodexErrorInfo codexErrorInfo;
    private final String additionalDetails;

    private TurnError(final String message,
                      final CodexErrorInfo codexErrorInfo,
                      final String additionalDetails) {
        this.message = message;
        this.codexErrorInfo = codexErrorInfo;
        this.additionalDetails = additionalDetails;
    }

    public String message() {
        return message;
    }

    public CodexErrorInfo codexErrorInfo() {
        return codexErrorInfo;
    }

    public String additionalDetails() {
        return additionalDetails;
    }

    public static TurnError fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new TurnError(
                JsonSupport.optStringOrNull(object, "message"),
                CodexErrorInfo.fromJson(object.opt("codexErrorInfo")),
                JsonSupport.optStringOrNull(object, "additionalDetails"));
    }
}
