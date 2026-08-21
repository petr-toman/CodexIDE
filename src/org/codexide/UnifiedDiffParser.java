package org.codexide;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits a unified diff into one before/after text pair per file, for
 * {@link TurnDiffCompareInput}. Handles both regular git diffs ({@code diff --git} separators) and
 * the fallback aggregate rebuilt from {@code fileChange} items, whose files are only delimited by
 * {@code ---}/{@code +++} header pairs; a file appearing several times in the diff (edited by
 * several items over the turn) is folded into a single entry. Pure string logic, no Eclipse
 * dependency, so it stays testable outside the workbench.
 */
final class UnifiedDiffParser {

    /** One file of the diff: its path and the reconstructed before/after contents. */
    static final class FileDiff {
        String path = "changes";
        /** Whether a {@code ---}/{@code +++} header pair already claimed this entry. */
        boolean headerSeen;
        final StringBuilder before = new StringBuilder();
        final StringBuilder after = new StringBuilder();

        boolean hasContent() {
            return before.length() > 0 || after.length() > 0;
        }
    }

    private UnifiedDiffParser() {
    }

    static List<FileDiff> parse(final String diff) {
        final List<FileDiff> files = new ArrayList<FileDiff>();
        FileDiff current = null;
        final String[] lines = diff.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            final String line = lines[i];
            if (line.startsWith("diff --git")) {
                current = new FileDiff();
                files.add(current);
                continue;
            }
            // A "--- " immediately followed by "+++ " is a file header pair. Diffs rebuilt from
            // fileChange items carry no "diff --git" separators, so this pair is the only file
            // boundary: start a new entry unless "diff --git" just opened a fresh one.
            if (line.startsWith("--- ") && i + 1 < lines.length && lines[i + 1].startsWith("+++ ")) {
                if (current == null || current.headerSeen || current.hasContent()) {
                    current = new FileDiff();
                    files.add(current);
                }
                current.headerSeen = true;
                setPathIfReal(current, line.substring(4));
                continue;
            }
            if (line.startsWith("+++ ")) {
                if (current == null) {
                    current = new FileDiff();
                    files.add(current);
                }
                current.headerSeen = true;
                // For deletions ("+++ /dev/null") this keeps the path captured from "--- a/...".
                setPathIfReal(current, line.substring(4));
                continue;
            }
            if (line.startsWith("@@") || line.startsWith("index ") || line.startsWith("new file")
                    || line.startsWith("deleted file") || line.startsWith("similarity ")
                    || line.startsWith("rename ") || line.startsWith("old mode") || line.startsWith("new mode")) {
                continue;
            }
            if (line.startsWith("\\")) {
                // "\ No newline at end of file"
                continue;
            }
            if (current == null) {
                current = new FileDiff();
                files.add(current);
            }
            if (line.isEmpty()) {
                current.before.append('\n');
                current.after.append('\n');
                continue;
            }
            final char kind = line.charAt(0);
            final String content = line.substring(1);
            if (kind == '+') {
                current.after.append(content).append('\n');
            } else if (kind == '-') {
                current.before.append(content).append('\n');
            } else {
                final String context = kind == ' ' ? content : line;
                current.before.append(context).append('\n');
                current.after.append(context).append('\n');
            }
        }
        if (files.isEmpty()) {
            final FileDiff single = new FileDiff();
            single.after.append(diff);
            files.add(single);
        }
        return mergeByPath(files);
    }

    /**
     * Folds entries sharing a path into one, in first-appearance order. A turn that edits the same
     * file through several {@code fileChange} items yields one header pair per item for that file;
     * their fragments are appended to a single entry, exactly like the hunks of a single diff.
     */
    private static List<FileDiff> mergeByPath(final List<FileDiff> files) {
        final Map<String, FileDiff> byPath = new LinkedHashMap<String, FileDiff>();
        for (final FileDiff file : files) {
            final FileDiff merged = byPath.get(file.path);
            if (merged == null) {
                byPath.put(file.path, file);
            } else {
                merged.before.append(file.before);
                merged.after.append(file.after);
            }
        }
        return new ArrayList<FileDiff>(byPath.values());
    }

    /** Assigns the header path to {@code file}, ignoring {@code /dev/null} and empty paths. */
    private static void setPathIfReal(final FileDiff file, final String rawPath) {
        final String path = stripPathPrefix(rawPath);
        if (!"/dev/null".equals(path) && !"changes".equals(path)) {
            file.path = path;
        }
    }

    /** Removes a leading {@code a/} or {@code b/} and any trailing tab metadata. */
    private static String stripPathPrefix(final String raw) {
        String path = raw.trim();
        final int tab = path.indexOf('\t');
        if (tab >= 0) {
            path = path.substring(0, tab);
        }
        if (path.startsWith("a/") || path.startsWith("b/")) {
            path = path.substring(2);
        }
        return path.isEmpty() ? "changes" : path;
    }
}
