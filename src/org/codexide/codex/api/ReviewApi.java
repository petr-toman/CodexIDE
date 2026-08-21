package org.codexide.codex.api;

import org.codexide.codex.model.Turn;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Codex reviewer methods ({@code review/start}).
 */
public final class ReviewApi {

    private final JsonRpcPeer peer;

    public ReviewApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    /**
     * Starts a review. {@code target} is the review target object, for example
     * {@code {"type":"uncommittedChanges"}} or {@code {"type":"commit","sha":...}}.
     * {@code delivery} is {@code "inline"} (default) or {@code "detached"}.
     */
    public ReviewResult start(final String threadId, final String delivery, final JSONObject target) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.putOpt("delivery", delivery);
        if (target != null) {
            params.put("target", target);
        }
        final JSONObject result = peer.call("review/start", params);
        final Turn turn = Turn.fromJson(result.optJSONObject("turn"));
        final String reviewThreadId = result.optString("reviewThreadId", null);
        return new ReviewResult(turn, reviewThreadId);
    }

    /**
     * Result of {@code review/start}: the started turn plus the review thread id.
     */
    public static final class ReviewResult {

        private final Turn turn;
        private final String reviewThreadId;

        ReviewResult(final Turn turn, final String reviewThreadId) {
            this.turn = turn;
            this.reviewThreadId = reviewThreadId;
        }

        public Turn turn() {
            return turn;
        }

        public String reviewThreadId() {
            return reviewThreadId;
        }
    }
}
