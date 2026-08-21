package org.codexide.codex.api;

import java.util.List;

import org.codexide.codex.model.JsonSupport;
import org.codexide.codex.model.SandboxPolicy;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONObject;

/**
 * Server-side command execution ({@code command/exec*}) and the experimental
 * explicit process control API ({@code process/*}).
 */
public final class ExecApi {

    private final JsonRpcPeer peer;

    public ExecApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    /**
     * Runs a single command under the server sandbox without creating a thread.
     * Returns {@code { exitCode, stdout, stderr }}.
     */
    public JSONObject exec(final List<String> command,
                           final String cwd,
                           final SandboxPolicy sandboxPolicy,
                           final Integer timeoutMs) {
        final JSONObject params = new JSONObject();
        params.put("command", JsonSupport.stringArray(command));
        params.putOpt("cwd", cwd);
        if (sandboxPolicy != null) {
            params.put("sandboxPolicy", sandboxPolicy.toJson());
        }
        params.putOpt("timeoutMs", timeoutMs);
        return peer.call("command/exec", params);
    }

    /**
     * Runs a command with full control of the request (for example {@code tty},
     * {@code processId}, {@code streamStdoutStderr}).
     */
    public JSONObject exec(final JSONObject params) {
        return peer.call("command/exec", params == null ? new JSONObject() : params);
    }

    public JSONObject execWrite(final JSONObject params) {
        return peer.call("command/exec/write", params == null ? new JSONObject() : params);
    }

    public JSONObject execResize(final JSONObject params) {
        return peer.call("command/exec/resize", params == null ? new JSONObject() : params);
    }

    public JSONObject execTerminate(final JSONObject params) {
        return peer.call("command/exec/terminate", params == null ? new JSONObject() : params);
    }

    /** Experimental: requires capabilities.experimentalApi. */
    public JSONObject processSpawn(final List<String> command,
                                   final String processHandle,
                                   final String cwd,
                                   final boolean tty) {
        final JSONObject params = new JSONObject();
        params.put("command", JsonSupport.stringArray(command));
        params.put("processHandle", processHandle);
        params.putOpt("cwd", cwd);
        params.put("tty", tty);
        return peer.call("process/spawn", params);
    }

    public JSONObject processSpawn(final JSONObject params) {
        return peer.call("process/spawn", params == null ? new JSONObject() : params);
    }

    public JSONObject processWriteStdin(final JSONObject params) {
        return peer.call("process/writeStdin", params == null ? new JSONObject() : params);
    }

    public JSONObject processResizePty(final JSONObject params) {
        return peer.call("process/resizePty", params == null ? new JSONObject() : params);
    }

    public JSONObject processKill(final String processHandle) {
        final JSONObject params = new JSONObject();
        params.put("processHandle", processHandle);
        return peer.call("process/kill", params);
    }
}
