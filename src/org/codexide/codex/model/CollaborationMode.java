package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Collaboration mode for a turn ({@code turn/start.collaborationMode},
 * experimental: requires capabilities.experimentalApi). In {@code plan} mode
 * the server injects its plan-mode instructions and exposes the
 * {@code request_user_input} tool, letting the agent ask the user
 * multiple-choice questions. The mode persists on the thread until a later
 * turn sets a different one, so non-plan turns should explicitly send
 * {@code default}. The wire form requires the model inside {@code settings};
 * the reasoning effort is optional.
 */
public final class CollaborationMode {

    private final String mode;
    private final String model;
    private final ReasoningEffort effort;

    private CollaborationMode(final String mode, final String model, final ReasoningEffort effort) {
        this.mode = mode;
        this.model = model;
        this.effort = effort;
    }

    /** Plan mode: read-only exploration, plan output, user-input questions enabled. */
    public static CollaborationMode plan(final String model, final ReasoningEffort effort) {
        return new CollaborationMode("plan", model, effort);
    }

    /** Default mode: normal agent behavior; also resets a lingering plan mode. */
    public static CollaborationMode defaultMode(final String model, final ReasoningEffort effort) {
        return new CollaborationMode("default", model, effort);
    }

    public static CollaborationMode fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        final JSONObject settings = object.optJSONObject("settings");
        final String model = JsonSupport.optStringOrNull(settings, "model");
        final String effort = JsonSupport.optStringOrNull(settings, "reasoning_effort");
        return new CollaborationMode(JsonSupport.optStringOrNull(object, "mode"), model,
                ReasoningEffort.fromWire(effort));
    }

    public String mode() {
        return mode;
    }

    public String model() {
        return model;
    }

    public ReasoningEffort effort() {
        return effort;
    }

    public JSONObject toJson() {
        final JSONObject settings = new JSONObject();
        settings.put("model", model);
        if (effort != null) {
            settings.put("reasoning_effort", effort.wire());
        }
        final JSONObject object = new JSONObject();
        object.put("mode", mode);
        object.put("settings", settings);
        return object;
    }
}
