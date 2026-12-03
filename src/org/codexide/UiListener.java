package org.codexide;

import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.ThreadGoal;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStatus;
import org.codexide.codex.model.Turn;
import org.codexide.codex.model.TurnError;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

final class UiListener implements CodexEventListener {

    /**
     * 
     */
    private final CodexChatComposite codexChatComposite;
    private final org.codexide.codex.CodexHarnessClient source;

    /**
     * @param codexChatComposite
     */
    UiListener(CodexChatComposite codexChatComposite, org.codexide.codex.CodexHarnessClient source) {
        this.codexChatComposite = codexChatComposite;
        this.source = source;
    }

    private boolean isCurrent() { return source == codexChatComposite.session.client() && source.peer().isOpen(); }
    private void asyncExec(final Runnable task) {
        codexChatComposite.asyncExec(() -> { if (isCurrent()) { task.run(); } });
    }

    /**
     * The session is shared by several chat surfaces: only handle notifications for our thread.
     * Params without a threadId are accepted for safety.
     */
    private boolean isOurs(final JSONObject params) {
        if (!isCurrent()) { return false; }
        final String eventThread = params == null ? null : params.optString("threadId", null);
        if (eventThread == null) {
            return true;
        }
        final String ours = this.codexChatComposite.threadId;
        return eventThread.equals(ours);
    }

