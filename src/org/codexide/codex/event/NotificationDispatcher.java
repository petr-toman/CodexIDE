package org.codexide.codex.event;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.model.AutoApprovalReviewCompleted;
import org.codexide.codex.model.AutoApprovalReviewStarted;
import org.codexide.codex.model.ExternalAgentImportStatus;
import org.codexide.codex.model.FileMatch;
import org.codexide.codex.model.FileUpdateChange;
import org.codexide.codex.model.JsonSupport;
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
import org.codexide.codex.rpc.NotificationHandler;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Routes raw JSON-RPC notifications to one or more {@link CodexEventListener}s,
 * decoding the well-known methods into typed callbacks.
 */
public final class NotificationDispatcher implements NotificationHandler {

    private static final Logger LOGGER = Logger.getLogger(NotificationDispatcher.class.getName());
    private final List<CodexEventListener> listeners;

    public NotificationDispatcher() {
        this.listeners = new CopyOnWriteArrayList<CodexEventListener>();
    }

    public void addListener(final CodexEventListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(final CodexEventListener listener) {
        listeners.remove(listener);
    }

    @Override
    public void onNotification(final String method, final JSONObject params) {
        if (method == null) {
            return;
        }
        final JSONObject safeParams = params == null ? new JSONObject() : params;
        // The method is resolved and the payload decoded once; the resulting event is then
        // delivered to every listener (decoding per listener multiplies the cost of every
        // streamed delta by the number of open views).
        final Event event = decode(method, safeParams);
        for (final CodexEventListener listener : listeners) {
            event.deliver(listener);
        }
    }

    /** A notification decoded once, ready to be delivered to any number of listeners. */
    private interface Event {
        void deliver(CodexEventListener listener);
    }

    private static Event decode(final String method, final JSONObject params) {
        if ("thread/started".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onThreadStarted(threadId, params);
        } else if ("thread/status/changed".equals(method)) {
            final String threadId = threadId(params);
            final ThreadStatus status = ThreadStatus.fromJson(params.optJSONObject("status"));
            return listener -> listener.onThreadStatusChanged(threadId, status);
        } else if ("thread/archived".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onThreadArchived(threadId);
        } else if ("thread/unarchived".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onThreadUnarchived(threadId);
        } else if ("thread/deleted".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onThreadDeleted(threadId);
        } else if ("thread/closed".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onThreadClosed(threadId);
        } else if ("thread/name/updated".equals(method)) {
            final String threadId = threadId(params);
            final String threadName = params.optString("threadName", null);
            return listener -> listener.onThreadNameUpdated(threadId, threadName, params);
        } else if ("thread/goal/updated".equals(method)) {
            final String threadId = threadId(params);
            final ThreadGoal goal = ThreadGoal.fromJson(params.optJSONObject("goal"));
            return listener -> listener.onThreadGoalUpdated(threadId, goal, params);
        } else if ("thread/goal/cleared".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onThreadGoalCleared(threadId, params);
        } else if ("thread/compacted".equals(method) || "context/compacted".equals(method)) {
            final String threadId = threadId(params);
            return listener -> listener.onContextCompacted(threadId, params);
        } else if ("error".equals(method)) {
            final String threadId = threadId(params);
            final TurnError error = TurnError.fromJson(params.optJSONObject("error"));
            final boolean willRetry = params.optBoolean("willRetry", false);
            return listener -> listener.onError(threadId, error, willRetry, params);
        } else if ("thread/tokenUsage/updated".equals(method)) {
            return listener -> listener.onTokenUsageUpdated(params);
        } else if ("turn/started".equals(method)) {
            final Turn turn = Turn.fromJson(params.optJSONObject("turn"));
            return listener -> listener.onTurnStarted(turn, params);
        } else if ("turn/completed".equals(method)) {
            final Turn turn = Turn.fromJson(params.optJSONObject("turn"));
            return listener -> listener.onTurnCompleted(turn, params);
        } else if ("turn/diff/updated".equals(method)) {
            return listener -> listener.onTurnDiffUpdated(params);
        } else if ("turn/plan/updated".equals(method)) {
            return listener -> listener.onTurnPlanUpdated(params);
        } else if ("item/started".equals(method)) {
            final ThreadItem item = ThreadItem.fromJson(params.optJSONObject("item"));
            return listener -> listener.onItemStarted(item, params);
        } else if ("item/completed".equals(method)) {
            final ThreadItem item = ThreadItem.fromJson(params.optJSONObject("item"));
            return listener -> listener.onItemCompleted(item, params);
        } else if ("item/agentMessage/delta".equals(method)) {
            final String itemId = itemId(params);
            final String delta = params.optString("delta", null);
            return listener -> listener.onAgentMessageDelta(itemId, delta, params);
        } else if ("item/reasoning/summaryTextDelta".equals(method)
                || "item/reasoning/textDelta".equals(method)) {
            final String itemId = itemId(params);
            final String delta = params.optString("delta", null);
            return listener -> listener.onReasoningDelta(itemId, delta, params);
        } else if ("item/commandExecution/outputDelta".equals(method)) {
            final String itemId = itemId(params);
            return listener -> listener.onCommandOutputDelta(itemId, params);
        } else if ("item/mcpToolCall/progress".equals(method)) {
            final String itemId = itemId(params);
            final String message = params.optString("message", null);
            return listener -> listener.onMcpToolCallProgress(itemId, message, params);
        } else if ("item/plan/delta".equals(method)) {
            final String itemId = itemId(params);
            final String delta = params.optString("delta", null);
            return listener -> listener.onPlanDelta(itemId, delta, params);
        } else if ("configWarning".equals(method)) {
            return listener -> listener.onConfigWarning(params);
        } else if ("warning".equals(method)) {
            return listener -> listener.onWarning(params);
        } else if ("deprecationNotice".equals(method)) {
            return listener -> listener.onDeprecationNotice(params);
        } else if ("guardianWarning".equals(method)) {
            final String threadId = threadId(params);
            final String message = params.optString("message", null);
            return listener -> listener.onGuardianWarning(threadId, message, params);
        } else if ("model/rerouted".equals(method)) {
            final String threadId = threadId(params);
            final String fromModel = params.optString("fromModel", null);
            final String toModel = params.optString("toModel", null);
            final String reason = params.optString("reason", null);
            return listener -> listener.onModelRerouted(threadId, fromModel, toModel, reason, params);
        } else if ("hook/started".equals(method)) {
            return listener -> listener.onHookStarted(params);
        } else if ("hook/completed".equals(method)) {
            return listener -> listener.onHookCompleted(params);
        } else if ("serverRequest/resolved".equals(method)) {
            return listener -> listener.onServerRequestResolved(params);
        } else if ("account/rateLimits/updated".equals(method)) {
            final RateLimits rateLimits = RateLimits.fromJson(params.optJSONObject("rateLimits"));
            return listener -> listener.onAccountRateLimitsUpdated(rateLimits);
        } else if ("app/list/updated".equals(method)) {
            return listener -> listener.onAppListUpdated(params);
        } else if ("account/login/completed".equals(method)) {
            validateRequired(method, params, "success");
            return new CallbackEvent(method, Boolean.valueOf(params.optBoolean("success", false)),
                    params.optString("loginId", null), params.optString("error", null));
        } else if ("account/updated".equals(method)) {
            return new CallbackEvent(method, params.optString("authMode", null),
                    params.optString("planType", null));
        } else if ("skills/changed".equals(method)) {
            return new CallbackEvent(method);
        } else if ("thread/settings/updated".equals(method)) {
            validateRequired(method, params, "threadId", "threadSettings");
            return new CallbackEvent(method, threadId(params),
                    ThreadSettings.fromJson(params.optJSONObject("threadSettings")));
        } else if ("fs/changed".equals(method)) {
            validateRequired(method, params, "watchId", "changedPaths");
            return new CallbackEvent(method, params.optString("watchId", null),
                    immutableStrings(params.optJSONArray("changedPaths")));
        } else if ("fuzzyFileSearch/sessionUpdated".equals(method)) {
            validateRequired(method, params, "sessionId", "query", "files");
            return new CallbackEvent(method, params.optString("sessionId", null),
                    params.optString("query", null), fileMatches(params.optJSONArray("files")));
        } else if ("fuzzyFileSearch/sessionCompleted".equals(method)) {
            validateRequired(method, params, "sessionId");
            return new CallbackEvent(method, params.optString("sessionId", null));
        } else if ("mcpServer/oauthLogin/completed".equals(method)) {
            validateRequired(method, params, "name", "success");
            return new CallbackEvent(method, params.optString("name", null),
                    Boolean.valueOf(params.optBoolean("success", false)), params.optString("error", null),
                    params.optString("threadId", null));
        } else if ("mcpServer/startupStatus/updated".equals(method)) {
            validateRequired(method, params, "name", "status");
            return new CallbackEvent(method, McpServerStartupStatus.fromJson(params));
        } else if ("command/exec/outputDelta".equals(method)) {
            validateRequired(method, params, "processId", "stream", "deltaBase64", "capReached");
            return new CallbackEvent(method, params.optString("processId", null), outputStream(params),
                    decodeBase64(method, params.optString("deltaBase64", null)),
                    Boolean.valueOf(params.optBoolean("capReached", false)));
        } else if ("process/outputDelta".equals(method)) {
            validateRequired(method, params, "processHandle", "stream", "deltaBase64", "capReached");
            return new CallbackEvent(method, params.optString("processHandle", null), outputStream(params),
                    decodeBase64(method, params.optString("deltaBase64", null)),
                    Boolean.valueOf(params.optBoolean("capReached", false)));
        } else if ("process/exited".equals(method)) {
            validateRequired(method, params, "processHandle", "exitCode", "stdout", "stdoutCapReached",
                    "stderr", "stderrCapReached");
            return new CallbackEvent(method, ProcessExitResult.fromJson(params));
        } else if ("item/commandExecution/terminalInteraction".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "itemId", "processId", "stdin");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null), itemId(params),
                    params.optString("processId", null), params.optString("stdin", null));
        } else if ("item/fileChange/outputDelta".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "itemId", "delta");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null), itemId(params),
                    params.optString("delta", null));
        } else if ("item/fileChange/patchUpdated".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "itemId", "changes");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null), itemId(params),
                    fileChanges(params.optJSONArray("changes")));
        } else if ("item/reasoning/summaryPartAdded".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "itemId", "summaryIndex");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null), itemId(params),
                    Long.valueOf(params.optLong("summaryIndex", 0L)));
        } else if ("item/autoApprovalReview/started".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "reviewId", "startedAtMs", "action", "review");
            return new CallbackEvent(method, AutoApprovalReviewStarted.fromJson(params));
        } else if ("item/autoApprovalReview/completed".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "reviewId", "startedAtMs", "completedAtMs",
                    "decisionSource", "action", "review");
            return new CallbackEvent(method, AutoApprovalReviewCompleted.fromJson(params));
        } else if ("model/verification".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "verifications");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null),
                    modelVerifications(params.optJSONArray("verifications")));
        } else if ("turn/moderationMetadata".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "metadata");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null),
                    params.opt("metadata"));
        } else if ("model/safetyBuffering/updated".equals(method)) {
            validateRequired(method, params, "threadId", "turnId", "model", "reasons", "showBufferingUi", "useCases");
            return new CallbackEvent(method, threadId(params), params.optString("turnId", null),
                    ModelSafetyBufferingState.fromJson(params));
        } else if ("remoteControl/status/changed".equals(method)) {
            validateRequired(method, params, "installationId", "serverName", "status");
            return new CallbackEvent(method, RemoteControlStatus.fromJson(params));
        } else if ("externalAgentConfig/import/progress".equals(method)) {
            validateRequired(method, params, "importId", "itemTypeResults");
            return new CallbackEvent(method, ExternalAgentImportStatus.fromJson(params));
        } else if ("externalAgentConfig/import/completed".equals(method)) {
            validateRequired(method, params, "importId", "itemTypeResults");
            return new CallbackEvent(method, ExternalAgentImportStatus.fromJson(params));
        } else if ("windows/worldWritableWarning".equals(method)) {
            validateRequired(method, params, "samplePaths", "extraCount", "failedScan");
            return new CallbackEvent(method, immutableStrings(params.optJSONArray("samplePaths")),
                    Long.valueOf(params.optLong("extraCount", 0L)),
                    Boolean.valueOf(params.optBoolean("failedScan", false)));
        } else if ("windowsSandbox/setupCompleted".equals(method)) {
            validateRequired(method, params, "mode", "success");
            return new CallbackEvent(method,
                    WindowsSandboxSetupMode.fromWire(params.optString("mode", null)),
                    Boolean.valueOf(params.optBoolean("success", false)), params.optString("error", null));
        } else if (method.startsWith("thread/realtime/")) {
            return decodeRealtime(method, params);
        } else {
            return listener -> listener.onOtherNotification(method, params);
        }
    }

    private static Event decodeRealtime(final String method, final JSONObject params) {
        final String threadId = threadId(params);
        if ("thread/realtime/started".equals(method)) {
            return listener -> listener.onRealtimeStarted(threadId, params);
        } else if ("thread/realtime/sdp".equals(method)) {
            final String sdp = params.optString("sdp", null);
            return listener -> listener.onRealtimeSdp(threadId, sdp, params);
        } else if ("thread/realtime/itemAdded".equals(method)) {
            return listener -> listener.onRealtimeItemAdded(threadId, params);
        } else if ("thread/realtime/transcript/delta".equals(method)) {
            final String role = params.optString("role", null);
            final String delta = params.optString("delta", null);
            return listener -> listener.onRealtimeTranscriptDelta(threadId, role, delta, params);
        } else if ("thread/realtime/transcript/done".equals(method)) {
            final String role = params.optString("role", null);
            final String text = params.optString("text", null);
            return listener -> listener.onRealtimeTranscriptDone(threadId, role, text, params);
        } else if ("thread/realtime/outputAudio/delta".equals(method)) {
            return listener -> listener.onRealtimeOutputAudioDelta(threadId, params);
        } else if ("thread/realtime/error".equals(method)) {
            final String message = params.optString("message", null);
            return listener -> listener.onRealtimeError(threadId, message, params);
        } else if ("thread/realtime/closed".equals(method)) {
            final String reason = params.optString("reason", null);
            return listener -> listener.onRealtimeClosed(threadId, reason, params);
        } else {
            return listener -> listener.onOtherNotification(method, params);
        }
    }

    private static String threadId(final JSONObject params) {
        return params.optString("threadId", null);
    }

    private static String itemId(final JSONObject params) {
        return params.optString("itemId", params.optString("id", null));
    }

    private static void validateRequired(final String method, final JSONObject params, final String... keys) {
        final int count = keys.length;
        int i = 0;
        for (i = 0; i < count; i++) {
            if (!params.has(keys[i]) || params.isNull(keys[i])) {
                LOGGER.log(Level.WARNING, "Notification " + method + " is missing required field " + keys[i]);
            }
        }
    }

    private static List<String> immutableStrings(final JSONArray array) {
        return Collections.unmodifiableList(JsonSupport.toStringList(array));
    }

    private static List<FileMatch> fileMatches(final JSONArray array) {
        final List<FileMatch> result = new ArrayList<FileMatch>();
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                final FileMatch match = FileMatch.fromJson(array.optJSONObject(i));
                if (match != null) {
                    result.add(match);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static List<FileUpdateChange> fileChanges(final JSONArray array) {
        final List<FileUpdateChange> result = new ArrayList<FileUpdateChange>();
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                final FileUpdateChange change = FileUpdateChange.fromJson(array.optJSONObject(i));
                if (change != null) {
                    result.add(change);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static List<ModelVerification> modelVerifications(final JSONArray array) {
        final List<ModelVerification> result = new ArrayList<ModelVerification>();
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                result.add(ModelVerification.fromWire(array.optString(i, null)));
            }
        }
        return Collections.unmodifiableList(result);
    }

    private static OutputStreamKind outputStream(final JSONObject params) {
        final Object stream = params.opt("stream");
        if (stream instanceof String) {
            return OutputStreamKind.fromWire((String) stream);
        }
        if (stream instanceof JSONObject) {
            return OutputStreamKind.fromWire(((JSONObject) stream).optString("type", null));
        }
        return OutputStreamKind.UNKNOWN;
    }

    private static byte[] decodeBase64(final String method, final String encoded) {
        if (encoded == null) {
            return new byte[0];
        }
        try {
            return Base64.getDecoder().decode(encoded);
        } catch (final IllegalArgumentException ex) {
            LOGGER.log(Level.WARNING, "Notification " + method + " contains invalid Base64 output", ex);
            return new byte[0];
        }
    }

    /** Event implementation used by the additional v2 callback surface. */
    private static final class CallbackEvent implements Event {
        private final String method;
        private final Object[] values;

        private CallbackEvent(final String method, final Object... values) {
            this.method = method;
            this.values = values;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void deliver(final CodexEventListener listener) {
            if ("account/login/completed".equals(method)) {
                listener.onAccountLoginCompleted(((Boolean) values[0]).booleanValue(), (String) values[1],
                        (String) values[2]);
            } else if ("account/updated".equals(method)) {
                listener.onAccountUpdated((String) values[0], (String) values[1]);
            } else if ("skills/changed".equals(method)) {
                listener.onSkillsChanged();
            } else if ("thread/settings/updated".equals(method)) {
                listener.onThreadSettingsUpdated((String) values[0], (ThreadSettings) values[1]);
            } else if ("fs/changed".equals(method)) {
                listener.onFsChanged((String) values[0], (List<String>) values[1]);
            } else if ("fuzzyFileSearch/sessionUpdated".equals(method)) {
                listener.onFuzzyFileSearchSessionUpdated((String) values[0], (String) values[1],
                        (List<FileMatch>) values[2]);
            } else if ("fuzzyFileSearch/sessionCompleted".equals(method)) {
                listener.onFuzzyFileSearchSessionCompleted((String) values[0]);
            } else if ("mcpServer/oauthLogin/completed".equals(method)) {
                listener.onMcpServerOauthLoginCompleted((String) values[0], ((Boolean) values[1]).booleanValue(),
                        (String) values[2], (String) values[3]);
            } else if ("mcpServer/startupStatus/updated".equals(method)) {
                listener.onMcpServerStartupStatusUpdated((McpServerStartupStatus) values[0]);
            } else if ("command/exec/outputDelta".equals(method)) {
                listener.onCommandExecOutputDelta((String) values[0], (OutputStreamKind) values[1],
                        (byte[]) values[2], ((Boolean) values[3]).booleanValue());
            } else if ("process/outputDelta".equals(method)) {
                listener.onProcessOutputDelta((String) values[0], (OutputStreamKind) values[1],
                        (byte[]) values[2], ((Boolean) values[3]).booleanValue());
            } else if ("process/exited".equals(method)) {
                listener.onProcessExited((ProcessExitResult) values[0]);
            } else if ("item/commandExecution/terminalInteraction".equals(method)) {
                listener.onTerminalInteraction((String) values[0], (String) values[1], (String) values[2],
                        (String) values[3], (String) values[4]);
            } else if ("item/fileChange/outputDelta".equals(method)) {
                listener.onFileChangeOutputDelta((String) values[0], (String) values[1], (String) values[2],
                        (String) values[3]);
            } else if ("item/fileChange/patchUpdated".equals(method)) {
                listener.onFileChangePatchUpdated((String) values[0], (String) values[1], (String) values[2],
                        (List<FileUpdateChange>) values[3]);
            } else if ("item/reasoning/summaryPartAdded".equals(method)) {
                listener.onReasoningSummaryPartAdded((String) values[0], (String) values[1], (String) values[2],
                        ((Long) values[3]).longValue());
            } else if ("item/autoApprovalReview/started".equals(method)) {
                listener.onAutoApprovalReviewStarted((AutoApprovalReviewStarted) values[0]);
            } else if ("item/autoApprovalReview/completed".equals(method)) {
                listener.onAutoApprovalReviewCompleted((AutoApprovalReviewCompleted) values[0]);
            } else if ("model/verification".equals(method)) {
                listener.onModelVerification((String) values[0], (String) values[1],
                        (List<ModelVerification>) values[2]);
            } else if ("turn/moderationMetadata".equals(method)) {
                listener.onTurnModerationMetadata((String) values[0], (String) values[1], values[2]);
            } else if ("model/safetyBuffering/updated".equals(method)) {
                listener.onModelSafetyBufferingUpdated((String) values[0], (String) values[1],
                        (ModelSafetyBufferingState) values[2]);
            } else if ("remoteControl/status/changed".equals(method)) {
                listener.onRemoteControlStatusChanged((RemoteControlStatus) values[0]);
            } else if ("externalAgentConfig/import/progress".equals(method)) {
                listener.onExternalAgentConfigImportProgress((ExternalAgentImportStatus) values[0]);
            } else if ("externalAgentConfig/import/completed".equals(method)) {
                listener.onExternalAgentConfigImportCompleted((ExternalAgentImportStatus) values[0]);
            } else if ("windows/worldWritableWarning".equals(method)) {
                listener.onWindowsWorldWritableWarning((List<String>) values[0], ((Long) values[1]).longValue(),
                        ((Boolean) values[2]).booleanValue());
            } else if ("windowsSandbox/setupCompleted".equals(method)) {
                listener.onWindowsSandboxSetupCompleted((WindowsSandboxSetupMode) values[0],
                        ((Boolean) values[1]).booleanValue(), (String) values[2]);
            }
        }
    }
}
