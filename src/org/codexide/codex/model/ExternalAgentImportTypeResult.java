package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/** Import successes and failures for one external-agent item type. */
public final class ExternalAgentImportTypeResult {
    private final String itemType;
    private final List<Item> successes;
    private final List<Item> failures;
    private final JSONObject raw;

    private ExternalAgentImportTypeResult(final JSONObject object) {
        this.itemType = JsonSupport.optStringOrNull(object, "itemType");
        this.successes = items(object.optJSONArray("successes"));
        this.failures = items(object.optJSONArray("failures"));
        this.raw = object;
    }

    public static ExternalAgentImportTypeResult fromJson(final JSONObject object) {
        return object == null ? null : new ExternalAgentImportTypeResult(object);
    }

    private static List<Item> items(final JSONArray array) {
        final List<Item> result = new ArrayList<Item>();
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                final JSONObject object = array.optJSONObject(i);
                if (object != null) {
                    result.add(new Item(object));
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    public String itemType() { return itemType; }
    public List<Item> successes() { return successes; }
    public List<Item> failures() { return failures; }
    public JSONObject raw() { return raw; }

    /** Common typed view of either a success or a failure entry. */
    public static final class Item {
        private final String itemType;
        private final String cwd;
        private final String source;
        private final String target;
        private final String failureStage;
        private final String errorType;
        private final String message;
        private final JSONObject raw;

        private Item(final JSONObject object) {
            this.itemType = JsonSupport.optStringOrNull(object, "itemType");
            this.cwd = JsonSupport.optStringOrNull(object, "cwd");
            this.source = JsonSupport.optStringOrNull(object, "source");
            this.target = JsonSupport.optStringOrNull(object, "target");
            this.failureStage = JsonSupport.optStringOrNull(object, "failureStage");
            this.errorType = JsonSupport.optStringOrNull(object, "errorType");
            this.message = JsonSupport.optStringOrNull(object, "message");
            this.raw = object;
        }

        public String itemType() { return itemType; }
        public String cwd() { return cwd; }
        public String source() { return source; }
        public String target() { return target; }
        public String failureStage() { return failureStage; }
        public String errorType() { return errorType; }
        public String message() { return message; }
        public JSONObject raw() { return raw; }
    }
}
