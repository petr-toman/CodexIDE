package org.codexide;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.*;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

/** Native rich rendering, clipboard, streaming reuse and composer sizing without a paid model. */
public final class PresentationUiTests {
    static <T> List<T> find(final Composite parent, final Class<T> type) {
        final List<T> result = new ArrayList<>();
        for (final Control child : parent.getChildren()) {
            if (type.isInstance(child)) { result.add(type.cast(child)); }
            if (child instanceof Composite) { result.addAll(find((Composite) child, type)); }
        }
        return result;
    }
    public static void main(final String[] args) {
        final Display display = new Display(); final Shell shell = new Shell(display);
        shell.setText("CodexIDE 1.5 · UI verification"); shell.setSize(700, 900); shell.setLayout(new GridLayout());
        final Label status = new Label(shell, SWT.NONE); status.setText("Connected · Idle");
        final ChatHistoryPanel history = new ChatHistoryPanel(shell,
                display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND),
                display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND), display.getSystemColor(SWT.COLOR_WIDGET_FOREGROUND),
                display.getSystemColor(SWT.COLOR_LIST_BACKGROUND), display.getSystemColor(SWT.COLOR_LIST_FOREGROUND));
        history.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        final List<String> attachments = new ArrayList<>(List.of("/tmp/ZETIK011.abap", "/tmp/screen.png"));
        final ChatComposer composer = new ChatComposer(shell, paths -> {}, () -> shell.layout(true, true));
        composer.setLayoutData(new GridData(SWT.FILL, SWT.BOTTOM, true, false));
        final Image paperclip = ChatComposer.paperclip(display);
        try {
            final ToolBar attach = new ToolBar(composer.footer, SWT.FLAT);
            final ToolItem clip = new ToolItem(attach, SWT.PUSH); clip.setImage(paperclip); clip.setToolTipText("Attach files or images");
            final ToolBar models = new ToolBar(composer.footer, SWT.FLAT); models.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false));
            final ToolItem model = new ToolItem(models, SWT.DROP_DOWN);
            composer.setModelLabel(model, "GPT-6.2 Sol · medium");
            final ToolBar more = new ToolBar(composer.footer, SWT.FLAT); new ToolItem(more, SWT.PUSH).setText("⋯");
            final Button send = new Button(composer.footer, SWT.PUSH); send.setText("Send");
            final ToolBar permissions = new ToolBar(composer.permissions, SWT.FLAT);
            new ToolItem(permissions, SWT.DROP_DOWN).setText("Access: Code");
            new ToolItem(permissions, SWT.DROP_DOWN).setText("Approval: Ask");
            composer.setAttachments(attachments, path -> { attachments.remove(path); composer.setAttachments(attachments, p -> {}); });
            RegressionTests.require(find(composer, Button.class).size() == 3, "one removable chip per attachment plus Send");
            find(composer, Button.class).get(0).notifyListeners(SWT.Selection, new Event());
            RegressionTests.require(attachments.equals(List.of("/tmp/screen.png")), "removing one attachment preserves the other");
            composer.setAttachments(List.of(), p -> {});
            RegressionTests.require(find(composer, Button.class).size() == 1, "empty attachment band releases its controls");
            final int shortHeight = composer.computeSize(420, SWT.DEFAULT).y;
            composer.input.setText("line\n".repeat(20));
            final int tallHeight = composer.computeSize(420, SWT.DEFAULT).y;
            composer.input.setText("line\n".repeat(100));
            RegressionTests.require(tallHeight > shortHeight && composer.computeSize(420, SWT.DEFAULT).y == tallHeight, "input grows to a bounded height");
            composer.input.setText("Explain this report and suggest a safe change.");
            composer.setAttachments(attachments, p -> {});
            final ChatBubble user = history.addBubble(ChatBubble.Kind.USER, "Explain ZETIK011 and show a short ABAP example.", false);
            user.setAttachments(List.of("/tmp/ZETIK011.abap"));
            RegressionTests.require(find(user, Label.class).stream().anyMatch(l -> l.getText().contains("ZETIK011.abap")), "sent attachment names remain visible independently of message copy");
            final String answer = "## Report overview\n\nReads SIPO records and presents an **ALV overview**.\n\n"
                    + "| Object | Purpose |\n| --- | --- |\n| ZETIK011 | Payment overview |\n| ZETINKDR | Source records |\n\n"
                    + "```abap\nSELECT * FROM zetinkdr\n  INTO TABLE @DATA(records).\n```\n\nReady";
            final ChatBubble bubble = history.addBubble(ChatBubble.Kind.AGENT, answer, true);
            shell.open(); shell.layout(true, true); history.reflow(true);
            final Table table = find(bubble, Table.class).get(0);
            RegressionTests.require(table.getColumnCount() == 2 && table.getItemCount() == 2 && table.getHeaderVisible(), "real native markdown table");
            RegressionTests.require((table.getStyle() & SWT.VIRTUAL) != 0, "table rows are created on demand");
            final StyledText code = find(bubble, StyledText.class).stream().filter(t -> t.getText().startsWith("SELECT")).findFirst().orElseThrow();
            code.setSelection(0, 6);
            bubble.setFinalText(answer + " to continue.");
            RegressionTests.require(find(bubble, Table.class).get(0) == table && !code.isDisposed() && "SELECT".equals(code.getSelectionText()), "streaming after completed blocks preserves their widgets and selection");
            final Link copyCode = find(bubble, Link.class).stream().filter(l -> "Copy code".equals(l.getToolTipText())).findFirst().orElseThrow();
            copyCode.notifyListeners(SWT.Selection, new Event());
            final Clipboard clipboard = new Clipboard(display);
            try { RegressionTests.require("SELECT * FROM zetinkdr\n  INTO TABLE @DATA(records).\n".equals(clipboard.getContents(TextTransfer.getInstance())), "copy code excludes language/header and preserves whitespace"); }
            finally { clipboard.dispose(); }
            final Link copyTable = find(bubble, Link.class).stream().filter(l -> "Copy table as tab-separated text".equals(l.getToolTipText())).findFirst().orElseThrow();
            copyTable.notifyListeners(SWT.Selection, new Event());
            final Clipboard tableClipboard = new Clipboard(display);
            try { RegressionTests.require("Object\tPurpose\nZETIK011\tPayment overview\nZETINKDR\tSource records".equals(tableClipboard.getContents(TextTransfer.getInstance())), "table copies complete tab-separated values"); }
            finally { tableClipboard.dispose(); }
            for (final int width : new int[] { 700, 420, 320 }) {
                shell.setSize(width, 900); shell.layout(true, true); history.reflow(true);
                RegressionTests.require(send.getBounds().x + send.getBounds().width <= composer.footer.getClientArea().width, "Send stays visible at width " + width);
                RegressionTests.require(code.getSize().x <= bubble.getClientArea().width, "long code scrolls inside its card");
            }
            final ToolItem audio = new ToolItem(attach, SWT.PUSH); audio.setText("Mic");
            composer.refreshFooter();
            RegressionTests.require(send.getBounds().x + send.getBounds().width <= composer.footer.getClientArea().width, "optional audio controls preserve Send in a narrow dock");
            audio.dispose(); composer.refreshFooter();
            shell.setSize(700, 900); shell.layout(true, true); history.reflow(true);
            final ChatBubble longAnswer = history.addBubble(ChatBubble.Kind.AGENT,
                    "```text\n" + "long source line that can scroll horizontally ".repeat(30) + "\nline\n".repeat(100) + "```", true);
            final StyledText longCode = find(longAnswer, StyledText.class).get(0);
            RegressionTests.require(((GridData) longCode.getLayoutData()).heightHint <= 320 && longCode.getHorizontalBar() != null, "long code has a bounded independent viewport");
            longAnswer.dispose(); history.reflow(true);
            while (display.readAndDispatch()) { }
            if (args.length > 0) {
                final Image image = new Image(display, shell.getClientArea().width, shell.getClientArea().height);
                final GC gc = new GC(shell);
                try { gc.copyArea(image, 0, 0); final ImageLoader loader = new ImageLoader(); loader.data = new ImageData[] { image.getImageData() }; loader.save(args[0], SWT.IMAGE_PNG); }
                finally { gc.dispose(); image.dispose(); }
            }
            System.out.println("PASS: native composer chips, bounded input, code/table cards, clipboard and stable streaming blocks");
        } finally { shell.dispose(); paperclip.dispose(); display.dispose(); }
    }
}
