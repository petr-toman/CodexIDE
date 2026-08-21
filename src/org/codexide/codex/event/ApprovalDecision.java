package org.codexide.codex.event;

import java.util.ArrayList;
import java.util.List;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/**
 * A decision returned in response to a command-execution or file-change
 * approval request. Decision values follow the App Server spec: {@code accept},
 * {@code acceptForSession}, {@code decline}, {@code cancel}, or an
 * {@code acceptWithExecpolicyAmendment} object (command execution only).
 *
 * <p>The decision is serialized as {@code { "decision": <value> }}. For the
 * deprecated legacy approval requests ({@code execCommandApproval},
 * {@code applyPatchApproval}) the same decision is serialized with
 * {@link #toLegacyResult()} using the legacy {@code ReviewDecision} values
 * ({@code approved}, {@code approved_for_session}, {@code denied},
 * {@code abort}).
 */
public final class ApprovalDecision {

    private static final String KIND_ACCEPT = "accept";
    private static final String KIND_ACCEPT_FOR_SESSION = "acceptForSession";
    private static final String KIND_DECLINE = "decline";
    private static final String KIND_CANCEL = "cancel";
    private static final String KIND_EXECPOLICY_AMENDMENT = "acceptWithExecpolicyAmendment";

    private final String kind;
    private final List<String> execpolicyAmendment;

    private ApprovalDecision(final String kind, final List<String> execpolicyAmendment) {
        this.kind = kind;
        this.execpolicyAmendment = execpolicyAmendment;
    }

    public static ApprovalDecision accept() {
        return new ApprovalDecision(KIND_ACCEPT, null);
    }

    public static ApprovalDecision acceptForSession() {
        return new ApprovalDecision(KIND_ACCEPT_FOR_SESSION, null);
    }

    public static ApprovalDecision decline() {
        return new ApprovalDecision(KIND_DECLINE, null);
    }

    public static ApprovalDecision cancel() {
        return new ApprovalDecision(KIND_CANCEL, null);
    }

    public static ApprovalDecision acceptWithExecpolicyAmendment(final List<String> amendment) {
        final List<String> copy = new ArrayList<String>();
        if (amendment != null) {
            copy.addAll(amendment);
        }
        return new ApprovalDecision(KIND_EXECPOLICY_AMENDMENT, copy);
    }

    /** Whether this decision approves the request (in any accept form). */
    public boolean isAccepted() {
        return KIND_ACCEPT.equals(kind) || KIND_ACCEPT_FOR_SESSION.equals(kind)
                || KIND_EXECPOLICY_AMENDMENT.equals(kind);
    }

    public JSONObject toResult() {
        final JSONObject result = new JSONObject();
        if (KIND_EXECPOLICY_AMENDMENT.equals(kind)) {
            final JSONObject inner = new JSONObject();
            inner.put("execpolicy_amendment", toArray(execpolicyAmendment));
            final JSONObject value = new JSONObject();
            value.put("acceptWithExecpolicyAmendment", inner);
            result.put("decision", value);
        } else {
            result.put("decision", kind);
        }
        return result;
    }

    /**
     * Serializes this decision for the deprecated {@code execCommandApproval} /
     * {@code applyPatchApproval} requests, which expect the legacy
     * {@code ReviewDecision} representation.
     */
    public JSONObject toLegacyResult() {
        final JSONObject result = new JSONObject();
        if (KIND_EXECPOLICY_AMENDMENT.equals(kind)) {
            final JSONObject inner = new JSONObject();
            inner.put("proposed_execpolicy_amendment", toArray(execpolicyAmendment));
            final JSONObject value = new JSONObject();
            value.put("approved_execpolicy_amendment", inner);
            result.put("decision", value);
        } else if (KIND_ACCEPT.equals(kind)) {
            result.put("decision", "approved");
        } else if (KIND_ACCEPT_FOR_SESSION.equals(kind)) {
            result.put("decision", "approved_for_session");
        } else if (KIND_CANCEL.equals(kind)) {
            result.put("decision", "abort");
        } else {
            result.put("decision", "denied");
        }
        return result;
    }

    private static JSONArray toArray(final List<String> values) {
        final JSONArray array = new JSONArray();
        if (values != null) {
            final int count = values.size();
            int i = 0;
            for (i = 0; i < count; i++) {
                array.add(values.get(i));
            }
        }
        return array;
    }
}
