package org.codexide;

import org.codexide.codex.model.ApprovalPolicy;
import org.codexide.codex.model.ReasoningEffort;
import org.codexide.codex.model.ThreadStartParams;
import org.eclipse.jface.preference.IPreferenceStore;

/** Workspace-local choices, updated only by an explicit user selection. */
final class ConversationPreferences {
    static final String MODE = "chat.lastMode";
    static final String APPROVAL = "chat.lastApproval";
    static final String MODEL = "chat.lastModel";
    static final String EFFORT = "chat.lastEffort";
    static final String SHOW_OUTPUT = "chat.showCommandOutput";
    static final String REOPEN = "chat.reopenOnStartup";
    static final String EXECUTABLE = "connection.executable";
    static final String CUSTOM_PROXY = "connection.customProxy";
    static final String PROXY_URL = "connection.proxyUrl";
    static final String NO_PROXY = "connection.noProxy";

    static void initialize(final IPreferenceStore store) {
        store.setDefault(MODE, 1); // Code (workspace-write), never silently escalate permissions.
        store.setDefault(APPROVAL, "on-request");
        store.setDefault(MODEL, ""); store.setDefault(EFFORT, "");
        store.setDefault(SHOW_OUTPUT, false); store.setDefault(REOPEN, true);
        store.setDefault(EXECUTABLE, "");
        store.setDefault(CUSTOM_PROXY, false);
        store.setDefault(PROXY_URL, "");
        store.setDefault(NO_PROXY, org.codexide.codex.ProxyEnvironment.DEFAULT_BYPASS);
    }

    static ThreadStartParams startParams(final IPreferenceStore store) {
        final int mode = store.getInt(MODE);
        final ThreadStartParams params = new ThreadStartParams()
                .sandbox(mode == 0 || mode == 3 ? ThreadStartParams.SANDBOX_READ_ONLY
                        : mode == 2 ? ThreadStartParams.SANDBOX_DANGER_FULL_ACCESS : ThreadStartParams.SANDBOX_WORKSPACE_WRITE);
        final ApprovalPolicy policy = ApprovalPolicy.fromWire(store.getString(APPROVAL));
        params.approvalPolicy(policy == null ? ApprovalPolicy.ON_REQUEST : policy);
        if (!store.getString(MODEL).isEmpty()) { params.model(store.getString(MODEL)); }
        final ReasoningEffort effort = ReasoningEffort.fromWire(store.getString(EFFORT));
        if (effort != null) { params.reasoningEffort(effort); }
        return params;
    }
    private ConversationPreferences() { }
}
