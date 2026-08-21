package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/** Experimental, deliberately semi-typed auto-approval review start envelope. */
public final class AutoApprovalReviewStarted {
    private final String threadId;
    private final String turnId;
    private final String reviewId;
    private final String targetItemId;
    private final long startedAtMs;
    private final JSONObject action;
    private final JSONObject review;
    private final JSONObject raw;

    private AutoApprovalReviewStarted(final JSONObject object) {
        this.threadId = JsonSupport.optStringOrNull(object, "threadId");
        this.turnId = JsonSupport.optStringOrNull(object, "turnId");
        this.reviewId = JsonSupport.optStringOrNull(object, "reviewId");
        this.targetItemId = JsonSupport.optStringOrNull(object, "targetItemId");
        this.startedAtMs = object.optLong("startedAtMs", 0L);
        this.action = object.optJSONObject("action");
        this.review = object.optJSONObject("review");
        this.raw = object;
    }

    public static AutoApprovalReviewStarted fromJson(final JSONObject object) {
        return object == null ? null : new AutoApprovalReviewStarted(object);
    }

    public String threadId() { return threadId; }
    public String turnId() { return turnId; }
    public String reviewId() { return reviewId; }
    public String targetItemId() { return targetItemId; }
    public long startedAtMs() { return startedAtMs; }
    public JSONObject action() { return action; }
    public JSONObject review() { return review; }
    public JSONObject raw() { return raw; }
}
