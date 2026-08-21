package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONObject;

/**
 * Sandbox policy for a thread, turn, or command execution. Modeled as a tagged
 * union with a {@code type} discriminator: {@code readOnly},
 * {@code workspaceWrite}, {@code dangerFullAccess}, or {@code externalSandbox}.
 */
public final class SandboxPolicy {

    public static final String READ_ONLY = "readOnly";
    public static final String WORKSPACE_WRITE = "workspaceWrite";
    public static final String DANGER_FULL_ACCESS = "dangerFullAccess";
    public static final String EXTERNAL_SANDBOX = "externalSandbox";

    private final String type;
    private final List<String> writableRoots;
    private ReadAccess access;
    private ReadAccess readOnlyAccess;
    private Boolean networkAccess;
    private String externalNetworkAccess;

    private SandboxPolicy(final String type) {
        this.type = type;
        this.writableRoots = new ArrayList<String>();
    }

    public static SandboxPolicy readOnly() {
        return new SandboxPolicy(READ_ONLY);
    }

    public static SandboxPolicy workspaceWrite() {
        return new SandboxPolicy(WORKSPACE_WRITE);
    }

    public static SandboxPolicy dangerFullAccess() {
        return new SandboxPolicy(DANGER_FULL_ACCESS);
    }

    public static SandboxPolicy externalSandbox() {
        return new SandboxPolicy(EXTERNAL_SANDBOX);
    }

    public String type() {
        return type;
    }

    /** readOnly: optional read access. */
    public SandboxPolicy access(final ReadAccess value) {
        this.access = value;
        return this;
    }

    /** workspaceWrite: add a writable root. */
    public SandboxPolicy addWritableRoot(final String root) {
        this.writableRoots.add(root);
        return this;
    }

    /** workspaceWrite: optional restricted read access. */
    public SandboxPolicy readOnlyAccess(final ReadAccess value) {
        this.readOnlyAccess = value;
        return this;
    }

    /** workspaceWrite: enable or disable network access. */
    public SandboxPolicy networkAccess(final boolean value) {
        this.networkAccess = Boolean.valueOf(value);
        return this;
    }

    /** externalSandbox: "restricted" (default) or "enabled". */
    public SandboxPolicy externalNetworkAccess(final String value) {
        this.externalNetworkAccess = value;
        return this;
    }

    public List<String> writableRoots() {
        return writableRoots;
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.put("type", type);
        if (WORKSPACE_WRITE.equals(type)) {
            if (!writableRoots.isEmpty()) {
                object.put("writableRoots", JsonSupport.stringArray(writableRoots));
            }
            if (readOnlyAccess != null) {
                object.put("readOnlyAccess", readOnlyAccess.toJson());
            }
            if (networkAccess != null) {
                object.put("networkAccess", networkAccess.booleanValue());
            }
        } else if (READ_ONLY.equals(type)) {
            if (access != null) {
                object.put("access", access.toJson());
            }
        } else if (EXTERNAL_SANDBOX.equals(type)) {
            if (externalNetworkAccess != null) {
                object.put("networkAccess", externalNetworkAccess);
            }
        }
        return object;
    }

    public static SandboxPolicy fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        final String type = object.optString("type", READ_ONLY);
        final SandboxPolicy policy = new SandboxPolicy(type);
        if (WORKSPACE_WRITE.equals(type)) {
            policy.writableRoots.addAll(JsonSupport.toStringList(object.optJSONArray("writableRoots")));
            policy.readOnlyAccess = ReadAccess.fromJson(object.optJSONObject("readOnlyAccess"));
            policy.networkAccess = JsonSupport.optBoolOrNull(object, "networkAccess");
        } else if (READ_ONLY.equals(type)) {
            policy.access = ReadAccess.fromJson(object.optJSONObject("access"));
        } else if (EXTERNAL_SANDBOX.equals(type)) {
            policy.externalNetworkAccess = JsonSupport.optStringOrNull(object, "networkAccess");
        }
        return policy;
    }
}
