package org.codexide.codex.model;

/** Output stream associated with an exec/process delta. */
public enum OutputStreamKind {
    STDOUT, STDERR, UNKNOWN;

    public static OutputStreamKind fromWire(final String value) {
        if ("stdout".equals(value)) { return STDOUT; }
        if ("stderr".equals(value)) { return STDERR; }
        return UNKNOWN;
    }
}
