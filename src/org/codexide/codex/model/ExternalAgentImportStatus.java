package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/** Progress or final result for an external-agent configuration import. */
public final class ExternalAgentImportStatus {
    private final String importId;
    private final List<ExternalAgentImportTypeResult> itemTypeResults;
    private final JSONObject raw;

    private ExternalAgentImportStatus(final JSONObject object) {
        this.importId = JsonSupport.optStringOrNull(object, "importId");
        final List<ExternalAgentImportTypeResult> results = new ArrayList<ExternalAgentImportTypeResult>();
        final JSONArray array = object.optJSONArray("itemTypeResults");
        if (array != null) {
            final int count = array.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                final ExternalAgentImportTypeResult result =
                        ExternalAgentImportTypeResult.fromJson(array.optJSONObject(i));
                if (result != null) {
                    results.add(result);
                }
            }
        }
        this.itemTypeResults = Collections.unmodifiableList(results);
        this.raw = object;
    }

    public static ExternalAgentImportStatus fromJson(final JSONObject object) {
        return object == null ? null : new ExternalAgentImportStatus(object);
    }

    public String importId() { return importId; }
    public List<ExternalAgentImportTypeResult> itemTypeResults() { return itemTypeResults; }
    public JSONObject raw() { return raw; }
}
