package org.codexide.codex.model;

/**
 * Lifecycle status of a turn.
 */
public enum TurnStatus {

    IN_PROGRESS("inProgress"),
    COMPLETED("completed"),
    INTERRUPTED("interrupted"),
    FAILED("failed"),
    UNKNOWN("unknown");

    private final String wire;

    TurnStatus(final String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static TurnStatus fromWire(final String value) {
        if (value == null) {
            return UNKNOWN;
        }
        final TurnStatus[] all = values();
        final int count = all.length;
        int i = 0;
        for (i = 0; i < count; i++) {
            if (all[i].wire.equals(value)) {
                return all[i];
            }
        }
        return UNKNOWN;
    }
}
