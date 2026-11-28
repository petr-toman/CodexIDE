package org.codexide;

import java.nio.file.Files;
import java.nio.file.Path;
import org.codexide.codex.model.ApprovalPolicy;
import org.codexide.codex.model.ReasoningEffort;
import org.codexide.codex.model.ThreadStartParams;
import org.eclipse.jface.preference.PreferenceStore;

/** Runs without a Codex account, SAP system or graphical display. */
public final class RegressionTests {
    public static void main(final String[] args) throws Exception {
        final TerminalOutput output = new TerminalOutput();
        output.append("normal \u001b[3");
        output.append("1mred\u001b[0m\r\n");
        require("normal red\n".equals(output.text()), "split ANSI color sequence");
        output.clear();
        output.append("\u001b]8;;https://example.test\u001b");
        output.append("\\link\u001b]8;;\u0007\u0000\u0001");
        require("link".equals(output.text()), "OSC hyperlinks and control characters");
        output.clear(); output.append("abc\bd");
        require("abd".equals(output.text()), "backspace handling");
        output.clear(); output.append("x".repeat(1_000_000));
        require(output.text().length() < TerminalOutput.LIMIT + 100, "bounded log preview");
        require(output.text().contains("truncated"), "visible truncation notice");
        output.append("x".repeat(1_000_000));
        require(output.text().length() < TerminalOutput.LIMIT + 100, "bound survives later deltas");

        final Path file = Files.createTempFile("codexide-preferences-", ".prefs");
        try {
            final PreferenceStore first = new PreferenceStore(file.toString());
            ConversationPreferences.initialize(first);
            require(ThreadStartParams.SANDBOX_WORKSPACE_WRITE.equals(ConversationPreferences.startParams(first).sandbox()), "safe initial mode");
            require(ApprovalPolicy.ON_REQUEST == ConversationPreferences.startParams(first).approvalPolicy(), "safe initial approvals");
            first.setValue(ConversationPreferences.MODE, 2);
            first.setValue(ConversationPreferences.APPROVAL, "never");
            first.setValue(ConversationPreferences.MODEL, "user-selected-model");
            first.setValue(ConversationPreferences.EFFORT, "high");
            first.setValue(ConversationPreferences.SHOW_OUTPUT, true);
            first.save();
            final PreferenceStore restarted = new PreferenceStore(file.toString());
            restarted.load(); ConversationPreferences.initialize(restarted);
            final ThreadStartParams params = ConversationPreferences.startParams(restarted);
            require(ThreadStartParams.SANDBOX_DANGER_FULL_ACCESS.equals(params.sandbox()), "mode survives restart");
            require(params.approvalPolicy() == ApprovalPolicy.NEVER, "explicit approval choice survives restart");
            require("user-selected-model".equals(params.model()), "model survives restart");
            require(params.reasoningEffort() == ReasoningEffort.HIGH, "effort survives restart");
            require(restarted.getBoolean(ConversationPreferences.SHOW_OUTPUT), "output preference survives restart");
            restarted.setValue(ConversationPreferences.APPROVAL, "obsolete-approval");
            require(ConversationPreferences.startParams(restarted).approvalPolicy() == ApprovalPolicy.ON_REQUEST, "unknown approval does not auto-approve");
            restarted.setValue(ConversationPreferences.MODE, 3);
            require(ThreadStartParams.SANDBOX_READ_ONLY.equals(ConversationPreferences.startParams(restarted).sandbox()), "plan is read-only");
        } finally { Files.deleteIfExists(file); }
        System.out.println("PASS: terminal decoding, bounded output and preference restart regressions");
    }
    public static void require(final boolean condition, final String description) {
        if (!condition) { throw new AssertionError(description); }
    }
}
