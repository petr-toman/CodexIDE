package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * A single user input item supplied to {@code turn/start} or {@code turn/steer}.
 * Supported kinds: {@code text}, {@code image}, {@code localImage}, {@code skill},
 * {@code mention}.
 */
public final class InputItem {

    private final JSONObject json;

    private InputItem(final JSONObject json) {
        this.json = json;
    }

    public static InputItem text(final String text) {
        final JSONObject object = new JSONObject();
        object.put("type", "text");
        object.put("text", text == null ? "" : text);
        return new InputItem(object);
    }

    public static InputItem image(final String imageUrl) {
        final JSONObject object = new JSONObject();
        object.put("type", "image");
        object.put("imageUrl", imageUrl);
        return new InputItem(object);
    }

    public static InputItem localImage(final String path) {
        final JSONObject object = new JSONObject();
        object.put("type", "localImage");
        object.put("path", path);
        return new InputItem(object);
    }

    public static InputItem skill(final String name, final String path) {
        final JSONObject object = new JSONObject();
        object.put("type", "skill");
        object.put("name", name);
        object.put("path", path);
        return new InputItem(object);
    }

    public static InputItem mention(final String name, final String path) {
        final JSONObject object = new JSONObject();
        object.put("type", "mention");
        object.put("name", name);
        object.put("path", path);
        return new InputItem(object);
    }

    /**
     * Wraps a pre-built input item object for advanced or future item kinds.
     */
    public static InputItem of(final JSONObject object) {
        return new InputItem(object);
    }

    public String type() {
        return json.optString("type", null);
    }

    public JSONObject toJson() {
        return json;
    }
}
