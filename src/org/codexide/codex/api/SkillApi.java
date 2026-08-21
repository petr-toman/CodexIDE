package org.codexide.codex.api;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.codexide.codex.model.JsonSupport;
import org.codexide.codex.model.Skill;
import org.codexide.codex.rpc.JsonRpcPeer;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Skill discovery, configuration and management methods.
 *
 * <p>The App Server exposes skills as a read/configure surface ({@code
 * skills/list}, {@code skills/config/write}, {@code skills/extraRoots/set}): it
 * has no method that creates, edits or deletes the <em>content</em> of a skill.
 * A skill is a folder on disk holding a {@code SKILL.md} file, so the CRUD
 * helpers here manipulate those files through the filesystem methods
 * ({@code fs/*}) and then ask the server to re-scan with
 * {@code skills/list forceReload=true}. Local skill file changes are also
 * echoed back by the server through the {@code skills/changed} notification.
 *
 * <p>Because the App Server runs on the same host, absolute paths handed to the
 * {@code fs/*} methods are ordinary local paths; the helpers use
 * {@link java.io.File} to join and inspect them.
 */
public final class SkillApi {

    /** Skill entry-point file inside a skill directory. */
    public static final String SKILL_FILE = "SKILL.md";

    private final JsonRpcPeer peer;
    private final FsApi fs;

    public SkillApi(final JsonRpcPeer peer) {
        this.peer = peer;
        this.fs = new FsApi(peer);
    }

    // ------------------------------------------------------------------
    // Discovery / configuration (native skills/* methods)
    // ------------------------------------------------------------------

    public List<Skill> list(final List<String> cwds, final boolean forceReload) {
        final JSONObject params = new JSONObject();
        params.put("cwds", JsonSupport.stringArray(cwds));
        params.put("forceReload", forceReload);
        return list(params);
    }

    /**
     * Lists skills with full control over the request parameters (for example
     * {@code perCwdExtraUserRoots}).
     */
    public List<Skill> list(final JSONObject params) {
        final JSONObject result = peer.call("skills/list", params == null ? new JSONObject() : params);
        return parseSkills(result.optJSONArray("data"));
    }

    /** Enables/disables a skill selected by its absolute path. */
    public void configWrite(final String path, final boolean enabled) {
        final JSONObject params = new JSONObject();
        params.put("path", path);
        params.put("enabled", enabled);
        peer.call("skills/config/write", params);
    }

    /** Enables/disables a skill selected by name. */
    public void configWriteByName(final String name, final boolean enabled) {
        final JSONObject params = new JSONObject();
        params.put("name", name);
        params.put("enabled", enabled);
        peer.call("skills/config/write", params);
    }

    /** Declares extra root directories the server should scan for skills. */
    public void extraRootsSet(final List<String> extraRoots) {
        final JSONObject params = new JSONObject();
        params.put("extraRoots", JsonSupport.stringArray(extraRoots));
        peer.call("skills/extraRoots/set", params);
    }

    /**
     * Forces the server to drop its skills cache and re-scan from disk. Call
     * after mutating skill files so the next {@code skills/list} (and every open
     * skill selector) reflects the change.
     */
    public List<Skill> reload(final List<String> cwds) {
        return list(cwds == null ? new ArrayList<String>() : cwds, true);
    }

    // ------------------------------------------------------------------
    // Content management (fs/* helpers)
    // ------------------------------------------------------------------

    /**
     * Resolves the editable file backing a skill. A skill {@code path} is either
     * the {@code SKILL.md} file itself or the directory that contains it; this
     * returns the file to read/write in both cases.
     */
    public String resolveSkillFile(final String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        try {
            final JSONObject meta = fs.getMetadata(path);
            if (meta.optBoolean("isDirectory", false)) {
                return new File(path, SKILL_FILE).getPath();
            }
            return path;
        } catch (final RuntimeException ex) {
            // Fall back to a name-based guess when the path cannot be inspected.
            return looksLikeTextFile(path) ? path : new File(path, SKILL_FILE).getPath();
        }
    }

    /** Reads a skill's entry file as UTF-8 text. */
    public String readSkillContent(final String path) {
        return readFileUtf8(resolveSkillFile(path));
    }

    /** Reads an absolute file as UTF-8 text ({@code fs/readFile} + base64 decode). */
    public String readFileUtf8(final String filePath) {
        final JSONObject result = fs.readFile(filePath);
        final String base64 = result.optString("dataBase64", "");
        if (base64.isEmpty()) {
            return "";
        }
        final byte[] bytes = Base64.getDecoder().decode(base64);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /** Writes UTF-8 text to an absolute file ({@code fs/writeFile} with base64). */
    public void writeFileUtf8(final String filePath, final String content) {
        final JSONObject params = new JSONObject();
        params.put("path", filePath);
        final byte[] bytes = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);
        params.put("dataBase64", Base64.getEncoder().encodeToString(bytes));
        fs.writeFile(params);
    }

    /**
     * Creates a new skill named {@code skillName} under {@code skillsRoot} by
     * writing {@code content} into {@code <skillsRoot>/<skillName>/SKILL.md}.
     * Returns the skill directory path.
     */
    public String createSkill(final String skillsRoot, final String skillName, final String content) {
        final String safeName = sanitizeName(skillName);
        final String skillDir = new File(skillsRoot, safeName).getPath();
        fs.createDirectory(skillDir);
        writeFileUtf8(new File(skillDir, SKILL_FILE).getPath(), content);
        return skillDir;
    }

    /**
     * Resolves the on-disk directory owning a skill: the directory itself when
     * {@code path} is a directory, otherwise the parent of the skill file. Used
     * to know what a delete would remove.
     */
    public String resolveSkillDirectory(final String path) {
        if (path == null || path.isEmpty()) {
            return path;
        }
        try {
            final JSONObject meta = fs.getMetadata(path);
            if (meta.optBoolean("isDirectory", false)) {
                return path;
            }
        } catch (final RuntimeException ex) {
            if (!looksLikeTextFile(path)) {
                return path;
            }
        }
        final File parent = new File(path).getParentFile();
        return parent == null ? path : parent.getPath();
    }

    /**
     * Removes the skill's directory tree ({@code fs/remove} recursive). Pass the
     * path returned by {@link #resolveSkillDirectory(String)} after confirming
     * with the user.
     */
    public void deleteSkillDirectory(final String skillDirectory) {
        final JSONObject params = new JSONObject();
        params.put("path", skillDirectory);
        params.put("recursive", true);
        params.put("force", true);
        fs.remove(params);
    }

    /** Default user-level skills root: {@code $CODEX_HOME/skills} or {@code ~/.codex/skills}. */
    public static String defaultUserSkillsRoot() {
        String home = System.getenv("CODEX_HOME");
        if (home == null || home.isEmpty()) {
            home = new File(System.getProperty("user.home"), ".codex").getPath();
        }
        return new File(home, "skills").getPath();
    }

    // ------------------------------------------------------------------
    // Response parsing
    // ------------------------------------------------------------------

    /**
     * Tolerantly flattens a {@code skills/list} {@code data} array into the list
     * of {@link Skill} entries (each carrying at least {@code name} and
     * {@code path}). Handles both the grouped shape ({@code data[].skills[]}
     * with per-cwd errors) and the flat {@code data[].metadata} / bare-entry
     * shapes different server builds have used.
     */
    public static List<Skill> parseSkills(final JSONArray data) {
        final List<Skill> skills = new ArrayList<Skill>();
        if (data == null) {
            return skills;
        }
        final int count = data.size();
        for (int i = 0; i < count; i++) {
            final JSONObject entry = data.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            final JSONArray nested = entry.optJSONArray("skills");
            if (nested != null) {
                final int n = nested.size();
                for (int j = 0; j < n; j++) {
                    final JSONObject meta = nested.optJSONObject(j);
                    if (meta != null && meta.optString("name", null) != null) {
                        skills.add(Skill.fromJson(meta));
                    }
                }
                continue;
            }
            final JSONObject meta = entry.optJSONObject("metadata");
            if (meta != null && meta.optString("name", null) != null) {
                skills.add(Skill.fromJson(meta));
            } else if (entry.optString("name", null) != null && entry.optString("path", null) != null) {
                skills.add(Skill.fromJson(entry));
            }
        }
        return skills;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static boolean looksLikeTextFile(final String path) {
        final String lower = path.toLowerCase();
        return lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".txt");
    }

    /** Keeps a filesystem-safe, skill-friendly folder name. */
    private static String sanitizeName(final String name) {
        if (name == null) {
            return "skill";
        }
        final String trimmed = name.trim().replaceAll("[\\\\/:*?\"<>|]", "-");
        return trimmed.isEmpty() ? "skill" : trimmed;
    }
}
