package org.codexide;

import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;

/** Verify native geometry, detail controls and clipboard behavior rather than just layout hints. */
public final class MessageLayoutUiTests {
    private static Object field(Object target,String name) throws Exception { final Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target); }
    private static void check(boolean ok,String message){RegressionTests.require(ok,message);}
    private static void pump(Display display,BooleanSupplier done) throws Exception {
        final long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        do {while(display.readAndDispatch()){} if(done.getAsBoolean())return;Thread.sleep(5);}while(System.nanoTime()<end);
        throw new AssertionError("Native layout completed");
    }
    public static void main(String[] args) throws Exception {
        final Display display=new Display(); final Shell shell=new Shell(display);shell.setLayout(new FillLayout());shell.setSize(900,700);
        try {
            final ChatHistoryPanel panel=new ChatHistoryPanel(shell,
                display.getSystemColor(SWT.COLOR_LIST_BACKGROUND),display.getSystemColor(SWT.COLOR_LIST_FOREGROUND),
                display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND),display.getSystemColor(SWT.COLOR_WIDGET_FOREGROUND),
                display.getSystemColor(SWT.COLOR_LIST_BACKGROUND),display.getSystemColor(SWT.COLOR_LIST_FOREGROUND));
            final String raw="Please inspect this **ABAP report**. " + "A long readable question. ".repeat(15)
                + "\n\nIDE context (Eclipse):\n- Workspace: /project with spaces\n- Active editor: report.abap\n";
            final ChatBubble user=panel.addBubble(ChatBubble.Kind.USER,raw,false);
            final SubmissionStatusPanel delivery=new SubmissionStatusPanel(panel.getContent(),()->{},()->{});
            delivery.setQuietStyle(panel.getInfoForeground(),panel.getErrorForeground(),panel.getSmallFont());
            panel.addComposite(delivery,false); delivery.refresh(OutgoingSubmission.State.ACCEPTED,true);
            check(delivery.status.getAlignment()==SWT.RIGHT && delivery.status.getForeground().equals(panel.getInfoForeground()),"accepted delivery is a quiet right-aligned footer");
            delivery.refresh(OutgoingSubmission.State.UNKNOWN,true);
            check(delivery.status.getAlignment()==SWT.LEFT && delivery.check.getVisible() && delivery.edit.getVisible()
                    && delivery.status.getForeground().equals(panel.getErrorForeground()),"uncertain delivery retains prominent recovery controls");
            delivery.refresh(OutgoingSubmission.State.ACCEPTED,true);
            final ChatBubble first=panel.addBubble(ChatBubble.Kind.INFO,"Command: /bin/zsh -lc 'very long command with arguments'",false);first.setCommandOutput(true);first.setInfoStatus("done");
            final ChatBubble failed=panel.addBubble(ChatBubble.Kind.INFO,"Command: an unsuccessful search",false);failed.setCommandOutput(true);failed.setInfoStatus("failed");
            final ChatBubble answer=panel.addBubble(ChatBubble.Kind.AGENT,"**Answer**\n\nThe report reads contracts.\n\n```abap\nWRITE 'OK'.\n```",false);
            shell.open();shell.layout(true,true);panel.reflow(false);pump(display,()->user.getSize().x>0);
            geometry(user,answer);
            check(user.getSize().x<answer.getSize().x*.95 && user.getSize().x>answer.getSize().x*.75,"wide questions occupy about 85% while answers keep full width");
            final StyledText body=(StyledText)field(user,"textWidget");
            check(body.getText().contains("ABAP report") && !body.getText().contains("Workspace:"),"the question stays prominent and IDE metadata is folded");
            check(body.getStyleRanges().length>0,"question Markdown rendering is retained");
            final Link context=(Link)field(user,"contextLink");
            check(context.getVisible() && field(user,"contextWidget")==null,"metadata starts collapsed without an allocated text widget");
            final int count=panel.getContent().getChildren().length;
            context.notifyListeners(SWT.Selection,new Event());panel.reflow(false);
            final StyledText metadata=(StyledText)field(user,"contextWidget");
            check(metadata.getVisible() && metadata.getText().contains("/project with spaces"),"metadata can be inspected inside the same message");
            context.notifyListeners(SWT.Selection,new Event());panel.reflow(false);
            check(!metadata.getVisible() && panel.getContent().getChildren().length==count,"folding never creates or combines transcript entries");
            Link copy=null;
            for(Control c:user.getChildren())if(c instanceof Composite header)for(Control child:header.getChildren())if(child instanceof Link link && link.getText().contains("Copy"))copy=link;
            check(copy!=null,"original Copy control remains available");copy.notifyListeners(SWT.Selection,new Event());
            final Clipboard clipboard=new Clipboard(display);
            try {check(raw.equals(clipboard.getContents(TextTransfer.getInstance())),"Copy retains the complete exact original message and metadata");}finally{clipboard.dispose();}
            final Label summary=(Label)field(first,"infoLabel"), error=(Label)field(failed,"infoLabel");
            check(summary.getText().equals("✓ Command · done") && summary.getToolTipText().contains("very long command"),"technical summary stays short while tooltip retains the command");
            check(error.getText().contains("failed") && error.getForeground().equals(panel.getErrorForeground()),"errors remain identifiable by text, symbol and foreground");
            check(failed.getBackground().equals(first.getBackground()) && error.getFont().getFontData()[0].getStyle()==SWT.NORMAL,"failed tools use a quiet background without bold full-width red bands");
            check(failed.getBounds().y-first.getBounds().y-first.getBounds().height < answer.getBounds().y-failed.getBounds().y-failed.getBounds().height,"technical events have smaller gaps than messages");
            ((Link)field(first,"detailButton")).notifyListeners(SWT.Selection,new Event());panel.reflow(false);
            check(((StyledText)field(first,"infoStreamWidget")).getText().contains("very long command"),"the full command survives expansion");
            first.appendInfoText("full command output");
            check(((StyledText)field(first,"infoStreamWidget")).getText().contains("full command output"),"streamed output remains available in the individual detail");
            shell.setSize(320,700);shell.layout(true,true);panel.reflow(false);pump(display,()->panel.getSize().x<350);panel.reflow(false);
            geometry(user,answer);
            check(user.getSize().x>answer.getSize().x*.9,"a narrow dock reduces the question inset");
            check(body.getSize().x>180,"narrow question remains readable");
            final var scroller=(org.eclipse.swt.custom.ScrolledComposite)panel.getChildren()[0];
            check(scroller.getMinWidth()<=scroller.getClientArea().width,"indent does not introduce horizontal overflow");
            user.setFinalText("A replacement without IDE metadata.");panel.reflow(false);
            check(!context.getVisible() && body.getText().equals("A replacement without IDE metadata."),"authoritative replacement cannot leave stale folded context behind");
            final String tableMarkdown = "**Results**\n\n| File | Description |\n| --- | ---: |\n"
                    + "| JPG | " + "A long cell wraps without clipping. ".repeat(18)
                    + " [manual](https://example.test) |\n\nAfter the table.";
            final ChatBubble tableAnswer = panel.addBubble(ChatBubble.Kind.AGENT, "", false);
            tableAnswer.appendText(tableMarkdown);
            check(((java.util.List<?>) field(tableAnswer, "tableSections")).isEmpty(), "streaming allocates no table widgets");
            tableAnswer.setFinalText(tableMarkdown);
            panel.reflow(false);
            final var tableSections = (java.util.List<?>) field(tableAnswer, "tableSections");
            check(tableSections.size() == 2, "a table and its following paragraph render in one bubble");
            final Composite grid = (Composite) tableSections.get(0);
            final StyledText headerCell = (StyledText) grid.getChildren()[0];
            final StyledText leftCell = (StyledText) grid.getChildren()[2];
            final StyledText longCell = (StyledText) grid.getChildren()[3];
            check(headerCell.getText().equals("File") && headerCell.getStyleRanges().length > 0, "the table header is bold");
            check(longCell.getAlignment() == SWT.RIGHT && longCell.getText().endsWith("manual")
                    && java.util.Arrays.stream(longCell.getStyleRanges()).anyMatch(
                        range -> "https://example.test".equals(range.data)), "table alignment and link formatting survive");
            final int narrowHeight = longCell.getSize().y;
            check(narrowHeight > 100 && leftCell.getSize().y == narrowHeight
                    && longCell.getBounds().x + longCell.getSize().x <= grid.getSize().x,
                    "long cells wrap in a narrow dock and determine the row height");
            shell.setSize(900, 700); shell.layout(true, true); panel.reflow(false);
            check(longCell.getSize().y < narrowHeight && longCell.getSize().x > 160,
                    "wider conversation reflows the same table widgets");
            check(((StyledText) tableSections.get(1)).getText().contains("After the table."),
                    "the message following the table is still visible");
            check(scroller.getMinWidth() <= scroller.getClientArea().width, "a table adds no horizontal overflow");
            for (Control c : ((Composite) tableAnswer.getChildren()[0]).getChildren()) {
                if (c instanceof Link link && link.getText().contains("Copy")) {
                    link.notifyListeners(SWT.Selection, new Event());
                }
            }
            final Clipboard tableClipboard = new Clipboard(display);
            try {
                check(tableMarkdown.equals(tableClipboard.getContents(TextTransfer.getInstance())), "Copy preserves the raw table Markdown");
            } finally { tableClipboard.dispose(); }
            tableAnswer.setFinalText("Updated without a table");
            panel.reflow(false);
            check(grid.isDisposed() && tableSections.isEmpty(), "replacing a final response disposes its table widgets");
            System.out.println("PASS: native Markdown table layout, long cells, resize, and original Markdown copy");
            System.out.println("PASS: native right-inset questions, left-aligned answers, narrow resizing, subdued individual events, full details and exact-copy metadata folding");
        }finally{shell.dispose();display.dispose();}
    }
    private static void geometry(ChatBubble user,ChatBubble answer) throws Exception {
        check(user.getBounds().x>answer.getBounds().x,"question begins to the right of the answer");
        check(Math.abs(user.getBounds().x+user.getBounds().width-answer.getBounds().x-answer.getBounds().width)<=1,"questions share the right edge with full-width answers");
        check(((StyledText)field(answer,"textWidget")).getBounds().x==0,"answer text starts at the left edge rather than inside bubble padding");
    }
}
