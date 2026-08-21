package org.codexide.codex.model;

/**
 * Approval policy applied to a thread or turn. The wire value is the kebab-case
 * {@code AskForApproval} string sent in JSON-RPC params (see the App Server
 * protocol schema). The v2 protocol accepts {@code untrusted}, {@code on-request},
 * {@code never}, and the {@code granular} object variant; the older
 * {@code on-failure} value was removed.
 */
public enum ApprovalPolicy {

    UNLESS_TRUSTED("untrusted"),
    ON_REQUEST("on-request"),
    NEVER("never");

    private final String wire;

    ApprovalPolicy(final String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static ApprovalPolicy fromWire(final String value) {
        if (value == null) {
            return null;
        }
        final ApprovalPolicy[] all = values();
        final int count = all.length;
        int i = 0;
        for (i = 0; i < count; i++) {
            if (all[i].wire.equals(value)) {
                return all[i];
            }
        }
        return null;
    }
}
