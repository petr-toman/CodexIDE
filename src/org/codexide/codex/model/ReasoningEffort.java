package org.codexide.codex.model;

/**
 * Reasoning effort level for a model.
 */
public enum ReasoningEffort {

    MINIMAL("minimal"),
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high"),
    XHIGH("xhigh");

    private final String wire;

    ReasoningEffort(final String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static ReasoningEffort fromWire(final String value) {
        if (value == null) {
            return null;
        }
        final ReasoningEffort[] all = values();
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
