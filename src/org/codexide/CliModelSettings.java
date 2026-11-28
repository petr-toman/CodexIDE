package org.codexide;

import java.util.List;
import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.model.Model;
import org.codexide.codex.model.ReasoningEffort;
import org.codexide.codex.rpc.JsonRpcException;
import org.codexide.json.JSONObject;

/** Resolve defaults through the CLI's config layering, never by parsing or modifying TOML here. */
record CliModelSettings(String model, ReasoningEffort effort) {
    static CliModelSettings resolve(final CodexHarnessClient client, final String cwd,
            final String chosenModel, final ReasoningEffort chosenEffort, final List<Model> cachedModels) {
        try {
            JSONObject config = null;
            if (chosenModel == null || chosenEffort == null) {
                config = client.config().read(cwd).optJSONObject("config");
                if (config == null) { throw new IllegalStateException("CLI did not return effective configuration"); }
            }
            String model = chosenModel != null ? chosenModel : config.optString("model", null);
            List<Model> models = cachedModels;
            if (model == null || model.isBlank()) {
                // Only use the CLI's implicit default when configuration does not select a model.
                if (models.isEmpty()) { models = client.models().list(50, false).data(); }
                model = models.stream().filter(m -> Boolean.TRUE.equals(m.isDefault()))
                        .map(m -> m.model() != null ? m.model() : m.id()).findFirst().orElse(null);
            }
            if (model == null || model.isBlank()) { throw new IllegalStateException("CLI default model is unavailable; choose a model explicitly"); }
            ReasoningEffort effort = chosenEffort;
            if (effort == null && config != null) { effort = ReasoningEffort.fromWire(config.optString("model_reasoning_effort", null)); }
            if (effort == null) {
                for (final Model m : models) {
                    if (model.equals(m.model() != null ? m.model() : m.id())) {
                        effort = ReasoningEffort.fromWire(m.defaultReasoningEffort()); break;
                    }
                }
            }
            return new CliModelSettings(model, effort);
        } catch (final RuntimeException ex) {
            // This read happens before turn/start: a failed read must never look like uncertain delivery.
            throw new JsonRpcException("Cannot resolve CLI model settings. Check CLI Configuration or choose an explicit model and effort. ", false);
        }
    }
}
