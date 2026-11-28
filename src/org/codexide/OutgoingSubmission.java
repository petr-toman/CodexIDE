package org.codexide;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.codexide.codex.model.ApprovalPolicy;
import org.codexide.codex.model.ThreadItem;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/** An immutable submission snapshot with conservative, monotonic delivery tracking. */
final class OutgoingSubmission {
    enum State { SENDING, ACCEPTED, FAILED, UNKNOWN }
    final QueuedMessage message;
    final JSONArray wireInput;
    private Set<String> earlierItemIds;
    private final String previousUserItem;
    private State state = State.SENDING;

    OutgoingSubmission(final QueuedMessage message, final JSONArray wireInput, final Set<String> earlierIds) {
        this(message, wireInput, earlierIds, null);
    }

    OutgoingSubmission(final QueuedMessage message, final JSONArray wireInput, final Set<String> earlierIds,
            final String previousUserItem) {
        this.message = new QueuedMessage(message.text(), message.ideContext(), message.images(), message.permissions());
        this.wireInput = new JSONArray(wireInput.toString());
        this.earlierItemIds = new HashSet<>(earlierIds);
        this.previousUserItem = previousUserItem;
    }
    synchronized State state() { return state; }
    synchronized void accepted() { state = State.ACCEPTED; }
    synchronized void failed(final boolean unknown) {
        if (state != State.ACCEPTED) { state = unknown ? State.UNKNOWN : State.FAILED; }
    }
    synchronized void disconnected() { if (state == State.SENDING) { state = State.UNKNOWN; } }

    /** Positive evidence only. Missing/incomplete history never proves non-delivery. */
    synchronized boolean matches(final ThreadItem item) {
        if (item == null || !item.isType("userMessage") || item.id() == null || earlierItemIds.contains(item.id())) { return false; }
        final JSONArray content = item.raw().optJSONArray("content");
        if (content == null || content.size() != wireInput.size()) { return false; }
        for (int i = 0; i < content.size(); i++) {
            final JSONObject expected = wireInput.optJSONObject(i), actual = content.optJSONObject(i);
            if (expected == null || actual == null) { return false; }
            final String type = expected.optString("type", "");
            if (!type.equals(actual.optString("type", ""))) { return false; }
            final String[] keys = switch (type) {
                case "text" -> new String[] { "text" };
                case "localImage" -> new String[] { "path" };
                case "image" -> new String[] { "imageUrl" };
                case "skill", "mention" -> new String[] { "name", "path" };
                default -> new String[0];
            };
            if (keys.length == 0) { return false; }
            for (final String key : keys) {
                if (!expected.optString(key, "").equals(actual.optString(key, ""))) { return false; }
            }
        }
        return true;
    }
    ThreadItem findInHistory(final Iterable<ThreadItem> chronological) {
        boolean afterPredecessor = previousUserItem == null;
        for (final ThreadItem item : chronological) {
            if (item == null) { continue; }
            if (afterPredecessor && matches(item)) { return item; }
            if (previousUserItem != null && previousUserItem.equals(item.id())) { afterPredecessor = true; }
        }
        return null;
    }

    synchronized void releaseEarlierItems() { earlierItemIds = Set.of(); }

    synchronized JSONObject toJson() {
        final JSONObject json = new JSONObject();
        json.put("text", message.text()); json.putOpt("context", message.ideContext());
        final JSONArray images = new JSONArray(); for (final String image : message.images()) { images.add(image); }
        json.put("images", images); json.put("wireInput", wireInput);
        if (message.permissions() != null) {
            json.put("mode", message.permissions().mode()).put("approval", message.permissions().approval().wire());
        }
        final JSONArray ids = new JSONArray(); for (final String id : earlierItemIds) { ids.add(id); }
        json.put("earlierIds", ids).putOpt("previousUserItem", previousUserItem);
        json.put("state", state().name());
        return json;
    }
    static OutgoingSubmission fromJson(final JSONObject json) {
        final List<String> images = new ArrayList<>(); final Set<String> ids = new HashSet<>();
        final JSONArray imageArray = json.optJSONArray("images"), idArray = json.optJSONArray("earlierIds");
        if (imageArray != null) { for (int i = 0; i < imageArray.size(); i++) { images.add(imageArray.optString(i, "")); } }
        if (idArray != null) { for (int i = 0; i < idArray.size(); i++) { ids.add(idArray.optString(i, "")); } }
        final JSONArray wire = json.optJSONArray("wireInput");
        final int mode = json.optInt("mode", -1);
        final ApprovalPolicy approval = ApprovalPolicy.fromWire(json.optString("approval", null));
        final QueuedMessage.Permissions permissions = mode >= 0 && mode < ChatModeHelp.LABELS.length && approval != null
                ? new QueuedMessage.Permissions(mode, approval) : null;
        final OutgoingSubmission result = new OutgoingSubmission(new QueuedMessage(json.optString("text", ""),
                json.optString("context", null), images, permissions), wire == null ? new JSONArray() : wire, ids, json.optString("previousUserItem", null));
        // A restart cannot prove that an in-flight request failed to reach its server.
        result.state = "FAILED".equals(json.optString("state", "")) ? State.FAILED : State.UNKNOWN;
        return result;
    }
}
