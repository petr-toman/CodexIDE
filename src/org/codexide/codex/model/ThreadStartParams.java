package org.codexide.codex.model;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Parameters for {@code thread/start} and {@code thread/resume}. All fields are
 * optional; unset fields are omitted from the request.
 */
public final class ThreadStartParams {

    /** Wire values of the {@code sandbox} preset (kebab-case, per the App Server protocol). */
    public static final String SANDBOX_READ_ONLY = "read-only";
    public static final String SANDBOX_WORKSPACE_WRITE = "workspace-write";
    public static final String SANDBOX_DANGER_FULL_ACCESS = "danger-full-access";

    private String model;
    /**
     * Client-side only, never sent on the wire ({@code thread/start} has no effort field): seeds
     * the conversation surface's model/effort selector, which applies it on every turn.
     */
    private ReasoningEffort reasoningEffort;
    private String cwd;
    private ApprovalPolicy approvalPolicy;
    private String sandbox;
    private SandboxPolicy sandboxPolicy;
    private String personality;
    private String serviceName;
    private JSONArray dynamicTools;

    public ThreadStartParams model(final String value) {
        this.model = value;
        return this;
    }

    /** See {@link #reasoningEffort()}. */
    public ThreadStartParams reasoningEffort(final ReasoningEffort value) {
        this.reasoningEffort = value;
        return this;
    }

    public ThreadStartParams cwd(final String value) {
        this.cwd = value;
        return this;
    }

    public ThreadStartParams approvalPolicy(final ApprovalPolicy value) {
        this.approvalPolicy = value;
        return this;
    }

    /**
     * Preset sandbox name; the server only accepts the kebab-case wire values
     * ({@link #SANDBOX_READ_ONLY}, {@link #SANDBOX_WORKSPACE_WRITE},
     * {@link #SANDBOX_DANGER_FULL_ACCESS}). Legacy camelCase spellings are
     * normalized for safety.
     */
    public ThreadStartParams sandbox(final String value) {
        this.sandbox = normalizeSandbox(value);
        return this;
    }

    private static String normalizeSandbox(final String value) {
        if ("readOnly".equals(value)) {
            return SANDBOX_READ_ONLY;
        }
        if ("workspaceWrite".equals(value)) {
            return SANDBOX_WORKSPACE_WRITE;
        }
        if ("dangerFullAccess".equals(value)) {
            return SANDBOX_DANGER_FULL_ACCESS;
        }
        return value;
    }

    /** Full sandbox policy object (overrides the preset name when set). */
    public ThreadStartParams sandboxPolicy(final SandboxPolicy value) {
        this.sandboxPolicy = value;
        return this;
    }

    public ThreadStartParams personality(final String value) {
        this.personality = value;
        return this;
    }

    public ThreadStartParams serviceName(final String value) {
        this.serviceName = value;
        return this;
    }

    /** Experimental: requires capabilities.experimentalApi. */
    public ThreadStartParams dynamicTools(final JSONArray value) {
        this.dynamicTools = value;
        return this;
    }

    public ApprovalPolicy approvalPolicy() {
        return approvalPolicy;
    }

    public String model() {
        return model;
    }

    /** Reasoning-effort seed for the conversation surface; not part of the wire request. */
    public ReasoningEffort reasoningEffort() {
        return reasoningEffort;
    }

    public String cwd() {
        return cwd;
    }

    /** Normalized preset sandbox name, or null when unset. */
    public String sandbox() {
        return sandbox;
    }

    public SandboxPolicy sandboxPolicy() {
        return sandboxPolicy;
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.putOpt("model", model);
        object.putOpt("cwd", cwd);
        if (approvalPolicy != null) {
            object.put("approvalPolicy", approvalPolicy.wire());
        }
        if (sandboxPolicy != null) {
            object.put("sandboxPolicy", sandboxPolicy.toJson());
        } else if (sandbox != null) {
            object.put("sandbox", sandbox);
        }
        object.putOpt("personality", personality);
        object.putOpt("serviceName", serviceName);
        if (dynamicTools != null) {
            object.put("dynamicTools", dynamicTools);
        }
        return object;
    }
}