    @Override
    public void onTurnStarted(final Turn turn, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        if (turn != null && turn.id() != null) {
            this.codexChatComposite.currentTurnId = turn.id();
            asyncExec(() -> this.codexChatComposite.interruptIfRequested());
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.beginUsageTurn(turn == null ? null : turn.id());
                UiListener.this.codexChatComposite.setTurnInProgressOnUi(true);
            }
        });
    }

    @Override
    public void onTurnCompleted(final Turn turn, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        final boolean failed = turn != null && turn.error() != null;
        final boolean planTurn = this.codexChatComposite.currentTurnIsPlan;
        this.codexChatComposite.currentTurnIsPlan = false;
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.finishUsageTurn(turn == null ? null : turn.id());
                UiListener.this.codexChatComposite.flushDeltas();
                if (failed) {
                    // Before the turn state is cleared: clearing it drains the message queue, and
                    // the next message must not run on the back of a failed turn.
                    UiListener.this.codexChatComposite.pauseQueue("the previous turn failed");
                }
                UiListener.this.codexChatComposite.setTurnInProgressOnUi(false);
                UiListener.this.codexChatComposite.session.refreshRateLimits();
                UiListener.this.codexChatComposite.planPanel.freeze();
                if (planTurn && !failed) {
                    UiListener.this.codexChatComposite.showExecutePlanBar(true);
                }
                if (UiListener.this.codexChatComposite.turnStateListener != null) {
                    UiListener.this.codexChatComposite.turnStateListener.turnFinished(failed);
                }
            }
        });
        if (failed) {
            final TurnError error = turn.error();
            this.codexChatComposite.postInfo("✖ Error: " + error.message());
        }
    }

    @Override
    public void onTurnDiffUpdated(final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateDiff(params);
            }
        });
    }

    @Override
    public void onTurnPlanUpdated(final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updatePlan(params);
            }
        });
    }

    @Override
    public void onTokenUsageUpdated(final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateTokens(params);
            }
        });
    }

    @Override
    public void onContextCompacted(final String tid, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.postInfo("🗜 Context compacted");
    }

    @Override
    public void onThreadGoalUpdated(final String tid, final ThreadGoal goal, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateGoalBanner(goal);
            }
        });
    }

    @Override
    public void onThreadGoalCleared(final String tid, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateGoalBanner(null);
            }
        });
    }

    @Override
    public void onThreadStatusChanged(final String tid, final ThreadStatus status) {
        if (!isCurrent() || this.codexChatComposite.threadId == null || !this.codexChatComposite.threadId.equals(tid)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateThreadStatusOnUi(status);
            }
        });
    }

    @Override
    public void onItemStarted(final ThreadItem item, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.handleItemStarted(item);
            }
        });
    }

    @Override
    public void onItemCompleted(final ThreadItem item, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.flushDeltas();
                UiListener.this.codexChatComposite.handleItemCompleted(item);
            }
        });
    }

    @Override
    public void onAgentMessageDelta(final String itemId, final String delta, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        if (this.codexChatComposite.hidesAgentMessageDeltas()) {
            return;
        }
        this.codexChatComposite.bufferDelta(itemId, delta);
    }

    @Override
    public void onReasoningDelta(final String itemId, final String delta, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.bufferDelta(itemId, delta);
    }

    @Override
    public void onPlanDelta(final String itemId, final String delta, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.bufferDelta(itemId, delta);
    }

    @Override
    public void onCommandOutputDelta(final String itemId, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        final String delta = params.optString("delta", null);
        if (delta != null && !delta.isEmpty()) {
            this.codexChatComposite.bufferDelta(itemId, delta);
        }
    }

    @Override
    public void onAppListUpdated(final JSONObject params) {
        // App-scoped notification (no threadId): every open surface refreshes its cache.
        final JSONArray data = params.optJSONArray("data");
        if (data == null) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateApps(data);
            }
        });
    }

    @Override
    public void onConfigWarning(final JSONObject params) {
        final String summary = params.optString("summary", null);
        if (summary == null) {
            return;
        }
        final StringBuilder msg = new StringBuilder("⚠ Config warning: ").append(summary);
        final String details = params.optString("details", null);
        if (details != null && !details.isEmpty()) {
            msg.append("\n").append(details);
        }
        this.codexChatComposite.postInfo(msg.toString());
    }

    @Override
    public void onWarning(final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        final String message = params.optString("message", null);
        if (message != null) {
            this.codexChatComposite.postInfo("⚠ " + message);
        }
    }

    @Override
    public void onMcpToolCallProgress(final String itemId, final String message, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.updateItemProgress(itemId, message);
            }
        });
    }

    @Override
    public void onDeprecationNotice(final JSONObject params) {
        // Not scoped to a thread: shown in every open conversation, like configWarning.
        final String summary = params.optString("summary", null);
        if (summary == null) {
            return;
        }
        final StringBuilder msg = new StringBuilder("⚠ Deprecated: ").append(summary);
        final String details = org.codexide.codex.model.JsonSupport.optStringOrNull(params, "details");
        if (details != null && !details.isEmpty()) {
            msg.append("\n").append(details);
        }
        this.codexChatComposite.postInfo(msg.toString());
    }

    @Override
    public void onGuardianWarning(final String tid, final String message, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        if (message != null && !message.isEmpty()) {
            this.codexChatComposite.postInfo("🛡 Guardian: " + message);
        }
    }

    @Override
    public void onModelRerouted(final String tid, final String fromModel, final String toModel,
                                final String reason, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        final StringBuilder msg = new StringBuilder("ℹ Model rerouted");
        if (fromModel != null && toModel != null) {
            msg.append(": ").append(fromModel).append(" → ").append(toModel);
        }
        if (reason != null && !reason.isEmpty()) {
            msg.append(" (").append(reason).append(")");
        }
        this.codexChatComposite.postInfo(msg.toString());
    }

    // ------------------------------------------------------------------
    // EXPERIMENTAL thread/realtime/* (voice mode)
    // ------------------------------------------------------------------

    @Override
    public void onRealtimeStarted(final String tid, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.realtimeController.onStarted(params);
    }

    @Override
    public void onRealtimeOutputAudioDelta(final String tid, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.realtimeController.onOutputAudio(params);
    }

    @Override
    public void onRealtimeError(final String tid, final String message, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.realtimeController.onError(message);
    }

    @Override
    public void onRealtimeClosed(final String tid, final String reason, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        this.codexChatComposite.realtimeController.onClosed(reason);
    }

    @Override
    public void onRealtimeTranscriptDelta(final String tid, final String role,
                                          final String delta, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.realtimeTranscriptDelta(role, delta);
            }
        });
    }

    @Override
    public void onRealtimeTranscriptDone(final String tid, final String role,
                                         final String text, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        asyncExec(new Runnable() {
            @Override
            public void run() {
                UiListener.this.codexChatComposite.realtimeTranscriptDone(role, text);
            }
        });
    }

    @Override
    public void onHookStarted(final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        final JSONObject run = params.optJSONObject("run");
        if (run == null) {
            return;
        }
        final String hookId = run.optString("id", null);
        final String eventName = run.optString("eventName", null);
        final String handlerType = run.optString("handlerType", null);
        final StringBuilder desc = new StringBuilder("🪝 Hook started");
        if (eventName != null) {
            desc.append(": ").append(eventName);
        }
        if (handlerType != null) {
            desc.append(" (").append(handlerType).append(")");
        }
        final String description = desc.toString();
        asyncExec(new Runnable() {
            @Override
            public void run() {
                final ChatBubble bubble = UiListener.this.codexChatComposite.history.addBubble(ChatBubble.Kind.INFO, description, true);
                if (hookId != null) {
                    UiListener.this.codexChatComposite.hookBubblesById.put(hookId, bubble);
                }
            }
        });
    }

    @Override
    public void onHookCompleted(final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        final JSONObject run = params.optJSONObject("run");
        if (run == null) {
            return;
        }
        final String hookId = run.optString("id", null);
        final String status = run.optString("status", null);
        final long durationMs = run.optLong("durationMs", -1L);
        final StringBuilder statusText = new StringBuilder();
        if (status != null) {
            statusText.append(status);
        }
        if (durationMs >= 0) {
            if (statusText.length() > 0) {
                statusText.append(", ");
            }
            statusText.append(durationMs).append("ms");
        }
        final String finalStatus = statusText.toString();
        asyncExec(new Runnable() {
            @Override
            public void run() {
                if (hookId != null) {
                    final ChatBubble bubble = UiListener.this.codexChatComposite.hookBubblesById.remove(hookId);
                    if (bubble != null) {
                        bubble.setInfoStatus(finalStatus);
                        UiListener.this.codexChatComposite.history.reflow(true);
                        return;
                    }
                }
                // No matching started bubble; create a completed one.
                final StringBuilder desc = new StringBuilder("🪝 Hook completed");
                final String eventName = run.optString("eventName", null);
                if (eventName != null) {
                    desc.append(": ").append(eventName);
                }
                final ChatBubble bubble = UiListener.this.codexChatComposite.history.addBubble(ChatBubble.Kind.INFO, desc.toString(), true);
                bubble.setInfoStatus(finalStatus);
            }
        });
    }
}
