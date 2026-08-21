package org.codexide;

import java.text.SimpleDateFormat;
import java.util.Date;

import org.codexide.codex.model.CodexThread;

/**
 * Display helpers shared by the conversation lists (standalone window and
 * Eclipse view): human-readable thread labels, timestamps, sort keys.
 */
public final class ConversationLabels {

    private ConversationLabels() {
    }

    /** Best available label: name, else preview, else id : single line, truncated. */
    public static String threadLabel(final CodexThread thread) {
        String label = thread.name();
        if (label == null || label.isEmpty()) {
            label = thread.preview();
        }
        if (label == null || label.isEmpty()) {
            label = thread.id();
        }
        if (label == null) {
            return "(untitled)";
        }
        label = label.replace('\n', ' ').replace('\r', ' ').trim();
        if (label.length() > 120) {
            label = label.substring(0, 117) + "…";
        }
        return label;
    }

    /** Timestamps arrive either in seconds or milliseconds since the epoch. */
    public static String formatEpoch(final Long value) {
        if (value == null) {
            return "";
        }
        long millis = value.longValue();
        if (millis < 100_000_000_000L) {
            millis *= 1000L;
        }
        return new SimpleDateFormat("dd/MM/yyyy HH:mm").format(new Date(millis));
    }

    /** Most recent activity first when sorting descending on this key. */
    public static long sortKey(final CodexThread thread) {
        if (thread.updatedAt() != null) {
            return thread.updatedAt().longValue();
        }
        if (thread.createdAt() != null) {
            return thread.createdAt().longValue();
        }
        return Long.MIN_VALUE;
    }
}
