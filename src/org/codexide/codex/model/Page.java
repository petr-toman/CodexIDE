package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * A paginated list result: {@code { data: [...], nextCursor?, backwardsCursor? }}.
 */
public final class Page<T> {

    private final List<T> data;
    private final String nextCursor;
    private final String backwardsCursor;
    private final JSONObject raw;

    private Page(final List<T> data,
                 final String nextCursor,
                 final String backwardsCursor,
                 final JSONObject raw) {
        this.data = data;
        this.nextCursor = nextCursor;
        this.backwardsCursor = backwardsCursor;
        this.raw = raw;
    }

    public List<T> data() {
        return data;
    }

    public String nextCursor() {
        return nextCursor;
    }

    public String backwardsCursor() {
        return backwardsCursor;
    }

    public boolean hasMore() {
        return nextCursor != null;
    }

    public JSONObject raw() {
        return raw;
    }

    public static <T> Page<T> fromJson(final JSONObject object, final ItemFactory<T> factory) {
        final List<T> items = new ArrayList<T>();
        if (object != null) {
            final JSONArray array = object.optJSONArray("data");
            if (array != null) {
                final int count = array.size();
                int i = 0;
                for (i = 0; i < count; i++) {
                    items.add(factory.create(array.optJSONObject(i)));
                }
            }
        }
        final String next = object == null ? null : JsonSupport.optStringOrNull(object, "nextCursor");
        final String back = object == null ? null : JsonSupport.optStringOrNull(object, "backwardsCursor");
        return new Page<T>(items, next, back, object);
    }
}
