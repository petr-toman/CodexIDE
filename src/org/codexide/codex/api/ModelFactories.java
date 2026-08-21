package org.codexide.codex.api;

import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.ItemFactory;
import org.codexide.codex.model.Model;
import org.codexide.codex.model.Turn;
import org.codexide.json.JSONObject;

/**
 * Reusable {@link ItemFactory} instances for paginated results. Implemented as
 * anonymous classes to avoid lambdas per project conventions.
 */
final class ModelFactories {

    static final ItemFactory<CodexThread> THREAD = new ItemFactory<CodexThread>() {
        @Override
        public CodexThread create(final JSONObject object) {
            return CodexThread.fromJson(object);
        }
    };

    static final ItemFactory<Turn> TURN = new ItemFactory<Turn>() {
        @Override
        public Turn create(final JSONObject object) {
            return Turn.fromJson(object);
        }
    };

    static final ItemFactory<Model> MODEL = new ItemFactory<Model>() {
        @Override
        public Model create(final JSONObject object) {
            return Model.fromJson(object);
        }
    };

    static final ItemFactory<JSONObject> RAW = new ItemFactory<JSONObject>() {
        @Override
        public JSONObject create(final JSONObject object) {
            return object;
        }
    };

    private ModelFactories() {
    }
}
