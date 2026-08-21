package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Identifies the integration to the App Server during {@code initialize}.
 * {@code name} is used by the OpenAI Compliance Logs Platform.
 */
public final class ClientInfo {

    private final String name;
    private final String title;
    private final String version;

    public ClientInfo(final String name, final String title, final String version) {
        this.name = name;
        this.title = title;
        this.version = version;
    }

    public String name() {
        return name;
    }

    public String title() {
        return title;
    }

    public String version() {
        return version;
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.put("name", name == null ? "" : name);
        if (title != null) {
            object.put("title", title);
        }
        if (version != null) {
            object.put("version", version);
        }
        return object;
    }
}
