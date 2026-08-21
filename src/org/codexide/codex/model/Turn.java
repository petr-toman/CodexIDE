package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * A single user request and the agent work that follows.
 */
public final class Turn {

    private final String id;
    private final TurnStatus status;
    private final List<ThreadItem> items;
    private final TurnError error;
    private final JSONObject raw;

    private Turn(final JSONObject object) {
        this.id = JsonSupport.optStringOrNull(object, "id");
        this.status = TurnStatus.fromWire(object.optString("status", null));
        this.items = new ArrayList<ThreadItem>();
        final JSONArray array = object.optJSONArray("items");
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                this.items.add(ThreadItem.fromJson(array.optJSONObject(i)));
            }
        }
        this.error = TurnError.fromJson(object.optJSONObject("error"));
        this.raw = object;
    }

    public static Turn fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new Turn(object);
    }

    public String id() {
        return id;
    }

    public TurnStatus status() {
        return status;
    }

    public List<ThreadItem> items() {
        return items;
    }

    public TurnError error() {
        return error;
    }

    public JSONObject raw() {
        return raw;
    }
}
