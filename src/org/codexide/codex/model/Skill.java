package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * A skill metadata entry returned by {@code skills/list}: a named
 * {@code SKILL.md} folder the App Server discovered on disk.
 */
public final class Skill {

    private final String name;
    private final String path;
    private final String scope;
    private final String description;
    private final boolean enabled;
    private final JSONObject raw;

    private Skill(final JSONObject object) {
        this.name = JsonSupport.optStringOrNull(object, "name");
        this.path = JsonSupport.optStringOrNull(object, "path");
        this.scope = JsonSupport.optStringOrNull(object, "scope");
        this.description = JsonSupport.optStringOrNull(object, "description");
        this.enabled = object.optBoolean("enabled", true);
        this.raw = object;
    }

    public static Skill fromJson(final JSONObject object) {
        if (object == null) {
            return null;
        }
        return new Skill(object);
    }

    /**
     * Returns a copy of this skill with a different {@code enabled} flag, leaving every other
     * field untouched. Used to reflect a {@code skills/config/write} toggle in the model without
     * re-scanning the whole list.
     */
    public Skill withEnabled(final boolean newEnabled) {
        final JSONObject copy = raw == null ? new JSONObject() : new JSONObject(raw.toString());
        copy.put("enabled", newEnabled);
        return new Skill(copy);
    }

    public String name() {
        return name;
    }

    /** Absolute path of the skill: its directory or its {@code SKILL.md} file. */
    public String path() {
        return path;
    }

    /** Where the skill comes from (e.g. {@code user}, {@code project}); may be null. */
    public String scope() {
        return scope;
    }

    public String description() {
        return description;
    }

    /** Whether the skill is enabled; servers that omit the flag mean enabled. */
    public boolean enabled() {
        return enabled;
    }

    public JSONObject raw() {
        return raw;
    }
}
