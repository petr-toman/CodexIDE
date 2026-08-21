package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/** Final result emitted for a spawned process. */
public final class ProcessExitResult {
    private final String processHandle;
    private final int exitCode;
    private final String stdout;
    private final boolean stdoutCapReached;
    private final String stderr;
    private final boolean stderrCapReached;
    private final JSONObject raw;

    private ProcessExitResult(final JSONObject object) {
        this.processHandle = JsonSupport.optStringOrNull(object, "processHandle");
        this.exitCode = object.optInt("exitCode", 0);
        this.stdout = JsonSupport.optStringOrNull(object, "stdout");
        this.stdoutCapReached = object.optBoolean("stdoutCapReached", false);
        this.stderr = JsonSupport.optStringOrNull(object, "stderr");
        this.stderrCapReached = object.optBoolean("stderrCapReached", false);
        this.raw = object;
    }

    public static ProcessExitResult fromJson(final JSONObject object) {
        return object == null ? null : new ProcessExitResult(object);
    }

    public String processHandle() { return processHandle; }
    public int exitCode() { return exitCode; }
    public String stdout() { return stdout; }
    public boolean stdoutCapReached() { return stdoutCapReached; }
    public String stderr() { return stderr; }
    public boolean stderrCapReached() { return stderrCapReached; }
    public JSONObject raw() { return raw; }
}
