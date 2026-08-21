package org.codexide.codex.model;

import java.util.List;

import org.codexide.json.JSONObject;

/**
 * Runtime status of a thread: {@code notLoaded}, {@code idle},
 * {@code systemError}, or {@code active} (with active flags).
 */
public final class ThreadStatus {

    private final String type;
    private final List<String> activeFlags;

    private ThreadStatus(final String type, final List<String> activeFlags) {
        this.type = type;
        this.activeFlags = activeFlags;
    }

    public String type() {
        return type;
    }

    public List<String> activeFlags() {
        return activeFlags;
    }

    public static ThreadStatus fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        final String type = object.optString("type", "notLoaded");
        final List<String> flags = JsonSupport.toStringList(object.optJSONArray("activeFlags"));
        return new ThreadStatus(type, flags);
    }
}
