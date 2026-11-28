package org.codexide;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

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
            RegressionTests.require(text != null && text.getText().startsWith("hello\n"), "toggle restores sanitized preview");
            RegressionTests.require(text.getCharCount() < TerminalOutput.LIMIT + 100, "native widget stays bounded");
            RegressionTests.require(((GridData) text.getLayoutData()).heightHint == 144, "log has independent bounded viewport");
            panel.setCommandOutputVisible(false);
            RegressionTests.require(!text.getVisible() && ((GridData) text.getLayoutData()).exclude, "toggle hides output from layout");
            command.appendInfoText("more");
            panel.setCommandOutputVisible(true);
            for (int i = 0; i < 150; i++) {
                final ChatBubble entry = panel.addBubble(ChatBubble.Kind.INFO, "Command " + i, false);
                entry.setCommandOutput(true); entry.appendInfoText("result\n".repeat(100));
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
            System.out.println("PASS: native SWT command output toggle, ANSI cleanup, bounded output and message renderer");
        } finally { shell.dispose(); display.dispose(); }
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
