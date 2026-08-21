package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * A Codex conversation thread. Not all fields are populated by every endpoint;
 * unset values are {@code null}. The raw object is retained for completeness.
 */
public final class CodexThread {

    private final String id;
    private final String sessionId;
    private final String forkedFromId;
    private final String name;
    private final String preview;
    private final Boolean ephemeral;
    private final String modelProvider;
    private final Long createdAt;
    private final Long updatedAt;
    private final ThreadStatus status;
    private final GitInfo gitInfo;
    private final List<Turn> turns;
    private final JSONObject raw;

    private CodexThread(final JSONObject object) {
        this.id = JsonSupport.optStringOrNull(object, "id");
        this.sessionId = JsonSupport.optStringOrNull(object, "sessionId");
        this.forkedFromId = JsonSupport.optStringOrNull(object, "forkedFromId");
        this.name = JsonSupport.optStringOrNull(object, "name");
        this.preview = JsonSupport.optStringOrNull(object, "preview");
        this.ephemeral = JsonSupport.optBoolOrNull(object, "ephemeral");
        this.modelProvider = JsonSupport.optStringOrNull(object, "modelProvider");
        this.createdAt = JsonSupport.optLongOrNull(object, "createdAt");
        this.updatedAt = JsonSupport.optLongOrNull(object, "updatedAt");
        this.status = ThreadStatus.fromJson(object.optJSONObject("status"));
        this.gitInfo = GitInfo.fromJson(object.optJSONObject("gitInfo"));
        this.turns = new ArrayList<Turn>();
        final JSONArray turnArray = object.optJSONArray("turns");
        if (turnArray != null) {
            final int count = turnArray.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                this.turns.add(Turn.fromJson(turnArray.optJSONObject(i)));
            }
        }
        this.raw = object;
    }

    public static CodexThread fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new CodexThread(object);
    }

    public String id() {
        return id;
    }

    public String sessionId() {
        return sessionId;
    }

    public String forkedFromId() {
        return forkedFromId;
    }

    public String name() {
        return name;
    }

    public String preview() {
        return preview;
    }

    public Boolean ephemeral() {
        return ephemeral;
    }

    public String modelProvider() {
        return modelProvider;
    }

    public Long createdAt() {
        return createdAt;
    }

    public Long updatedAt() {
        return updatedAt;
    }

    public ThreadStatus status() {
        return status;
    }

    public GitInfo gitInfo() {
        return gitInfo;
    }

    public List<Turn> turns() {
        return turns;
    }

    /** Working directory of the thread, when the server reports one. */
    public String cwd() {
        return JsonSupport.optStringOrNull(raw, "cwd");
    }

    public JSONObject raw() {
        return raw;
    }
}
