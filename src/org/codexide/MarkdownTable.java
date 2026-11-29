package org.codexide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** Recognizes pipe tables in completed messages while retaining the original Markdown. */
record MarkdownTable(List<Alignment> alignments, List<List<String>> rows) {
    record Section(String text, MarkdownTable table) { }
    enum Alignment { LEFT, CENTER, RIGHT }

    private static final Pattern DELIMITER = Pattern.compile(":?-+:?");
    private static final Pattern BLOCK = Pattern.compile("^(?: {4}|\t|\\s*(?:[>#]|[-+*]\\s|\\d+[.)]\\s)).*");
    private static final int MAX_COLUMNS = 8;
    private static final int MAX_CELLS_PER_MESSAGE = 180;

    /** Returns no sections when the message can use the ordinary single text widget. */
    static List<Section> split(final String source) {
        if (source.indexOf('|') < 0) { return List.of(); }

        final List<Section> sections = new ArrayList<>();
        final String[] lines = source.split("\\r?\\n", -1);
        int textStart = 0;
        int cellBudget = MAX_CELLS_PER_MESSAGE;
        String fence = null;
        for (int start = 0; start + 1 < lines.length; start++) {
            final String line = lines[start];
            final String trimmed = line.stripLeading();
            if (fence != null) {
                final int length = fenceLength(trimmed);
                if (length >= fence.length() && trimmed.startsWith(fence) && trimmed.substring(length).isBlank()) {
                    fence = null;
                }
                continue;
            }
            final int markerLength = fenceLength(trimmed);
            if (markerLength >= 3) {
                fence = trimmed.substring(0, markerLength);
                continue;
            }
            if (!isRow(line)) { continue; }
            final List<String> header = cells(line);
            final List<String> markers = cells(lines[start + 1]);
            final int columns = header.size();
            if (columns == 0 || columns != markers.size() || columns > MAX_COLUMNS
                    || markers.stream().anyMatch(cell -> !DELIMITER.matcher(cell).matches())) { continue; }

            final List<List<String>> rows = new ArrayList<>();
            rows.add(header);
            int end = start + 2;
            boolean fits = true;
            while (end < lines.length && isRow(lines[end])) {
                if ((rows.size() + 1) * columns > cellBudget) { fits = false; break; }
                final List<String> row = cells(lines[end]);
                if (row.size() > columns) { fits = false; break; } // Display the source instead of dropping cells.
                row.addAll(Collections.nCopies(columns - row.size(), ""));
                rows.add(row);
                end++;
            }
            if (!fits || rows.size() * columns > cellBudget) {
                // Skip the entire candidate so a row inside it cannot be reinterpreted as a new header.
                while (end < lines.length && isRow(lines[end])) { end++; }
                start = end - 1;
                continue;
            }

            appendText(sections, lines, textStart, start);
            final List<Alignment> alignments = markers.stream().map(marker -> {
                if (!marker.endsWith(":")) { return Alignment.LEFT; }
                return marker.startsWith(":") ? Alignment.CENTER : Alignment.RIGHT;
            }).toList();
            sections.add(new Section(null, new MarkdownTable(alignments, rows)));
            cellBudget -= rows.size() * columns;
            textStart = end;
            start = end - 1;
        }
        if (sections.isEmpty()) { return List.of(); }
        appendText(sections, lines, textStart, lines.length);
        return sections;
    }

    private static int fenceLength(final String text) {
        if (text.isEmpty() || text.charAt(0) != '`' && text.charAt(0) != '~') { return 0; }
        final char first = text.charAt(0);
        int end = 1;
        while (end < text.length() && text.charAt(end) == first) { end++; }
        return end;
    }

    private static boolean isRow(final String line) {
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            final char ch = line.charAt(i);
            if (ch == '|' && !escaped) {
                return !BLOCK.matcher(line).matches() && fenceLength(line.stripLeading()) < 3;
            }
            escaped = ch == '\\' && !escaped;
        }
        return false;
    }

    private static void appendText(final List<Section> sections, final String[] lines, final int start, final int end) {
        if (end > start) {
            final String text = String.join("\n", java.util.Arrays.asList(lines).subList(start, end));
            if (!text.isBlank()) { sections.add(new Section(text, null)); }
        }
    }

    private static List<String> cells(final String raw) {
        final String line = raw.strip();
        final List<String> cells = new ArrayList<>();
        final StringBuilder cell = new StringBuilder();
        int index = line.startsWith("|") ? 1 : 0;
        while (index < line.length()) {
            final char ch = line.charAt(index++);
            if (ch == '\\' && index < line.length()) {
                final char next = line.charAt(index);
                if (next == '|' || next == '\\') {
                    cell.append(next);
                    index++;
                } else {
                    cell.append(ch);
                }
            } else if (ch == '|') {
                cells.add(cell.toString().strip());
                cell.setLength(0);
                if (index == line.length()) { return cells; }
            } else {
                cell.append(ch);
            }
        }
        cells.add(cell.toString().strip());
        return cells;
    }
}
