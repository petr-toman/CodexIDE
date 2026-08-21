package org.codexide.codex.event;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * The result of a {@link DynamicToolCall}, serialized per the
 * {@code DynamicToolCallResponse} schema: a success flag plus a list of
 * content items (text or image URLs) fed back to the agent.
 */
public final class DynamicToolCallResult {

    private final boolean success;
    private final JSONArray contentItems;

    private DynamicToolCallResult(final boolean success) {
        this.success = success;
        this.contentItems = new JSONArray();
    }

    public static DynamicToolCallResult success() {
        return new DynamicToolCallResult(true);
    }

    public static DynamicToolCallResult failure() {
        return new DynamicToolCallResult(false);
    }

    /** Successful result carrying a single text item. */
    public static DynamicToolCallResult successText(final String text) {
        return success().addText(text);
    }

    /** Failed result carrying a single explanatory text item. */
    public static DynamicToolCallResult failureText(final String text) {
        return failure().addText(text);
    }

    public DynamicToolCallResult addText(final String text) {
        final JSONObject item = new JSONObject();
        item.put("type", "inputText");
        item.put("text", text == null ? "" : text);
        contentItems.add(item);
        return this;
    }

    public DynamicToolCallResult addImageUrl(final String imageUrl) {
        final JSONObject item = new JSONObject();
        item.put("type", "inputImage");
        item.put("imageUrl", imageUrl == null ? "" : imageUrl);
        contentItems.add(item);
        return this;
    }

    public JSONObject toResult() {
        final JSONObject result = new JSONObject();
        result.put("success", success);
        result.put("contentItems", contentItems);
        return result;
    }
}
