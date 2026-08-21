package org.codexide.codex.rpc;

import org.codexide.json.JSONObject;

/**
 * A JSON-RPC error object: {@code { code, message, data? }}.
 */
public final class JsonRpcError {

    private final int code;
    private final String message;
    private final JSONObject data;

    public JsonRpcError(final int code, final String message, final JSONObject data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public int code() {
        return code;
    }

    public String message() {
        return message;
    }

    public JSONObject data() {
        return data;
    }

    public static JsonRpcError fromJson(final JSONObject object) {
        final int code = object.optInt("code", 0);
        final String message = object.optString("message", null);
        final JSONObject data = object.optJSONObject("data");
        return new JsonRpcError(code, message, data);
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.put("code", code);
        object.put("message", message == null ? "" : message);
        if (data != null) {
            object.put("data", data);
        }
        return object;
    }

    @Override
    public String toString() {
        return "JsonRpcError[code=" + code + ", message=" + message + "]";
    }
}
