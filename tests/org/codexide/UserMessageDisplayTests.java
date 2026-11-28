package org.codexide;

/** Keep ordinary code/examples visible; only fold the recognized generated metadata suffix. */
public final class UserMessageDisplayTests {
    public static void main(String[] args) {
        final String context = "IDE context (Eclipse):\n- Workspace: /project\n- Active editor: none\n";
        final String raw = "**My question**\n\n" + context;
        final UserMessageDisplay split = UserMessageDisplay.split(raw);
        check(split.body().equals("**My question**") && split.context().equals(context), "known generated suffix is separate from the question");
        check(UserMessageDisplay.split(raw.replace("\n", "\r\n")).context() != null, "Windows line endings are recognized without changing the stored raw message");
        for (String ordinary : new String[]{"Question", "Example\n\n" + context + "and then some actual prose",
                "Question\n\nIDE context (Eclipse):\n- Workspace: /project\n",
                "```text\n\n" + context + "```", "````markdown\n```\n\n" + context,
                "~~~text\n\n" + context, "```text\n```not-a-closing-fence\n\n" + context}) {
            final UserMessageDisplay value = UserMessageDisplay.split(ordinary);
            check(value.context() == null && value.body().equals(ordinary), "ordinary text or a fenced example is never collapsed");
        }
        final String active = "Question\n\nIDE context (Eclipse):\n- Workspace: /project\n- Active file: /demo/report.abap\n- Project: demo\n- Cursor: line 4, column 2\n- Selection: lines 4 to 8\n- Open editors:\n    report.abap (active)\n    other.abap\n";
        check(UserMessageDisplay.split(active).context() != null, "active editor and open editor metadata remains accessible");
        System.out.println("PASS: display-only Eclipse context folding and literal/code-fence preservation");
    }
    private static void check(boolean ok, String message) { RegressionTests.require(ok, message); }
}
