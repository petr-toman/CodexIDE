package org.codexide.codex.model;

/** Verification attached to a model turn. */
public enum ModelVerification {
    TRUSTED_ACCESS_FOR_CYBER, UNKNOWN;

    public static ModelVerification fromWire(final String value) {
        if ("trustedAccessForCyber".equals(value)) { return TRUSTED_ACCESS_FOR_CYBER; }
        return UNKNOWN;
    }
}
