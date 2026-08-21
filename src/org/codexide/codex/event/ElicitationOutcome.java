package org.codexide.codex.event;

import org.codexide.json.JSONObject;

/**
 * The user's answer to an {@link ElicitationRequest}, serialized per the
 * {@code McpServerElicitationRequestResponse} schema:
 * {@code { "action": accept|decline|cancel, "content": <input> }}. Only
 * accepted elicitations carry content.
 */
public final class ElicitationOutcome {

    private final String action;
    private final JSONObject content;

    private ElicitationOutcome(final String action, final JSONObject content) {
        this.action = action;
        this.content = content;
    }

    /** Accepts without structured input (e.g. a {@code url}-mode elicitation). */
    public static ElicitationOutcome accept() {
        return new ElicitationOutcome("accept", null);
    }

    /** Accepts with the structured user input matching the requested schema. */
    public static ElicitationOutcome accept(final JSONObject content) {
        return new ElicitationOutcome("accept", content);
    }

    public static ElicitationOutcome decline() {
        return new ElicitationOutcome("decline", null);
    }

    public static ElicitationOutcome cancel() {
        return new ElicitationOutcome("cancel", null);
    }

    public JSONObject toResult() {
        final JSONObject result = new JSONObject();
        result.put("action", action);
        if (content != null) {
            result.put("content", content);
        }
        return result;
    }
}
