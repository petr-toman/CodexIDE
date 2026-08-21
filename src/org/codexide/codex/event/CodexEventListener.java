package org.codexide.codex.event;

import java.util.List;

import org.codexide.codex.model.AutoApprovalReviewCompleted;
import org.codexide.codex.model.AutoApprovalReviewStarted;
import org.codexide.codex.model.ExternalAgentImportStatus;
import org.codexide.codex.model.FileMatch;
import org.codexide.codex.model.FileUpdateChange;
import org.codexide.codex.model.McpServerStartupStatus;
import org.codexide.codex.model.ModelSafetyBufferingState;
import org.codexide.codex.model.ModelVerification;
import org.codexide.codex.model.OutputStreamKind;
import org.codexide.codex.model.ProcessExitResult;
import org.codexide.codex.model.RateLimits;
import org.codexide.codex.model.RemoteControlStatus;
import org.codexide.codex.model.ThreadGoal;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadSettings;
import org.codexide.codex.model.ThreadStatus;
import org.codexide.codex.model.Turn;
import org.codexide.codex.model.TurnError;
import org.codexide.codex.model.WindowsSandboxSetupMode;
import org.codexide.json.JSONObject;

/**
 * Receives App Server notifications as typed callbacks. All methods have a no-op default so
 * implementations override only what they need. Notifications are delivered in order on the
 * transport reader thread, so callbacks should return quickly.
 */
public interface CodexEventListener {

    default void onAccountLoginCompleted(final boolean success, final String loginId, final String error) {
        // no-op
    }

    default void onAccountUpdated(final String authMode, final String planType) {
        // no-op
    }

    default void onSkillsChanged() {
        // no-op
    }

    default void onThreadStarted(final String threadId, final JSONObject params) {
        // no-op
    }

    default void onThreadStatusChanged(final String threadId, final ThreadStatus status) {
        // no-op
    }

    default void onThreadSettingsUpdated(final String threadId, final ThreadSettings settings) {
        // no-op
    }

    default void onThreadArchived(final String threadId) {
        // no-op
    }

    default void onThreadUnarchived(final String threadId) {
        // no-op
    }

    /**
     * A thread was permanently deleted ({@code thread/deleted}). Distinct from
     * {@link #onThreadArchived(String)}: the thread no longer exists server-side.
     */
    default void onThreadDeleted(final String threadId) {
        // no-op
    }

    /**
     * A thread was renamed ({@code thread/name/updated}). {@code threadName} may be {@code null}
     * when the name was cleared.
     */
    default void onThreadNameUpdated(final String threadId, final String threadName, final JSONObject params) {
        // no-op
    }

    /**
     * A thread goal was set or changed ({@code thread/goal/updated}), possibly by another client.
     */
    default void onThreadGoalUpdated(final String threadId, final ThreadGoal goal, final JSONObject params) {
        // no-op
    }

    /**
     * A thread goal was cleared ({@code thread/goal/cleared}).
     */
    default void onThreadGoalCleared(final String threadId, final JSONObject params) {
        // no-op
    }

    /**
     * Context compaction finished for a thread. Maps to the deprecated {@code thread/compacted}
     * notification (a.k.a. {@code context/compacted}).
     */
    default void onContextCompacted(final String threadId, final JSONObject params) {
        // no-op
    }

    default void onThreadClosed(final String threadId) {
        // no-op
    }

    default void onTokenUsageUpdated(final JSONObject params) {
        // no-op
    }

    default void onTurnStarted(final Turn turn) {
        // no-op
    }

    default void onTurnCompleted(final Turn turn) {
        // no-op
    }

    /**
     * Variant carrying the raw notification params (which include the {@code threadId}), for
     * listeners tracking several threads at once. The default delegates to
     * {@link #onTurnStarted(Turn)}.
     */
    default void onTurnStarted(final Turn turn, final JSONObject params) {
        onTurnStarted(turn);
    }

    /** See {@link #onTurnStarted(Turn, JSONObject)}. */
    default void onTurnCompleted(final Turn turn, final JSONObject params) {
        onTurnCompleted(turn);
    }

    default void onTurnDiffUpdated(final JSONObject params) {
        // no-op
    }

    default void onTurnPlanUpdated(final JSONObject params) {
        // no-op
    }

