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
        markdownTables();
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
    private static void markdownTables() {
        final String source = "**Intro**\r\n\r\n| Příloha | Velikost | Detail |\r\n"
                + "| :--- | ---: | :---: |\r\n| **JPG** | 120 | `a\\|b` |\r\n| PDF |\r\n\r\n- Following";
        final var sections = MarkdownTable.split(source);
        require(sections.size() == 3 && sections.getFirst().text().contains("**Intro**")
                && sections.getLast().text().contains("- Following"), "Markdown around table is preserved");
        final var table = sections.get(1).table();
        require(table.alignments().equals(java.util.List.of(MarkdownTable.Alignment.LEFT,
                MarkdownTable.Alignment.RIGHT, MarkdownTable.Alignment.CENTER)), "table alignment markers");
        require(table.rows().get(1).get(2).equals("`a|b`") && table.rows().get(2).get(2).isEmpty(),
                "escaped pipe and missing cells");
        final MarkdownText cell = MarkdownText.parseTableCell("`a|b` and [manual](https://example.test)", true);
        require(cell.displayText().equals("a|b and manual")
                && cell.runs().stream().anyMatch(r -> (r.style() & MarkdownText.CODE) != 0)
                && cell.runs().stream().anyMatch(r -> "https://example.test".equals(r.url())),
                "inline code and links inside a table header");
        require(MarkdownTable.split("````md\n```\n" + source + "\n````").isEmpty(),
                "table-looking content in a fenced block stays source text");
        require(MarkdownTable.split("| A | B |\n| --- |\n| 1 | 2 |").isEmpty(), "invalid separator is text");
        require(MarkdownTable.split("| A | B |\n| --- | --- |\n| 1 | 2 | 3 |").isEmpty(),
                "extra cells stay in source rather than being dropped");
        require(MarkdownTable.split("| A | B |\n| --- | --- |\n" + "| 1 | 2 |\n".repeat(180)).isEmpty(),
                "large tables do not allocate unbounded widgets");
        System.out.println("PASS: Markdown tables, inline styles, code fences, and oversized-table fallback");
    }

    public static void require(final boolean condition, final String description) {
        if (!condition) { throw new AssertionError(description); }
    }
}
