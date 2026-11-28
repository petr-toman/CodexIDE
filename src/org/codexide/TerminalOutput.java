package org.codexide;

/** Bounded, incremental terminal-text decoder. Escape sequences may span multiple RPC deltas. */
final class TerminalOutput {
    static final int LIMIT = 32 * 1024;
    private enum State { TEXT, ESCAPE, CSI, OSC, OSC_ESCAPE }
    private State state = State.TEXT;
    private final StringBuilder text = new StringBuilder();
    private boolean truncated;

    boolean append(final String chunk) {
        if (chunk == null) { return false; }
        boolean changed = false;
        for (int i = 0; i < chunk.length(); i++) {
            final char ch = chunk.charAt(i);
            switch (state) {
            case ESCAPE:
                state = ch == '[' ? State.CSI : ch == ']' ? State.OSC : State.TEXT;
                break;
            case CSI:
                if (ch >= '@' && ch <= '~') { state = State.TEXT; }
                break;
            case OSC:
                if (ch == 7) { state = State.TEXT; }
                else if (ch == 27) { state = State.OSC_ESCAPE; }
                break;
            case OSC_ESCAPE:
                state = ch == '\\' ? State.TEXT : ch == 27 ? State.OSC_ESCAPE : State.OSC;
                break;
            default:
                if (ch == 27) { state = State.ESCAPE; }
                else if (ch == '\b') {
                    if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') {
                        text.setLength(text.length() - 1); changed = true;
                    }
                } else if (ch == '\n' || ch == '\t' || ch >= ' ' && ch != 127) {
                    if (text.length() < LIMIT) { text.append(ch); changed = true; }
                    else if (!truncated) { truncated = true; changed = true; }
                }
                // Ignore carriage returns and other terminal controls in the plain-text view.
            }
        }
        return changed;
    }

    String text() { return text.toString() + (truncated ? "\n[Output preview truncated at 32 KiB]" : ""); }
    void clear() { text.setLength(0); state = State.TEXT; truncated = false; }
}
