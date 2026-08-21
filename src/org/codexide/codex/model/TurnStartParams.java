package org.codexide.codex.model;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * Parameters for {@code turn/start}. {@code threadId} and at least one input
 * item are required; the remaining fields are optional overrides.
 */
public final class TurnStartParams {

    private final String threadId;
    private final List<InputItem> input;
    private String cwd;
    private ApprovalPolicy approvalPolicy;
    private SandboxPolicy sandboxPolicy;
    private String model;
    private ReasoningEffort effort;
    private String summary;
    private String personality;
    private JSONObject outputSchema;
    private CollaborationMode collaborationMode;

    public TurnStartParams(final String threadId) {
        this.threadId = threadId;
        this.input = new ArrayList<InputItem>();
    }

    public TurnStartParams addText(final String text) {
        this.input.add(InputItem.text(text));
        return this;
    }

    public TurnStartParams addInput(final InputItem item) {
        this.input.add(item);
        return this;
    }

    public TurnStartParams cwd(final String value) {
        this.cwd = value;
        return this;
    }

    public TurnStartParams approvalPolicy(final ApprovalPolicy value) {
        this.approvalPolicy = value;
        return this;
    }

    public TurnStartParams sandboxPolicy(final SandboxPolicy value) {
        this.sandboxPolicy = value;
        return this;
    }

    public TurnStartParams model(final String value) {
        this.model = value;
        return this;
    }

    public TurnStartParams effort(final ReasoningEffort value) {
        this.effort = value;
        return this;
    }

    public TurnStartParams summary(final String value) {
        this.summary = value;
        return this;
    }

    public TurnStartParams personality(final String value) {
        this.personality = value;
        return this;
    }

    public TurnStartParams outputSchema(final JSONObject value) {
        this.outputSchema = value;
        return this;
    }

    /** Experimental: requires capabilities.experimentalApi. */
    public TurnStartParams collaborationMode(final CollaborationMode value) {
        this.collaborationMode = value;
        return this;
    }

    public JSONObject toJson() {
        final JSONObject object = new JSONObject();
        object.put("threadId", threadId);
        final JSONArray inputArray = new JSONArray();
        final int count = input.size();
        int i = 0;
        for (i = 0; i < count; i++) {
            inputArray.add(input.get(i).toJson());
        }
        object.put("input", inputArray);
        object.putOpt("cwd", cwd);
        if (approvalPolicy != null) {
            object.put("approvalPolicy", approvalPolicy.wire());
        }
        if (sandboxPolicy != null) {
            object.put("sandboxPolicy", sandboxPolicy.toJson());
        }
        object.putOpt("model", model);
        if (effort != null) {
            object.put("effort", effort.wire());
        }
        object.putOpt("summary", summary);
        object.putOpt("personality", personality);
        if (outputSchema != null) {
            object.put("outputSchema", outputSchema);
        }
        if (collaborationMode != null) {
            object.put("collaborationMode", collaborationMode.toJson());
        }
        return object;
    }
}
