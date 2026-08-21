package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * The persisted goal state for a thread, as surfaced by {@code thread/goal/*}.
 */
public final class ThreadGoal {

    private final String threadId;
    private final String objective;
    private final String status;
    private final Long tokenBudget;
    private final Long tokensUsed;
    private final Long timeUsedSeconds;

    private ThreadGoal(final String threadId,
                       final String objective,
                       final String status,
                       final Long tokenBudget,
                       final Long tokensUsed,
                       final Long timeUsedSeconds) {
        this.threadId = threadId;
        this.objective = objective;
        this.status = status;
        this.tokenBudget = tokenBudget;
        this.tokensUsed = tokensUsed;
        this.timeUsedSeconds = timeUsedSeconds;
    }

    public String threadId() {
        return threadId;
    }

    public String objective() {
        return objective;
    }

    public String status() {
        return status;
    }

    public Long tokenBudget() {
        return tokenBudget;
    }

    public Long tokensUsed() {
        return tokensUsed;
    }

    public Long timeUsedSeconds() {
        return timeUsedSeconds;
    }

    public static ThreadGoal fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new ThreadGoal(
                JsonSupport.optStringOrNull(object, "threadId"),
                JsonSupport.optStringOrNull(object, "objective"),
                JsonSupport.optStringOrNull(object, "status"),
                JsonSupport.optLongOrNull(object, "tokenBudget"),
                JsonSupport.optLongOrNull(object, "tokensUsed"),
                JsonSupport.optLongOrNull(object, "timeUsedSeconds"));
    }
}
