package org.codexide.codex.api;

import java.util.List;

import org.codexide.codex.model.InputItem;
import org.codexide.codex.model.Turn;
import org.codexide.codex.model.TurnStartParams;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Turn lifecycle methods ({@code turn/*}).
 */
public final class TurnApi {

    private final JsonRpcPeer peer;

    public TurnApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public Turn start(final TurnStartParams params) {
        final JSONObject result = peer.call("turn/start", params.toJson());
        return Turn.fromJson(result.optJSONObject("turn"));
    }

    /**
     * Convenience: start a turn with a single text message.
     */
    public Turn start(final String threadId, final String text) {
        return start(new TurnStartParams(threadId).addText(text));
    }

    /**
     * Appends input to the active in-flight turn. Returns the accepted turn id.
     */
    public String steer(final String threadId, final String expectedTurnId, final List<InputItem> input) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("expectedTurnId", expectedTurnId);
        final JSONArray array = new JSONArray();
        if (input != null) {
            final int count = input.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                array.add(input.get(i).toJson());
            }
        }
        params.put("input", array);
        final JSONObject result = peer.call("turn/steer", params);
        return result.optString("turnId", null);
    }

    public String steerText(final String threadId, final String expectedTurnId, final String text) {
        final java.util.ArrayList<InputItem> input = new java.util.ArrayList<InputItem>();
        input.add(InputItem.text(text));
        return steer(threadId, expectedTurnId, input);
    }

    /**
     * Requests cancellation of an in-flight turn. The turn ends with status
     * {@code interrupted}.
     */
    public void interrupt(final String threadId, final String turnId) {
        final JSONObject params = new JSONObject();
        params.put("threadId", threadId);
        params.put("turnId", turnId);
        peer.call("turn/interrupt", params);
    }
}
