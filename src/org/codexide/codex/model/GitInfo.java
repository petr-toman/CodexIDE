package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Git metadata persisted with a thread.
 */
public final class GitInfo {

    private final String sha;
    private final String branch;
    private final String originUrl;

    public GitInfo(final String sha, final String branch, final String originUrl) {
        this.sha = sha;
        this.branch = branch;
        this.originUrl = originUrl;
    }

    public String sha() {
        return sha;
    }

    public String branch() {
        return branch;
    }

    public String originUrl() {
        return originUrl;
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.putOpt("sha", sha);
        object.putOpt("branch", branch);
        object.putOpt("originUrl", originUrl);
        return object;
    }

    public static GitInfo fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new GitInfo(
                JsonSupport.optStringOrNull(object, "sha"),
                JsonSupport.optStringOrNull(object, "branch"),
                JsonSupport.optStringOrNull(object, "originUrl"));
    }
}
