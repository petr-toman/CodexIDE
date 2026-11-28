package org.codexide.codex.event;

import org.codexide.json.JSONObject;

/**
 * A server-initiated {@code mcpServer/elicitation/request}: an MCP server asks
 * the user for input. Three modes exist: {@code form} (typed schema),
 * {@code openai/form} (free-form schema) and {@code url} (the user completes
 * the elicitation in a browser). The client answers with an
 * {@link ElicitationOutcome}.
 */
public final class ElicitationRequest {

    public static final String MODE_FORM = "form";
    public static final String MODE_OPENAI_FORM = "openai/form";
    public static final String MODE_URL = "url";

    private final JSONObject params;
    private final Object requestId;

    public ElicitationRequest(final JSONObject params) {
        this(null, params);
    }

    ElicitationRequest(final Object requestId, final JSONObject params) {
        this.requestId = requestId;
        this.params = params == null ? new JSONObject() : params;
    }

    public Object requestId() { return requestId; }

    public boolean isFormMode() {
        return MODE_FORM.equals(mode()) || MODE_OPENAI_FORM.equals(mode()) || "openaiForm".equals(mode());
    }

    /** Name of the MCP server requesting input. */
    public String serverName() {
        return params.optString("serverName", null);
    }

    public String threadId() {
        return params.optString("threadId", null);
    }

    /** Active turn when the elicitation was observed (may be null). */
    public String turnId() {
        return params.optString("turnId", null);
    }

    /** Human-readable prompt to present to the user. */
    public String message() {
        return params.optString("message", null);
    }

    /** One of {@link #MODE_FORM}, {@link #MODE_OPENAI_FORM} or {@link #MODE_URL}. */
    public String mode() {
        return params.optString("mode", null);
    }

    public boolean isUrlMode() {
        return MODE_URL.equals(mode());
    }

    /** URL to open for {@code url}-mode elicitations (null otherwise). */
    public String url() {
        return params.optString("url", null);
    }

    /** Identifier of a {@code url}-mode elicitation (null otherwise). */
    public String elicitationId() {
        return params.optString("elicitationId", null);
    }

    /** Requested input schema for form modes (any JSON value, may be null). */
    public Object requestedSchema() {
        return params.opt("requestedSchema");
    }

    public JSONObject params() {
        return params;
    }
}
