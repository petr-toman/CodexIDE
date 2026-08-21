package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * A model entry returned by {@code model/list}.
 */
public final class Model {

    private final String id;
    private final String model;
    private final String displayName;
    private final Boolean hidden;
    private final String defaultReasoningEffort;
    private final List<ReasoningEffort> supportedReasoningEfforts;
    private final Boolean supportsPersonality;
    private final Boolean isDefault;
    private final String upgrade;
    private final JSONObject raw;

    private Model(final JSONObject object) {
        this.id = JsonSupport.optStringOrNull(object, "id");
        this.model = JsonSupport.optStringOrNull(object, "model");
        this.displayName = JsonSupport.optStringOrNull(object, "displayName");
        this.hidden = JsonSupport.optBoolOrNull(object, "hidden");
        this.defaultReasoningEffort = JsonSupport.optStringOrNull(object, "defaultReasoningEffort");
        this.supportedReasoningEfforts = parseSupportedEfforts(object);
        this.supportsPersonality = JsonSupport.optBoolOrNull(object, "supportsPersonality");
        this.isDefault = JsonSupport.optBoolOrNull(object, "isDefault");
        this.upgrade = JsonSupport.optStringOrNull(object, "upgrade");
        this.raw = object;
    }

    /**
     * Parses {@code supportedReasoningEfforts}, tolerating both wire shapes: an array of effort
     * strings or an array of objects carrying the effort under {@code effort} /
     * {@code reasoningEffort}. Unknown effort values are skipped.
     */
    private static List<ReasoningEffort> parseSupportedEfforts(final JSONObject object) {
        final JSONArray array = object.optJSONArray("supportedReasoningEfforts");
        if (array == null) {
            return Collections.emptyList();
        }
        final List<ReasoningEffort> efforts = new ArrayList<ReasoningEffort>();
        for (int i = 0; i < array.size(); i++) {
            final Object entry = array.opt(i);
            String wire = null;
            if (entry instanceof String) {
                wire = (String) entry;
            } else if (entry instanceof JSONObject) {
                wire = JsonSupport.optStringOrNull((JSONObject) entry, "effort");
                if (wire == null) {
                    wire = JsonSupport.optStringOrNull((JSONObject) entry, "reasoningEffort");
                }
            }
            final ReasoningEffort effort = ReasoningEffort.fromWire(wire);
            if (effort != null && !efforts.contains(effort)) {
                efforts.add(effort);
            }
        }
        return Collections.unmodifiableList(efforts);
    }

    public static Model fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new Model(object);
    }

    public String id() {
        return id;
    }

    public String model() {
        return model;
    }

    public String displayName() {
        return displayName;
    }

    public Boolean hidden() {
        return hidden;
    }

    public String defaultReasoningEffort() {
        return defaultReasoningEffort;
    }

    /** Efforts this model accepts, in server order; empty when the server did not say. */
    public List<ReasoningEffort> supportedReasoningEfforts() {
        return supportedReasoningEfforts;
    }

    public Boolean supportsPersonality() {
        return supportsPersonality;
    }

    public Boolean isDefault() {
        return isDefault;
    }

    public String upgrade() {
        return upgrade;
    }

    public JSONObject raw() {
        return raw;
    }
}
