package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Small JSON conversion helpers shared by the model layer. Avoids the streams
 * API and lambdas per project conventions.
 */
public final class JsonSupport {

    private JsonSupport() {
    }

    public static JSONArray stringArray(final List<String> values) {
        final JSONArray array = new JSONArray();
        if (values != null) {
            final int count = values.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                array.add(values.get(i));
            }
        }
        return array;
    }

    public static List<String> toStringList(final JSONArray array) {
        final List<String> result = new ArrayList<String>();
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                result.add(array.optString(i, null));
            }
        }
        return result;
    }

    public static JSONArray objectArray(final List<JSONObject> objects) {
        final JSONArray array = new JSONArray();
        if (objects != null) {
            final int count = objects.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                array.add(objects.get(i));
            }
        }
        return array;
    }

    /**
     * Returns the string value or null when the key is absent or JSON null.
     */
    public static String optStringOrNull(final JSONObject object, final String key) {
        if (object == null || !object.has(key) || object.isNull(key)) {
            return null;
        }
        return object.optString(key, null);
    }

    public static Long optLongOrNull(final JSONObject object, final String key) {
        if (object == null || !object.has(key) || object.isNull(key)) {
            return null;
        }
        return Long.valueOf(object.optLong(key, 0L));
    }

    public static Integer optIntOrNull(final JSONObject object, final String key) {
        if (object == null || !object.has(key) || object.isNull(key)) {
            return null;
        }
        return Integer.valueOf(object.optInt(key, 0));
    }

    public static Boolean optBoolOrNull(final JSONObject object, final String key) {
        if (object == null || !object.has(key) || object.isNull(key)) {
            return null;
        }
        return Boolean.valueOf(object.optBoolean(key, false));
    }
}
