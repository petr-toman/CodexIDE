package org.codexide.codex.api;

import java.util.ArrayList;
import java.util.List;

import org.codexide.codex.model.FileMatch;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * App Server v2 filesystem methods ({@code fs/*}) and the top-level
 * {@code fuzzyFileSearch}. All paths must be absolute.
 */
public final class FsApi {

    private final JsonRpcPeer peer;

    public FsApi(final JsonRpcPeer peer) {
        this.peer = peer;
    }

    public JSONObject readFile(final String path) {
        return peer.call("fs/readFile", pathParams(path));
    }

    public JSONObject writeFile(final JSONObject params) {
        return peer.call("fs/writeFile", params == null ? new JSONObject() : params);
    }

    public JSONObject createDirectory(final String path) {
        return peer.call("fs/createDirectory", pathParams(path));
    }

    public JSONObject getMetadata(final String path) {
        return peer.call("fs/getMetadata", pathParams(path));
    }

    public JSONObject readDirectory(final String path) {
        return peer.call("fs/readDirectory", pathParams(path));
    }

    public JSONObject remove(final JSONObject params) {
        return peer.call("fs/remove", params == null ? new JSONObject() : params);
    }

    public JSONObject copy(final JSONObject params) {
        return peer.call("fs/copy", params == null ? new JSONObject() : params);
    }

    public JSONObject watch(final String watchId, final String path) {
        final JSONObject params = new JSONObject();
        params.put("watchId", watchId);
        params.put("path", path);
        return peer.call("fs/watch", params);
    }

    public JSONObject unwatch(final String watchId) {
        final JSONObject params = new JSONObject();
        params.put("watchId", watchId);
        return peer.call("fs/unwatch", params);
    }

    /**
     * Fuzzy-searches file and directory names under the given roots
     * ({@code fuzzyFileSearch}), best matches first. Typical use: powering an
     * {@code @file} completion popup.
     */
    public List<FileMatch> fuzzyFileSearch(final String query, final List<String> roots) {
        final JSONObject params = new JSONObject();
        params.put("query", query == null ? "" : query);
        final JSONArray rootsArray = new JSONArray();
        if (roots != null) {
            for (final String root : roots) {
                if (root != null) {
                    rootsArray.add(root);
                }
            }
        }
        params.put("roots", rootsArray);
        final JSONObject result = peer.call("fuzzyFileSearch", params);
        final List<FileMatch> matches = new ArrayList<FileMatch>();
        final JSONArray files = result.optJSONArray("files");
        if (files != null) {
            final int count = files.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                final FileMatch match = FileMatch.fromJson(files.optJSONObject(i));
                if (match != null) {
                    matches.add(match);
                }
            }
        }
        return matches;
    }

    private static JSONObject pathParams(final String path) {
        final JSONObject params = new JSONObject();
        params.put("path", path);
        return params;
    }
}
