package org.codexide.codex.model;

import java.util.Collections;
import java.util.List;

import org.codexide.json.JSONObject;

/** Safety-buffering state associated with a model turn. */
public final class ModelSafetyBufferingState {
    private final String model;
    private final String fasterModel;
    private final boolean showBufferingUi;
    private final List<String> reasons;
    private final List<String> useCases;
    private final JSONObject raw;

    private ModelSafetyBufferingState(final JSONObject object) {
        this.model = JsonSupport.optStringOrNull(object, "model");
        this.fasterModel = JsonSupport.optStringOrNull(object, "fasterModel");
        this.showBufferingUi = object.optBoolean("showBufferingUi", false);
        this.reasons = Collections.unmodifiableList(JsonSupport.toStringList(object.optJSONArray("reasons")));
        this.useCases = Collections.unmodifiableList(JsonSupport.toStringList(object.optJSONArray("useCases")));
        this.raw = object;
    }

    public static ModelSafetyBufferingState fromJson(final JSONObject object) {
        return object == null ? null : new ModelSafetyBufferingState(object);
    }

    public String model() { return model; }
    public String fasterModel() { return fasterModel; }
    public boolean showBufferingUi() { return showBufferingUi; }
    public List<String> reasons() { return reasons; }
    public List<String> useCases() { return useCases; }
    public JSONObject raw() { return raw; }
}
