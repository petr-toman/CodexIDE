package org.codexide;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.graphics.Color;

/** Native SWT smoke tests; run with a display (xvfb-run on Linux). */
public final class ChatUiTests {
    public static void main(final String[] args) {
        final Display display = new Display();
        final Shell shell = new Shell(display);
        shell.setLayout(new FillLayout()); shell.setSize(900, 600);
        try {
            final ChatHistoryPanel panel = new ChatHistoryPanel(shell,
                    display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND),
                    display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND), display.getSystemColor(SWT.COLOR_WIDGET_FOREGROUND),
                    display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND));
            shell.open();
            final ChatBubble command = panel.addBubble(ChatBubble.Kind.INFO, "Command: test", true);
            command.setCommandOutput(true); command.ensureInfoStream();
            command.appendInfoText("\u001b[32mhello\u001b[0m\n" + "x".repeat(100_000));
            RegressionTests.require(findText(command) == null, "hidden command output creates no native text widget");
            command.setInfoStatus("failed");
            panel.setCommandOutputVisible(true);
            final StyledText text = findText(command);
            RegressionTests.require(text != null && text.getText().contains("hello\n") && !text.getText().contains("\u001b"), "toggle restores sanitized preview");
            RegressionTests.require(text.getCharCount() < TerminalOutput.LIMIT + 100, "native widget stays bounded");
            RegressionTests.require(((GridData) text.getLayoutData()).heightHint == 144, "log has independent bounded viewport");
            panel.setCommandOutputVisible(false);
            RegressionTests.require(!text.getVisible() && ((GridData) text.getLayoutData()).exclude, "toggle hides output from layout");
            command.appendInfoText("more");
            disclosure(command).notifyListeners(SWT.Selection, new Event());
            RegressionTests.require(text.getVisible() && text.getText().contains("Output preview truncated"), "one detail can be opened while Logs stays off");
            disclosure(command).notifyListeners(SWT.Selection, new Event());
            final ChatBubble reasoning = panel.addBubble(ChatBubble.Kind.INFO, "Reasoning", true);
            reasoning.ensureInfoStream(); reasoning.appendInfoText("First streamed summary. "); reasoning.appendInfoText("Second summary.");
            RegressionTests.require(findText(reasoning) == null, "collapsed reasoning retains data without a native text widget");
            disclosure(reasoning).notifyListeners(SWT.Selection, new Event());
            RegressionTests.require(findText(reasoning).getText().contains("First streamed summary. Second summary."), "opening a detail restores deltas received while collapsed");
            reasoning.setInfoStreamText("Final authoritative summary");
            RegressionTests.require(findText(reasoning).getText().endsWith("Final authoritative summary"), "final content replaces streamed preview");
            disclosure(reasoning).notifyListeners(SWT.Selection, new Event());
            final String fullCommand = "Command: " + "long argument ".repeat(30);
            final ChatBubble longCommand = panel.addBubble(ChatBubble.Kind.INFO, fullCommand, true);
            longCommand.setCommandOutput(true); longCommand.setInfoStatus("failed");
            RegressionTests.require(summary(longCommand).getText().length() < 160 && summary(longCommand).getText().endsWith("failed"), "compact summary keeps failure visible");
            disclosure(longCommand).notifyListeners(SWT.Selection, new Event());
            RegressionTests.require(findText(longCommand).getText().equals(fullCommand), "detail preserves the full command");
            RegressionTests.require(summary(longCommand).getForeground().equals(panel.getErrorForeground()), "failed tool stays highlighted when collapsed");
            disclosure(longCommand).notifyListeners(SWT.Selection, new Event());
            for (int i = 0; i < 150; i++) {
                final ChatBubble entry = panel.addBubble(ChatBubble.Kind.INFO, "Command " + i, false);
                entry.setCommandOutput(true); entry.appendInfoText("result\n".repeat(100));
                RegressionTests.require(findText(entry) == null, "collapsed tool calls do not allocate output widgets");
            }
            panel.reflow(true);
            for (int i = 0; i < 20; i++) { while (display.readAndDispatch()) { } }
            panel.setCommandOutputVisible(false);
            final org.eclipse.swt.custom.ScrolledComposite scroller =
                    (org.eclipse.swt.custom.ScrolledComposite) panel.getChildren()[0];
            scroller.setOrigin(0, 0);
            scroller.getVerticalBar().notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
            panel.addBubble(ChatBubble.Kind.INFO, "new output while reading older messages", true);
            RegressionTests.require(scroller.getOrigin().y == 0, "streaming does not override user's scroll position");
            scroller.setOrigin(0, Integer.MAX_VALUE);
            scroller.getVerticalBar().notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
            panel.addBubble(ChatBubble.Kind.INFO, "following output again", true);
            RegressionTests.require(scroller.getOrigin().y > 0, "returning to bottom restores follow behavior");
            final ChatBubble answer = panel.addBubble(ChatBubble.Kind.AGENT, "**Done**\n\n```abap\nWRITE 'OK'.\n```", true);
            RegressionTests.require(findText(answer) != null, "message renderer with header and copy action");
            final ChatBubble question = panel.addBubble(ChatBubble.Kind.USER, "Check the attached CSV and PDF.", true);
            RegressionTests.require(!question.getBackground().equals(answer.getBackground()), "question and answer have distinct backgrounds");
            darkTheme(display);
            preview(display, shell, panel);
            System.out.println("PASS: native SWT collapsed details, error styling, theme colors, output bounds, scrolling and unchanged message renderer");
        } finally { shell.dispose(); display.dispose(); }
    }
    private static Link disclosure(final Composite parent) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof Link) { return (Link) child; }
            if (child instanceof Composite) { final Link found = disclosure((Composite) child); if (found != null) { return found; } }
        }
        return null;
    }
    private static Label summary(final Composite parent) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof Label) { return (Label) child; }
            if (child instanceof Composite) { final Label found = summary((Composite) child); if (found != null) { return found; } }
        }
        return null;
    }
    private static void darkTheme(final Display display) {
        final Shell shell = new Shell(display);
        final Color bg = new Color(display, 30, 30, 30), fg = new Color(display, 235, 235, 235);
        try {
            final ChatHistoryPanel dark = new ChatHistoryPanel(shell, bg, fg, bg, fg, bg, fg);
            final ChatBubble user = dark.addBubble(ChatBubble.Kind.USER, "Question", false);
            final ChatBubble error = dark.addBubble(ChatBubble.Kind.INFO, "✖ Unable to connect", false);
            RegressionTests.require(user.getBackground().getRGB().red < 80 && user.getBackground().getRGB().blue < 80, "dark theme keeps a dark user background");
            RegressionTests.require(findText(user).getForeground().getRGB().red > 200, "dark-theme message stays readable");
            RegressionTests.require(summary(error).getForeground().equals(dark.getErrorForeground()), "dark-theme error uses a theme-derived foreground");
            final Color owned = dark.getInfoBackground();
            dark.dispose();
            RegressionTests.require(owned.isDisposed() && !bg.isDisposed() && !fg.isDisposed(), "panel releases owned colors, never the supplied theme colors");
        } finally { shell.dispose(); bg.dispose(); fg.dispose(); }
    }
    /** Optional image of real native controls for visual inspection; never runs in CI by default. */
    private static void preview(final Display display, final Shell shell, final ChatHistoryPanel previous) {
        final String path = System.getenv("CODEXIDE_UI_PREVIEW");
        if (path == null || path.isBlank()) { return; }
        previous.dispose();
        final ChatHistoryPanel panel = new ChatHistoryPanel(shell,
                display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND),
                display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND), display.getSystemColor(SWT.COLOR_WIDGET_FOREGROUND),
                display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND));
        panel.addBubble(ChatBubble.Kind.USER, "Compare the attached CSV with the ABAP report. Summarize the differences.\n\nIDE context (Eclipse):\n- Workspace: /project\n- Active editor: report.abap\n", false);
        final SubmissionStatusPanel delivery = new SubmissionStatusPanel(panel.getContent(), () -> {}, () -> {});
        delivery.setQuietStyle(panel.getInfoForeground(), panel.getErrorForeground(), panel.getSmallFont());
        delivery.refresh(OutgoingSubmission.State.ACCEPTED, true); panel.addComposite(delivery, false);
        final ChatBubble tool = panel.addBubble(ChatBubble.Kind.INFO, "Tool: sap_adt · abap_object_read_file", false);
        tool.setInfoStatus("done");
        final ChatBubble command = panel.addBubble(ChatBubble.Kind.INFO, "Command: git status --short", false);
        command.setCommandOutput(true); command.setInfoStreamText(" M src/report.abap"); command.setInfoStatus("done");
        panel.addBubble(ChatBubble.Kind.AGENT, "**Comparison complete**\n\nThe report reads the contract number and amount from the attached CSV.\n\n- Two contracts match.\n- One amount differs.\n\n```abap\nWRITE: / contract, amount.\n```", false);
        final ChatBubble error = panel.addBubble(ChatBubble.Kind.INFO, "Tool: sap_adt · connection interrupted", false);
        error.setInfoStatus("failed");
        shell.layout(true, true); panel.reflow(false);
        while (display.readAndDispatch()) { }
        final org.eclipse.swt.graphics.Image image = new org.eclipse.swt.graphics.Image(display, shell.getClientArea().width, shell.getClientArea().height);
        final org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(shell);
        try {
            gc.copyArea(image, 0, 0);
            final org.eclipse.swt.graphics.ImageLoader loader = new org.eclipse.swt.graphics.ImageLoader();
            loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData() }; loader.save(path, SWT.IMAGE_PNG);
        } finally { gc.dispose(); image.dispose(); }
    }
    private static StyledText findText(final Composite parent) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof StyledText) { return (StyledText) child; }
            if (child instanceof Composite) {
                final StyledText found = findText((Composite) child);
                if (found != null) { return found; }
            }
        }
        return null;
    }
}
