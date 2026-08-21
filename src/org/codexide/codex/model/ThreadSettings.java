package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/** Effective settings attached to a thread. */
public final class ThreadSettings {

    public enum ApprovalsReviewer { USER, AUTO_REVIEW, GUARDIAN_SUBAGENT, UNKNOWN }
    public enum Summary { AUTO, CONCISE, DETAILED, NONE, UNKNOWN }
    public enum Personality { NONE, FRIENDLY, PRAGMATIC, UNKNOWN }

    private final String approvalPolicy;
    private final ApprovalsReviewer approvalsReviewer;
    private final String approvalsReviewerWire;
    private final CollaborationMode collaborationMode;
    private final String cwd;
    private final ReasoningEffort effort;
    private final String model;
    private final String modelProvider;
    private final Summary summary;
    private final String summaryWire;
    private final Personality personality;
    private final String personalityWire;
    private final SandboxPolicy sandboxPolicy;
    private final String serviceTier;
    private final String permissionProfileId;
    private final String permissionProfileExtends;
    private final JSONObject raw;

    private ThreadSettings(final JSONObject object) {
        this.approvalPolicy = scalarOrType(object, "approvalPolicy");
        this.approvalsReviewerWire = JsonSupport.optStringOrNull(object, "approvalsReviewer");
        this.approvalsReviewer = approvalsReviewer(approvalsReviewerWire);
        this.collaborationMode = CollaborationMode.fromJson(object.optJSONObject("collaborationMode"));
        this.cwd = JsonSupport.optStringOrNull(object, "cwd");
        this.effort = ReasoningEffort.fromWire(JsonSupport.optStringOrNull(object, "effort"));
        this.model = JsonSupport.optStringOrNull(object, "model");
        this.modelProvider = JsonSupport.optStringOrNull(object, "modelProvider");
        this.summaryWire = JsonSupport.optStringOrNull(object, "summary");
        this.summary = summary(summaryWire);
        this.personalityWire = JsonSupport.optStringOrNull(object, "personality");
        this.personality = personality(personalityWire);
        this.sandboxPolicy = SandboxPolicy.fromJson(object.optJSONObject("sandboxPolicy"));
        this.serviceTier = JsonSupport.optStringOrNull(object, "serviceTier");
        final JSONObject profile = object.optJSONObject("activePermissionProfile");
        this.permissionProfileId = JsonSupport.optStringOrNull(profile, "id");
        this.permissionProfileExtends = JsonSupport.optStringOrNull(profile, "extends");
        this.raw = object;
    }

    public static ThreadSettings fromJson(final JSONObject object) {
        return object == null ? null : new ThreadSettings(object);
    }

    private static String scalarOrType(final JSONObject object, final String key) {
        final JSONObject structured = object.optJSONObject(key);
        if (structured != null) {
            return JsonSupport.optStringOrNull(structured, "type");
        }
        return JsonSupport.optStringOrNull(object, key);
    }

    private static ApprovalsReviewer approvalsReviewer(final String value) {
        if ("user".equals(value)) { return ApprovalsReviewer.USER; }
        if ("auto_review".equals(value)) { return ApprovalsReviewer.AUTO_REVIEW; }
        if ("guardian_subagent".equals(value)) { return ApprovalsReviewer.GUARDIAN_SUBAGENT; }
        return ApprovalsReviewer.UNKNOWN;
    }

    private static Summary summary(final String value) {
        if ("auto".equals(value)) { return Summary.AUTO; }
        if ("concise".equals(value)) { return Summary.CONCISE; }
        if ("detailed".equals(value)) { return Summary.DETAILED; }
        if ("none".equals(value)) { return Summary.NONE; }
        return Summary.UNKNOWN;
    }

    private static Personality personality(final String value) {
        if ("none".equals(value)) { return Personality.NONE; }
        if ("friendly".equals(value)) { return Personality.FRIENDLY; }
        if ("pragmatic".equals(value)) { return Personality.PRAGMATIC; }
        return Personality.UNKNOWN;
    }

    public String approvalPolicy() { return approvalPolicy; }
    public ApprovalsReviewer approvalsReviewer() { return approvalsReviewer; }
    public String approvalsReviewerWire() { return approvalsReviewerWire; }
    public CollaborationMode collaborationMode() { return collaborationMode; }
    public String cwd() { return cwd; }
    public ReasoningEffort effort() { return effort; }
    public String model() { return model; }
    public String modelProvider() { return modelProvider; }
    public Summary summary() { return summary; }
    public String summaryWire() { return summaryWire; }
    public Personality personality() { return personality; }
    public String personalityWire() { return personalityWire; }
    public SandboxPolicy sandboxPolicy() { return sandboxPolicy; }
    public String serviceTier() { return serviceTier; }
    public String permissionProfileId() { return permissionProfileId; }
    public String permissionProfileExtends() { return permissionProfileExtends; }
    public JSONObject raw() { return raw; }
}
