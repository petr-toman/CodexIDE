package org.codexide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight markdown renderer for chat messages. {@link #parse} strips the
 * markdown syntax from the raw text and returns the resulting display text
 * together with non-overlapping styled {@link Run}s (offset, length, style
 * mask, header level, link URL) ready to be mapped to widget style ranges.
 *
 * <p>Supported: headers ({@code #}..{@code ######}, rendered as 3 levels),
 * bold/italic ({@code **}, {@code *}, {@code __}, {@code _}, {@code ***}),
 * strikethrough ({@code ~~}), inline code, fenced code blocks, bullet lists,
 * blockquotes, horizontal rules, markdown links and bare URLs. Inline styles
 * nest (e.g. a link inside bold text carries both styles).
 */
final class MarkdownText {

    static final int BOLD = 1;
    static final int ITALIC = 2;
    static final int CODE = 4;
    static final int CODE_BLOCK = 8;
    static final int LINK = 16;
    static final int STRIKE = 32;

    /** A styled, non-overlapping range of the display text. */
    static final class Run {

        private final int start;
        private final int length;
        private final int style;
        private final int headerLevel;
        private final String url;

        Run(final int start, final int length, final int style,
            final int headerLevel, final String url) {
            this.start = start;
            this.length = length;
            this.style = style;
            this.headerLevel = headerLevel;
            this.url = url;
        }

        int start() {
            return start;
        }

        int length() {
            return length;
        }

        /** Bitmask of {@link #BOLD}, {@link #ITALIC}, {@link #CODE}, ... */
        int style() {
            return style;
        }

        /** 1..3 for header text, 0 otherwise. */
        int headerLevel() {
            return headerLevel;
        }

        /** Link target when {@link #LINK} is set, null otherwise. */
        String url() {
            return url;
        }
    }

    /** Parser-internal range; may overlap other spans (flattened later). */
    private static final class Span {

        private final int start;
        private final int length;
        private final int style;
        private final int headerLevel;
        private final String url;

        Span(final int start, final int length, final int style,
             final int headerLevel, final String url) {
            this.start = start;
            this.length = length;
            this.style = style;
            this.headerLevel = headerLevel;
            this.url = url;
        }
    }

    private static final Pattern HEADER = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern QUOTE = Pattern.compile("^\\s*>\\s?(.*)$");
    private static final Pattern RULE = Pattern.compile("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$");
    private static final Pattern INLINE = Pattern.compile(
            "`(?<code>[^`]+)`"
            + "|\\[(?<label>[^\\]]+)\\]\\((?<href>[^)\\s]+)\\)"
            + "|(?<url>https?://[^\\s<>\"')\\]]+)"
            + "|\\*\\*\\*(?<bi>\\S(?:.*?\\S)?)\\*\\*\\*"
            + "|\\*\\*(?<b>\\S(?:.*?\\S)?)\\*\\*"
            + "|\\*(?<i>[^*\\s](?:[^*]*[^*\\s])?)\\*"
            + "|(?<![\\w])___(?<biu>\\S(?:.*?\\S)?)___(?![\\w])"
            + "|(?<![\\w])__(?<bu>\\S(?:.*?\\S)?)__(?![\\w])"
            + "|(?<![\\w])_(?<iu>[^_\\s](?:[^_]*[^_\\s])?)_(?![\\w])"
            + "|~~(?<strike>\\S(?:.*?\\S)?)~~");

    private final String displayText;
    private final List<Run> runs;

    private MarkdownText(final String displayText, final List<Run> runs) {
        this.displayText = displayText;
        this.runs = Collections.unmodifiableList(runs);
    }

    static MarkdownText parse(final String raw) {
        final String source = raw == null ? "" : raw;
        final StringBuilder out = new StringBuilder(source.length());
        final List<Span> spans = new ArrayList<Span>();
        final String[] lines = source.split("\n", -1);
        boolean inCodeBlock = false;
        int codeBlockStart = -1;
        boolean firstEmittedLine = true;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            if (line.trim().startsWith("```")) {
                // Fence lines are dropped from the display text.
                if (inCodeBlock) {
                    inCodeBlock = false;
                    if (codeBlockStart >= 0 && out.length() > codeBlockStart) {
                        spans.add(new Span(codeBlockStart, out.length() - codeBlockStart,
                                CODE_BLOCK, 0, null));
                    }
                } else {
                    inCodeBlock = true;
                    codeBlockStart = -1;
                }
                continue;
            }
            if (!firstEmittedLine) {
                out.append('\n');
            }
            firstEmittedLine = false;
            if (inCodeBlock) {
                if (codeBlockStart < 0) {
                    codeBlockStart = out.length();
                }
                out.append(line);
                continue;
            }
            parseLine(line, out, spans);
        }
        if (inCodeBlock && codeBlockStart >= 0 && out.length() > codeBlockStart) {
            // Unclosed fence: happens routinely while a block is streaming.
            spans.add(new Span(codeBlockStart, out.length() - codeBlockStart,
                    CODE_BLOCK, 0, null));
        }
        return new MarkdownText(out.toString(), flatten(out.length(), spans));
    }

    static MarkdownText parseTableCell(final String text, final boolean header) {
        final StringBuilder out = new StringBuilder(text.length());
        final List<Span> spans = new ArrayList<>();
        parseInline(text, out, spans);
        if (header && !out.isEmpty()) { spans.add(new Span(0, out.length(), BOLD, 0, null)); }
        return new MarkdownText(out.toString(), flatten(out.length(), spans));
    }

    private static void parseLine(final String line, final StringBuilder out,
                                  final List<Span> spans) {
        Matcher matcher = HEADER.matcher(line);
        if (matcher.matches()) {
            final int level = Math.min(matcher.group(1).length(), 3);
            final int start = out.length();
            parseInline(matcher.group(2), out, spans);
            spans.add(new Span(start, out.length() - start, 0, level, null));
            return;
        }
        if (RULE.matcher(line).matches()) {
            out.append("──────────────────────");
            return;
        }
        matcher = BULLET.matcher(line);
        if (matcher.matches()) {
            out.append(matcher.group(1)).append("• ");
            parseInline(matcher.group(2), out, spans);
            return;
        }
        matcher = QUOTE.matcher(line);
        if (matcher.matches()) {
            out.append("│ ");
            parseInline(matcher.group(1), out, spans);
            return;
        }
        parseInline(line, out, spans);
    }

    private static void parseInline(final String text, final StringBuilder out,
                                    final List<Span> spans) {
        final Matcher matcher = INLINE.matcher(text);
        int pos = 0;
        while (pos < text.length() && matcher.find(pos)) {
            out.append(text, pos, matcher.start());
            pos = matcher.end();
            if (matcher.group("code") != null) {
                // Code content is emitted verbatim, never parsed further.
                spans.add(new Span(out.length(), matcher.group("code").length(), CODE, 0, null));
                out.append(matcher.group("code"));
            } else if (matcher.group("label") != null) {
                final int start = out.length();
                parseInline(matcher.group("label"), out, spans);
                spans.add(new Span(start, out.length() - start, LINK, 0, matcher.group("href")));
            } else if (matcher.group("url") != null) {
                final String url = trimTrailingPunctuation(matcher.group("url"));
                spans.add(new Span(out.length(), url.length(), LINK, 0, url));
                out.append(url);
                pos = matcher.start() + url.length();
            } else if (matcher.group("bi") != null) {
                emitNested(matcher.group("bi"), BOLD | ITALIC, out, spans);
            } else if (matcher.group("b") != null) {
                emitNested(matcher.group("b"), BOLD, out, spans);
            } else if (matcher.group("i") != null) {
                emitNested(matcher.group("i"), ITALIC, out, spans);
            } else if (matcher.group("biu") != null) {
                emitNested(matcher.group("biu"), BOLD | ITALIC, out, spans);
            } else if (matcher.group("bu") != null) {
                emitNested(matcher.group("bu"), BOLD, out, spans);
            } else if (matcher.group("iu") != null) {
                emitNested(matcher.group("iu"), ITALIC, out, spans);
            } else if (matcher.group("strike") != null) {
                emitNested(matcher.group("strike"), STRIKE, out, spans);
            }
        }
        out.append(text, pos, text.length());
    }

    /** Emits nested content (so inner styles apply) then spans it as a whole. */
    private static void emitNested(final String content, final int style,
                                   final StringBuilder out, final List<Span> spans) {
        final int start = out.length();
        parseInline(content, out, spans);
        spans.add(new Span(start, out.length() - start, style, 0, null));
    }

    /** A URL at the end of a sentence should not swallow the punctuation. */
    private static String trimTrailingPunctuation(final String url) {
        int end = url.length();
        while (end > 0 && ".,;:!?".indexOf(url.charAt(end - 1)) >= 0) {
            end--;
        }
        return url.substring(0, end);
    }

    /**
     * Converts possibly-overlapping spans (nested styles, headers over inline
     * styles) into ordered, non-overlapping runs by merging per-character
     * attributes and coalescing equal neighbours.
     */
    private static List<Run> flatten(final int length, final List<Span> spans) {
        final List<Run> runs = new ArrayList<Run>();
        if (length == 0 || spans.isEmpty()) {
            return runs;
        }
        final int[] style = new int[length];
        final int[] header = new int[length];
        final String[] url = new String[length];
        for (final Span span : spans) {
            final int end = Math.min(length, span.start + span.length);
            for (int i = Math.max(0, span.start); i < end; i++) {
                style[i] |= span.style;
                if (span.headerLevel > 0) {
                    header[i] = span.headerLevel;
                }
                if (span.url != null) {
                    url[i] = span.url;
                }
            }
        }
        int runStart = 0;
        for (int i = 1; i <= length; i++) {
            final boolean boundary = i == length
                    || style[i] != style[i - 1]
                    || header[i] != header[i - 1]
                    || !sameUrl(url[i], url[i - 1]);
            if (boundary) {
                if (style[runStart] != 0 || header[runStart] != 0) {
                    runs.add(new Run(runStart, i - runStart, style[runStart],
                            header[runStart], url[runStart]));
                }
                runStart = i;
            }
        }
        return runs;
    }

    private static boolean sameUrl(final String a, final String b) {
        return a == null ? b == null : a.equals(b);
    }

    String displayText() {
        return displayText;
    }

    List<Run> runs() {
        return runs;
    }
}
