package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * A unit of input or output within a turn. The {@code type} discriminator
 * identifies the variant; common values are {@code userMessage},
 * {@code agentMessage}, {@code plan}, {@code reasoning}, {@code commandExecution},
 * {@code fileChange}, {@code mcpToolCall}, {@code dynamicToolCall},
 * {@code collabToolCall}, {@code webSearch}, {@code imageView},
 * {@code enteredReviewMode}, {@code exitedReviewMode}, {@code contextCompaction}.
 *
 * <p>Typed convenience accessors cover the most-used fields; the full payload is
 * always available through {@link #raw()}.
 */
public final class ThreadItem {

    private final String type;
    private final String id;
    private final String status;
    private final JSONObject raw;

    private ThreadItem(final JSONObject object) {
        this.type = object.optString("type", null);
        this.id = JsonSupport.optStringOrNull(object, "id");
        this.status = JsonSupport.optStringOrNull(object, "status");
        this.raw = object;
    }

    public static ThreadItem fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new ThreadItem(object);
    }

    public String type() {
        return type;
    }

    public String id() {
        return id;
    }

    public String status() {
        return status;
    }

    public boolean isType(final String candidate) {
        return type != null && type.equals(candidate);
    }

    /** Accumulated agent reply text for {@code agentMessage} items. */
    public String text() {
        return JsonSupport.optStringOrNull(raw, "text");
    }

    /** Tool name for tool-call items. */
    public String tool() {
        return JsonSupport.optStringOrNull(raw, "tool");
    }

    /** Reviewer text for {@code enteredReviewMode} / {@code exitedReviewMode}. */
    public String review() {
        return JsonSupport.optStringOrNull(raw, "review");
    }

    public JSONObject raw() {
        return raw;
    }
}
