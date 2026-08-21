package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONObject;

/**
 * Per-connection capabilities sent with {@code initialize}.
 */
public final class Capabilities {

    private Boolean experimentalApi;
    private final List<String> optOutNotificationMethods;

    public Capabilities() {
        this.optOutNotificationMethods = new ArrayList<String>();
    }

    public Capabilities experimentalApi(final boolean value) {
        this.experimentalApi = Boolean.valueOf(value);
        return this;
    }

    public Capabilities optOutNotification(final String method) {
        this.optOutNotificationMethods.add(method);
        return this;
    }

    public boolean isExperimentalApiEnabled() {
        return experimentalApi != null && experimentalApi.booleanValue();
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        if (experimentalApi != null) {
            object.put("experimentalApi", experimentalApi.booleanValue());
        }
        if (!optOutNotificationMethods.isEmpty()) {
            object.put("optOutNotificationMethods", JsonSupport.stringArray(optOutNotificationMethods));
        }
        return object;
    }
}
