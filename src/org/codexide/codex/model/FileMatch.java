package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * One {@code fuzzyFileSearch} result: a file (or directory) whose name fuzzily
 * matches the query, with the server's relevance score.
 */
public final class FileMatch {

    private final String fileName;
    private final String path;
    private final String root;
    private final long score;
    private final String matchType;
    private final JSONObject raw;

    private FileMatch(final JSONObject object) {
        this.fileName = JsonSupport.optStringOrNull(object, "file_name");
        this.path = JsonSupport.optStringOrNull(object, "path");
        this.root = JsonSupport.optStringOrNull(object, "root");
        this.score = object.optLong("score", 0);
        this.matchType = JsonSupport.optStringOrNull(object, "match_type");
        this.raw = object;
    }

    public static FileMatch fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new FileMatch(object);
    }

    /** Base name of the matched file. */
    public String fileName() {
        return fileName;
    }

    /** Path of the match, relative to {@link #root()}. */
    public String path() {
        return path;
    }

    /** Search root the match was found under. */
    public String root() {
        return root;
    }

    /** Relevance score (higher is better). */
    public long score() {
        return score;
    }

    /** {@code "file"} or {@code "directory"}. */
    public String matchType() {
        return matchType;
    }

    public JSONObject raw() {
        return raw;
    }
}
