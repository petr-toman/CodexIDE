package org.codexide.codex.api;

import java.util.List;

import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.GitInfo;
import org.codexide.codex.model.JsonSupport;
import org.codexide.codex.model.Page;
import org.codexide.codex.model.ThreadGoal;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.model.Turn;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Thread lifecycle and management methods ({@code thread/*}).
 */
public final class ThreadApi {

    private final JsonRpcPeer peer;

    public ThreadApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public CodexThread start(final ThreadStartParams params) {
        final JSONObject result = peer.call("thread/start", params == null ? new JSONObject() : params.toJson());
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public CodexThread resume(final String threadId, final ThreadStartParams overrides) {
        return resume(threadId, overrides, false);
    }

    public CodexThread resume(final String threadId, final ThreadStartParams overrides, final boolean excludeTurns) {
        final JSONObject params = overrides == null ? new JSONObject() : overrides.toJson();
        params.put("threadId", threadId);
        if (excludeTurns) { params.put("excludeTurns", true); }
        final JSONObject result = peer.call("thread/resume", params);
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public CodexThread fork(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        final JSONObject result = peer.call("thread/fork", params);
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public CodexThread read(final String threadId, final boolean includeTurns) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("includeTurns", includeTurns);
        final JSONObject result = peer.call("thread/read", params);
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public Page<CodexThread> list() {
        return list(new JSONObject());
    }

    /**
     * Lists stored threads. Pass any combination of {@code cursor}, {@code limit},
     * {@code sortKey}, {@code modelProviders}, {@code sourceKinds},
     * {@code archived}, {@code cwd}, and {@code searchTerm} in {@code filters}.
     */
    public Page<CodexThread> list(final JSONObject filters) {
        final JSONObject result = peer.call("thread/list", filters == null ? new JSONObject() : filters);
        return Page.fromJson(result, ModelFactories.THREAD);
    }

    public Page<Turn> turnsList(final String threadId,
                                final int limit,
                                final String sortDirection,
                                final String itemsView,
                                final String cursor) {
        return turnsList(threadId, limit, sortDirection, itemsView, cursor,
                JsonRpcPeer.timeoutFor("thread/turns/list"));
    }

    public Page<Turn> turnsList(final String threadId, final int limit, final String sortDirection,
            final String itemsView, final String cursor, final long timeoutMillis) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("limit", limit);
        params.putOpt("sortDirection", sortDirection);
        params.putOpt("itemsView", itemsView);
        params.putOpt("cursor", cursor);
        final JSONObject result = peer.call("thread/turns/list", params, timeoutMillis);
        return Page.fromJson(result, ModelFactories.TURN);
    }

    public List<String> loadedList() {
        final JSONObject result = peer.call("thread/loaded/list", new JSONObject());
        return JsonSupport.toStringList(result.optJSONArray("data"));
    }

    public void setName(final String threadId, final String name) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("name", name);
        peer.call("thread/name/set", params);
    }

    public ThreadGoal goalSet(final String threadId,
                              final String objective,
                              final String status,
                              final Long tokenBudget) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.putOpt("objective", objective);
        params.putOpt("status", status);
        params.putOpt("tokenBudget", tokenBudget);
        final JSONObject result = peer.call("thread/goal/set", params);
        return ThreadGoal.fromJson(result.optJSONObject("goal"));
    }

    public ThreadGoal goalGet(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        final JSONObject result = peer.call("thread/goal/get", params);
        return ThreadGoal.fromJson(result.optJSONObject("goal"));
    }

    public void goalClear(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        peer.call("thread/goal/clear", params);
    }

    public CodexThread metadataUpdate(final String threadId, final GitInfo gitInfo) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        if (gitInfo != null) {
            params.put("gitInfo", gitInfo.toJson());
        }
        final JSONObject result = peer.call("thread/metadata/update", params);
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public void archive(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        peer.call("thread/archive", params);
    }

    /**
     * Permanently deletes a thread ({@code thread/delete}). Unlike
     * {@link #archive}, this cannot be undone; the server confirms with a
     * {@code thread/deleted} notification.
     */
    public void delete(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        peer.call("thread/delete", params);
    }

    public CodexThread unarchive(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        final JSONObject result = peer.call("thread/unarchive", params);
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public String unsubscribe(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        final JSONObject result = peer.call("thread/unsubscribe", params);
        return result.optString("status", null);
    }

    public void compactStart(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        peer.call("thread/compact/start", params);
    }

    public void shellCommand(final String threadId, final String command) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("command", command);
        peer.call("thread/shellCommand", params);
    }

    public void backgroundTerminalsClean(final String threadId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        peer.call("thread/backgroundTerminals/clean", params);
    }

    public CodexThread rollback(final String threadId, final int numTurns) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("numTurns", numTurns);
        final JSONObject result = peer.call("thread/rollback", params);
        return CodexThread.fromJson(result.optJSONObject("thread"));
    }

    public void injectItems(final String threadId, final JSONArray items) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("items", items == null ? new JSONArray() : items);
        peer.call("thread/inject_items", params);
    }
}
