package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/** One file entry in an incremental patch update. */
public final class FileUpdateChange {
    private final String path;
    private final String kind;
    private final String movePath;
    private final String diff;
    private final JSONObject raw;

    private FileUpdateChange(final JSONObject object) {
        this.path = JsonSupport.optStringOrNull(object, "path");
        final JSONObject kindObject = object.optJSONObject("kind");
        this.kind = JsonSupport.optStringOrNull(kindObject, "type");
        this.movePath = JsonSupport.optStringOrNull(kindObject, "move_path");
        this.diff = JsonSupport.optStringOrNull(object, "diff");
        this.raw = object;
    }

    public static FileUpdateChange fromJson(final JSONObject object) {
        return object == null ? null : new FileUpdateChange(object);
    }

    public String path() { return path; }
    public String kind() { return kind; }
    public String movePath() { return movePath; }
    public String diff() { return diff; }
    public JSONObject raw() { return raw; }
}
