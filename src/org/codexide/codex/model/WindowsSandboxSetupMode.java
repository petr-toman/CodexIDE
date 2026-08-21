package org.codexide.codex.model;

/** Mode used to install or update the Windows sandbox helpers. */
public enum WindowsSandboxSetupMode {
    ELEVATED, UNELEVATED, UNKNOWN;

    public static WindowsSandboxSetupMode fromWire(final String value) {
        if ("elevated".equals(value)) { return ELEVATED; }
        if ("unelevated".equals(value)) { return UNELEVATED; }
        return UNKNOWN;
    }
}
