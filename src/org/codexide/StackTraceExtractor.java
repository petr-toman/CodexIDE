package org.codexide;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds Java exception stack traces in console text. Used by
 * {@link AnalyzeExceptionHandler} when the user right-clicks without having
 * selected the trace: the last complete trace of the console is taken.
 */
final class StackTraceExtractor {

    /** "java.lang.NullPointerException: message", "Exception in thread …", "Caused by: …" */
    private static final Pattern HEADER = Pattern.compile(
            "^\\s*(Exception in thread .+"
                    + "|Caused by:\\s*\\S.*"
                    + "|(?:[\\w$]+\\.)+[\\w$]*(?:Exception|Error|Throwable)(?::.*)?)\\s*$");

    /** "\tat com.foo.Bar.baz(Bar.java:42)" and "... 12 more". */
    private static final Pattern FRAME = Pattern.compile(
            "^\\s*(at\\s+\\S.*|\\.\\.\\.\\s*\\d+\\s+(?:more|de plus).*|Suppressed:\\s*\\S.*)\\s*$");

    /** "at com.foo.Bar.baz(Bar.java:42)" -> package path + file name. */
    private static final Pattern SOURCE_FRAME = Pattern.compile(
            "at\\s+([\\w$.]+)\\.[\\w$<>]+\\(([\\w$]+\\.java):(\\d+)\\)");

    private StackTraceExtractor() {
    }

    /** The last complete stack trace in {@code consoleText}, or null. */
    static String lastStackTrace(final String consoleText) {
        if (consoleText == null || consoleText.isEmpty()) {
            return null;
        }
        final String[] lines = consoleText.split("\r?\n");
        int bestStart = -1;
        int bestEnd = -1;
        int i = 0;
        while (i < lines.length) {
            if (HEADER.matcher(lines[i]).matches()
                    && i + 1 < lines.length && FRAME.matcher(lines[i + 1]).matches()) {
                final int start = i;
                i++;
                while (i < lines.length
                        && (FRAME.matcher(lines[i]).matches() || HEADER.matcher(lines[i]).matches())) {
                    i++;
                }
                bestStart = start;
                bestEnd = i;
            } else {
                i++;
            }
        }
        if (bestStart < 0) {
            return null;
        }
        final StringBuilder out = new StringBuilder();
        for (int line = bestStart; line < bestEnd; line++) {
            out.append(lines[line]).append('\n');
        }
        return out.toString().trim();
    }

    /**
     * Workspace-relative candidate source paths mentioned by the trace, deepest
     * frame first: {@code com/foo/Bar.java} for {@code at com.foo.Bar.baz(Bar.java:42)}.
     */
    static List<String> sourceCandidates(final String stackTrace) {
        final List<String> candidates = new ArrayList<String>();
        if (stackTrace == null) {
            return candidates;
        }
        final Matcher matcher = SOURCE_FRAME.matcher(stackTrace);
        while (matcher.find() && candidates.size() < 10) {
            final String qualifiedClass = matcher.group(1);
            final String fileName = matcher.group(2);
            final int lastDot = qualifiedClass.lastIndexOf('.');
            final String packagePath = lastDot < 0 ? "" : qualifiedClass.substring(0, lastDot).replace('.', '/');
            final String candidate = packagePath.isEmpty() ? fileName : packagePath + "/" + fileName;
            if (!candidates.contains(candidate)) {
                candidates.add(candidate);
            }
        }
        return candidates;
    }
}
