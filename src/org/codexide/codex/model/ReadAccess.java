package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Read-access control used by {@link SandboxPolicy}. Either full access or a
 * restricted set of readable roots.
 */
public final class ReadAccess {

    private final String type;
    private final boolean includePlatformDefaults;
    private final List<String> readableRoots;

    private ReadAccess(final String type,
                       final boolean includePlatformDefaults,
                       final List<String> readableRoots) {
        this.type = type;
        this.includePlatformDefaults = includePlatformDefaults;
        this.readableRoots = readableRoots;
    }

    public static ReadAccess fullAccess() {
        return new ReadAccess("fullAccess", false, new ArrayList<String>());
    }

    public static ReadAccess restricted(final boolean includePlatformDefaults,
                                        final List<String> readableRoots) {
        final List<String> roots = readableRoots == null
                ? new ArrayList<String>()
                : new ArrayList<String>(readableRoots);
        return new ReadAccess("restricted", includePlatformDefaults, roots);
    }

    public String type() {
        return type;
    }

    public boolean includePlatformDefaults() {
        return includePlatformDefaults;
    }

    public List<String> readableRoots() {
        return readableRoots;
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.put("type", type);
        if ("restricted".equals(type)) {
            object.put("includePlatformDefaults", includePlatformDefaults);
            object.put("readableRoots", JsonSupport.stringArray(readableRoots));
        }
        return object;
    }

    public static ReadAccess fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        final String type = object.optString("type", "fullAccess");
        if ("restricted".equals(type)) {
            final boolean defaults = object.optBoolean("includePlatformDefaults", false);
            final List<String> roots = new ArrayList<String>();
            final JSONArray array = object.optJSONArray("readableRoots");
            if (array != null) {
                final int count = array.size();
                int i = 0;
                for (i = 0; i < count; i++) {
                    roots.add(array.optString(i, null));
                }
            }
            return restricted(defaults, roots);
        }
        return fullAccess();
    }
}
