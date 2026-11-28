package org.codexide;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Structural markdown blocks; unfinished fences remain code while an answer is streaming. */
final class MessageBlocks {
    enum Kind { TEXT, CODE, TABLE }
    record Block(Kind kind, String text, String language, List<List<String>> rows, List<Integer> alignments) { }
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private MessageBlocks() { }

    static List<Block> parse(final String markdown) {
        final String[] lines = (markdown == null ? "" : markdown).replace("\r\n", "\n").split("\n", -1);
        final List<Block> blocks = new ArrayList<>();
        final StringBuilder prose = new StringBuilder();
        for (int i = 0; i < lines.length;) {
            final Matcher fence = FENCE.matcher(lines[i]);
            if (fence.matches()) {
                flush(prose, blocks);
                final String marker = fence.group(1), info = fence.group(2).trim();
                final String language = info.isEmpty() ? "Code" : info.split("\\s+", 2)[0];
                final StringBuilder code = new StringBuilder();
                i++;
                while (i < lines.length && !closes(lines[i], marker)) {
                    code.append(lines[i]);
                    if (i < lines.length - 1) { code.append('\n'); }
                    i++;
                }
                blocks.add(new Block(Kind.CODE, code.toString(), language, List.of(), List.of()));
                if (i < lines.length) { i++; }
            } else if (i + 1 < lines.length && tableHeader(lines[i], lines[i + 1])) {
                flush(prose, blocks);
                final List<List<String>> rows = new ArrayList<>();
                rows.add(cells(lines[i]));
                final List<Integer> alignments = cells(lines[i+1]).stream().map(cell ->
                        cell.endsWith(":") ? (cell.startsWith(":") ? 0 : 1) : -1).toList();
                final StringBuilder raw = new StringBuilder(lines[i]).append('\n').append(lines[i+1]);
                i += 2;
                while (i < lines.length && lines[i].contains("|") && !lines[i].isBlank() && !FENCE.matcher(lines[i]).matches()) {
                    final List<String> row = cells(lines[i]);
                    // A nonmatching row ends the table; preserve its contents as prose.
                    if (row.size() != rows.get(0).size()) { break; }
                    rows.add(row); raw.append('\n').append(lines[i]); i++;
                }
                blocks.add(new Block(Kind.TABLE, raw.toString(), "", List.copyOf(rows), alignments));
            } else {
                if (prose.length() > 0) { prose.append('\n'); }
                prose.append(lines[i++]);
            }
        }
        flush(prose, blocks);
        return blocks;
    }

    private static boolean closes(final String line, final String marker) {
        final Matcher fence = FENCE.matcher(line);
        return fence.matches() && fence.group(1).charAt(0) == marker.charAt(0)
                && fence.group(1).length() >= marker.length() && fence.group(2).isBlank();
    }

    private static void flush(final StringBuilder prose, final List<Block> blocks) {
        final String text = prose.toString().strip();
        if (!text.isEmpty()) { blocks.add(new Block(Kind.TEXT, text, "", List.of(), List.of())); }
        prose.setLength(0);
    }

    private static boolean tableHeader(final String header, final String separator) {
        if (!header.contains("|")) { return false; }
        final List<String> headings = cells(header), separators = cells(separator);
        return headings.size() >= 2 && headings.size() == separators.size()
                && separators.stream().allMatch(cell -> cell.matches(":?-{3,}:?"));
    }

    /** Ignore escaped pipes and pipes inside matching inline-code delimiters. */
    static List<String> cells(final String line) {
        final List<String> cells = new ArrayList<>();
        final String trimmed = line.trim();
        final StringBuilder cell = new StringBuilder();
        int codeTicks = 0;
        for (int i = 0; i < trimmed.length();) {
            final char c = trimmed.charAt(i);
            if (c == '\\' && i + 1 < trimmed.length() && trimmed.charAt(i+1) == '|') {
                cell.append('|'); i += 2;
            } else if (c == '`') {
                int end = i + 1; while (end < trimmed.length() && trimmed.charAt(end) == '`') { end++; }
                final int count = end - i;
                if (codeTicks == 0) { codeTicks = count; } else if (codeTicks == count) { codeTicks = 0; }
                cell.append(trimmed, i, end); i = end;
            } else if (c == '|' && codeTicks == 0) {
                if (i != 0) { cells.add(cell.toString().trim()); }
                cell.setLength(0); i++;
            } else { cell.append(c); i++; }
        }
        if (!trimmed.endsWith("|") || cell.length() > 0) { cells.add(cell.toString().trim()); }
        return List.copyOf(cells);
    }
}