    default void onItemStarted(final ThreadItem item) {
        // no-op
    }

    default void onItemCompleted(final ThreadItem item) {
        // no-op
    }

    /** See {@link #onTurnStarted(Turn, JSONObject)}. */
    default void onItemStarted(final ThreadItem item, final JSONObject params) {
        onItemStarted(item);
    }

    /** See {@link #onTurnStarted(Turn, JSONObject)}. */
    default void onItemCompleted(final ThreadItem item, final JSONObject params) {
        onItemCompleted(item);
    }

    default void onAgentMessageDelta(final String itemId, final String delta, final JSONObject params) {
        // no-op
    }

    default void onReasoningDelta(final String itemId, final String delta, final JSONObject params) {
        // no-op
    }

    /**
     * EXPERIMENTAL {@code item/plan/delta}: streamed text of a proposed plan item. The completed
     * plan item is authoritative and may not match the concatenation of the deltas.
     */
    default void onPlanDelta(final String itemId, final String delta, final JSONObject params) {
        // no-op
    }

    default void onCommandOutputDelta(final String itemId, final JSONObject params) {
        // no-op
    }

    default void onCommandExecOutputDelta(final String processId, final OutputStreamKind stream, final byte[] delta, final boolean capReached) {
        // no-op
    }

    default void onProcessOutputDelta(final String processHandle, final OutputStreamKind stream, final byte[] delta, final boolean capReached) {
        // no-op
    }

    default void onProcessExited(final ProcessExitResult result) {
        // no-op
    }

    default void onTerminalInteraction(final String threadId, final String turnId, final String itemId, final String processId, final String stdin) {
        // no-op
    }

    /** Deprecated legacy apply-patch output notification. */
    default void onFileChangeOutputDelta(final String threadId, final String turnId, final String itemId, final String delta) {
        // no-op
    }

    default void onFileChangePatchUpdated(final String threadId, final String turnId, final String itemId, final List<FileUpdateChange> changes) {
        // no-op
    }

    /**
     * {@code item/mcpToolCall/progress}: human-readable progress message for a running MCP tool
     * call item.
     */
    default void onMcpToolCallProgress(final String itemId, final String message, final JSONObject params) {
        // no-op
    }

    default void onMcpServerOauthLoginCompleted(final String name, final boolean success, final String error, final String threadId) {
        // no-op
    }

    default void onMcpServerStartupStatusUpdated(final McpServerStartupStatus status) {
        // no-op
    }

    /**
     * Server-reported {@code error} notification for a turn. {@code willRetry} is {@code true} when
     * the server will transparently retry the failed request.
     */
    default void onError(final String threadId, final TurnError error, final boolean willRetry, final JSONObject params) {
        // no-op
    }

    default void onConfigWarning(final JSONObject params) {
        // no-op
    }

    default void onWarning(final JSONObject params) {
        // no-op
    }

    /**
     * {@code deprecationNotice}: a feature or option in use is deprecated. {@code params} carries a
     * {@code summary} and optional {@code details} (migration steps or rationale). Not scoped to a
     * thread.
     */
    default void onDeprecationNotice(final JSONObject params) {
        // no-op
    }

    /**
     * {@code guardianWarning}: safety guardian warning for a thread, meant to be shown to the user.
     */
    default void onGuardianWarning(final String threadId, final String message, final JSONObject params) {
        // no-op
    }

    /**
     * {@code model/rerouted}: the server rerouted the turn to another model ({@code reason} e.g.
     * {@code highRiskCyberActivity}).
     */
    default void onModelRerouted(final String threadId, final String fromModel, final String toModel, final String reason, final JSONObject params) {
        // no-op
    }

    default void onHookStarted(final JSONObject params) {
        // no-op
    }

    default void onHookCompleted(final JSONObject params) {
        // no-op
    }

    default void onServerRequestResolved(final JSONObject params) {
        // no-op
    }

    /** Rolling {@code account/rateLimits/updated} snapshot (not scoped to a thread). */
    default void onAccountRateLimitsUpdated(final RateLimits rateLimits) {
        // no-op
    }

