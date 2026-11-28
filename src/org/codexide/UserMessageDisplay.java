package org.codexide;

/** Presentation-only separation of the generated Eclipse metadata suffix. Raw messages stay intact. */
record UserMessageDisplay(String body, String context) {
    static UserMessageDisplay split(final String raw) {
        final String normalized = raw.replace("\r\n", "\n");
        final String marker = "\n\nIDE context (Eclipse):\n";
        final int at = normalized.lastIndexOf(marker);
        if (at < 0) { return new UserMessageDisplay(raw, null); }
        final String body = normalized.substring(0, at);
        // An example inside an unfinished fenced code block is ordinary message content.
        char fence = 0;
        int fenceLength = 0;
        for (final String line : body.split("\n", -1)) {
            final String trimmed = line.stripLeading();
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                final char type = trimmed.charAt(0);
                int length = 0; while (length < trimmed.length() && trimmed.charAt(length) == type) { length++; }
                if (fence == 0) { fence = type; fenceLength = length; }
                else if (fence == type && length >= fenceLength && trimmed.substring(length).isBlank()) { fence = 0; }
            }
        }
        if (fence != 0) { return new UserMessageDisplay(raw, null); }
        final String context = normalized.substring(at + 2);
        boolean editor = false;
        for (final String line : context.substring("IDE context (Eclipse):\n".length()).split("\n")) {
            if (line.isBlank() || line.startsWith("    ")) { continue; }
            if (line.startsWith("- Active file: ") || line.startsWith("- Active editor: ")) { editor = true; continue; }
            if (line.startsWith("- Workspace: ") || line.startsWith("- Project: ")
                    || line.startsWith("- Cursor: ") || line.startsWith("- Selection: ")
                    || line.equals("- Open editors:")) { continue; }
            return new UserMessageDisplay(raw, null);
        }
        return editor ? new UserMessageDisplay(body, context) : new UserMessageDisplay(raw, null);
    }
}