    /**
     * EXPERIMENTAL {@code app/list/updated}: the list of available apps (connectors) changed.
     * {@code params.data} carries the full new list of app infos ({@code id}, {@code name}, ...),
     * so no re-fetch is needed.
     */
    default void onAppListUpdated(final JSONObject params) {
        // no-op
    }

    default void onFsChanged(final String watchId, final List<String> changedPaths) {
        // no-op
    }

    default void onFuzzyFileSearchSessionUpdated(final String sessionId, final String query, final List<FileMatch> files) {
        // no-op
    }

    default void onFuzzyFileSearchSessionCompleted(final String sessionId) {
        // no-op
    }

    default void onReasoningSummaryPartAdded(final String threadId, final String turnId, final String itemId, final long summaryIndex) {
        // no-op
    }

    default void onAutoApprovalReviewStarted(final AutoApprovalReviewStarted event) {
        // no-op
    }

    default void onAutoApprovalReviewCompleted(final AutoApprovalReviewCompleted event) {
        // no-op
    }

    default void onModelVerification(final String threadId, final String turnId, final List<ModelVerification> verifications) {
        // no-op
    }

    default void onTurnModerationMetadata(final String threadId, final String turnId, final Object metadata) {
        // no-op
    }

    default void onModelSafetyBufferingUpdated(final String threadId, final String turnId, final ModelSafetyBufferingState state) {
        // no-op
    }

    default void onRemoteControlStatusChanged(final RemoteControlStatus status) {
        // no-op
    }

    default void onExternalAgentConfigImportProgress(final ExternalAgentImportStatus status) {
        // no-op
    }

    default void onExternalAgentConfigImportCompleted(final ExternalAgentImportStatus status) {
        // no-op
    }

    default void onWindowsWorldWritableWarning(final List<String> samplePaths, final long extraCount, final boolean failedScan) {
        // no-op
    }

    default void onWindowsSandboxSetupCompleted(final WindowsSandboxSetupMode mode, final boolean success, final String error) {
        // no-op
    }

    // ------------------------------------------------------------------
    // EXPERIMENTAL thread/realtime/* notifications (voice mode). Emitted
    // while a realtime (voice) session is active on a thread. This client
    // offers no way to start one, but the callbacks are surfaced so
    // embedders implementing voice do not lose the events.
    // ------------------------------------------------------------------

    /**
     * {@code thread/realtime/started}: realtime startup was accepted. {@code params} carries
     * {@code realtimeSessionId} and {@code version}.
     */
    default void onRealtimeStarted(final String threadId, final JSONObject params) {
        // no-op
    }

    /** {@code thread/realtime/sdp}: remote SDP for a WebRTC realtime session. */
    default void onRealtimeSdp(final String threadId, final String sdp, final JSONObject params) {
        // no-op
    }

    /**
     * {@code thread/realtime/itemAdded}: raw non-audio realtime item emitted by the backend
     * ({@code params.item}).
     */
    default void onRealtimeItemAdded(final String threadId, final JSONObject params) {
        // no-op
    }

    /**
     * {@code thread/realtime/transcript/delta}: live transcript delta. {@code role} identifies the
     * speaker (user or assistant).
     */
    default void onRealtimeTranscriptDelta(final String threadId, final String role, final String delta, final JSONObject params) {
        // no-op
    }

    /** {@code thread/realtime/transcript/done}: final text of a transcript part. */
    default void onRealtimeTranscriptDone(final String threadId, final String role, final String text, final JSONObject params) {
        // no-op
    }

    /**
     * {@code thread/realtime/outputAudio/delta}: streamed output audio. {@code params.audio} is an
     * audio chunk ({@code data} base64 PCM, {@code sampleRate}, {@code numChannels}).
     */
    default void onRealtimeOutputAudioDelta(final String threadId, final JSONObject params) {
        // no-op
    }

    /** {@code thread/realtime/error}: the realtime session reported an error. */
    default void onRealtimeError(final String threadId, final String message, final JSONObject params) {
        // no-op
    }

    /** {@code thread/realtime/closed}: the realtime transport closed. */
    default void onRealtimeClosed(final String threadId, final String reason, final JSONObject params) {
        // no-op
    }

    /**
     * Called for any notification not surfaced by a dedicated callback above.
     */
    default void onOtherNotification(final String method, final JSONObject params) {
        // no-op
    }
}
