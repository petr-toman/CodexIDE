package org.codexide;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.*;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.*;

/** Native rich message body. Stable blocks keep their widgets and selection while streaming. */
final class MessageContent extends Composite {
    private final BubbleFonts fonts;
    private final ChatHistoryPanel panel;
    private final List<Part> parts = new ArrayList<>();

    MessageContent(final Composite parent, final BubbleFonts fonts, final ChatHistoryPanel panel) {
        super(parent, SWT.NONE);
        this.fonts = fonts; this.panel = panel;
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        setBackground(parent.getBackground()); setForeground(parent.getForeground());
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0; layout.marginHeight = 0; layout.verticalSpacing = 12;
        setLayout(layout);
    }

    void setMarkdown(final String markdown) {
        final List<MessageBlocks.Block> blocks = MessageBlocks.parse(markdown);
        for (int i = 0; i < blocks.size(); i++) {
            final MessageBlocks.Block block = blocks.get(i);
            if (i < parts.size() && parts.get(i).kind != block.kind()) { removeFrom(i); }
            if (i == parts.size()) { parts.add(new Part(block.kind())); }
            parts.get(i).update(block);
        }
        removeFrom(blocks.size());
        layout(true, true);
    }

    private void removeFrom(final int start) {
        while (parts.size() > start) { parts.remove(parts.size()-1).root.dispose(); }
    }

    private final class Part {
        final MessageBlocks.Kind kind;
        final Composite root;
        StyledText text;
        Label language;
        Table table;
        List<List<String>> tableRows = List.of();
        MessageBlocks.Block last;

        Part(final MessageBlocks.Kind kind) {
            this.kind = kind;
            root = new Composite(MessageContent.this, kind == MessageBlocks.Kind.TEXT ? SWT.NONE : SWT.BORDER);
            root.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
            root.setBackground(kind == MessageBlocks.Kind.TEXT ? getBackground() : panel.getUserBackground());
            root.setForeground(getForeground());
            final GridData rootData = new GridData(SWT.FILL, SWT.TOP, true, false);
            rootData.widthHint = 1;
            root.setLayoutData(rootData);
            final GridLayout layout = new GridLayout(1, false);
            layout.marginWidth = kind == MessageBlocks.Kind.TEXT ? 0 : 8;
            layout.marginHeight = kind == MessageBlocks.Kind.TEXT ? 0 : 6;
            layout.verticalSpacing = 6; root.setLayout(layout);
            if (kind != MessageBlocks.Kind.TEXT) {
                final Composite header = new Composite(root, SWT.NONE);
                header.setBackground(root.getBackground());
                header.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
                final GridLayout headerLayout = new GridLayout(2, false);
                headerLayout.marginWidth = 0; headerLayout.marginHeight = 0; header.setLayout(headerLayout);
                language = new Label(header, SWT.NONE);
                language.setBackground(root.getBackground()); language.setForeground(getForeground());
                language.setFont(fonts.bold());
                language.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
                final Link copy = new Link(header, SWT.NONE);
                copy.setBackground(root.getBackground()); copy.setText("<a>Copy</a>");
                copy.setToolTipText(kind == MessageBlocks.Kind.CODE ? "Copy code" : "Copy table as tab-separated text");
                copy.addListener(SWT.Selection, event -> {
                    if (last == null) { return; }
                    copyText(kind == MessageBlocks.Kind.CODE ? last.text() : tableText(last));
                });
            }
            if (kind == MessageBlocks.Kind.TABLE) {
                table = new Table(root, SWT.VIRTUAL | SWT.FULL_SELECTION | SWT.H_SCROLL | SWT.V_SCROLL);
                table.setHeaderVisible(true); table.setLinesVisible(true);
                table.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
                table.setBackground(panel.getDefaultBackground()); table.setForeground(panel.getDefaultForeground());
                table.addListener(SWT.SetData, event -> {
                    final TableItem item = (TableItem) event.item;
                    final int row = table.indexOf(item) + 1;
                    if (row < tableRows.size()) { item.setText(tableRows.get(row).stream().map(MessageContent::plain).toArray(String[]::new)); }
                });
            } else {
                text = new StyledText(root, SWT.READ_ONLY | (kind == MessageBlocks.Kind.CODE ? SWT.MULTI | SWT.H_SCROLL | SWT.V_SCROLL : SWT.WRAP));
                text.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
                text.setBackground(root.getBackground()); text.setForeground(getForeground());
                final GridData textData = new GridData(SWT.FILL, SWT.TOP, true, false);
                textData.widthHint = 1; text.setLayoutData(textData);
                text.setLineSpacing(kind == MessageBlocks.Kind.CODE ? 2 : 4);
                if (kind == MessageBlocks.Kind.CODE) { text.setFont(fonts.code()); }
                else { installLinks(text); }
            }
        }

        void update(final MessageBlocks.Block block) {
            if (block.equals(last)) { return; }
            if (kind == MessageBlocks.Kind.TEXT) {
                final MarkdownText parsed = MarkdownText.parse(block.text());
                text.setText(parsed.displayText());
                text.setStyleRanges(parsed.runs().stream().map(MessageContent.this::style).toArray(StyleRange[]::new));
            } else if (kind == MessageBlocks.Kind.CODE) {
                language.setText(block.language()); text.setText(block.text());
                ((GridData) text.getLayoutData()).heightHint = Math.max(text.getLineHeight()+8,
                        Math.min(320, text.getLineCount() * (text.getLineHeight()+2) + 8));
            } else {
                language.setText("Table");
                final int count = block.rows().get(0).size();
                if (table.getColumnCount() != count) {
                    for (final TableColumn column : table.getColumns()) { column.dispose(); }
                    for (int i = 0; i < count; i++) { new TableColumn(table, SWT.LEFT); }
                }
                tableRows = block.rows();
                table.setItemCount(tableRows.size() - 1);
                table.clearAll();
                for (int c = 0; c < count; c++) {
                    final TableColumn column = table.getColumn(c);
                    column.setText(plain(block.rows().get(0).get(c)));
                    column.setAlignment(block.alignments().get(c) == 1 ? SWT.RIGHT : block.alignments().get(c) == 0 ? SWT.CENTER : SWT.LEFT);
                }
                final org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(table);
                try {
                    for (int c = 0; c < count; c++) {
                        int width = gc.textExtent(plain(tableRows.get(0).get(c))).x;
                        for (int r = 1; r < Math.min(30, tableRows.size()); r++) {
                            width = Math.max(width, gc.textExtent(plain(tableRows.get(r).get(c))).x);
                        }
                        table.getColumn(c).setWidth(Math.max(90, Math.min(300, width+24)));
                    }
                } finally { gc.dispose(); }
                final GridData data = (GridData) table.getLayoutData(); data.widthHint = 1;
                data.heightHint = table.getHeaderHeight() + Math.min(8, table.getItemCount()) * table.getItemHeight() + table.getHorizontalBar().getSize().y + 4;
            }
            last = block;
        }
    }

    private static String plain(final String value) { return MarkdownText.parse(value).displayText(); }
    private static String tableText(final MessageBlocks.Block block) {
        return String.join("\n", block.rows().stream().map(row -> String.join("\t", row.stream().map(MessageContent::plain).toList())).toList());
    }
    static void copyText(final String value) {
        if (value == null || value.isEmpty()) { return; }
        final Clipboard clipboard = new Clipboard(Display.getCurrent());
        try { clipboard.setContents(new Object[] { value }, new Transfer[] { TextTransfer.getInstance() }); }
        finally { clipboard.dispose(); }
    }

    private void installLinks(final StyledText widget) {
        widget.addListener(SWT.MouseDown, event -> {
            if (event.button != 1) { return; }
            final String url = linkAt(widget, event.x, event.y);
            if (url == null || url.startsWith("@")) { return; }
            if (!EclipseIDEContext.openWorkspaceFile(url)) {
                Program.launch(url.startsWith("http://") || url.startsWith("https://") ? url : EclipseIDEContext.stripLineNumber(url));
            }
        });
        widget.addListener(SWT.MouseMove, event -> widget.setCursor(linkAt(widget, event.x, event.y) == null
                ? null : getDisplay().getSystemCursor(SWT.CURSOR_HAND)));
    }
    private static String linkAt(final StyledText widget, final int x, final int y) {
        final int offset = widget.getOffsetAtPoint(new Point(x, y));
        if (offset < 0 || offset >= widget.getCharCount()) { return null; }
        final StyleRange range = widget.getStyleRangeAtOffset(offset);
        return range != null && range.data instanceof String ? (String) range.data : null;
    }
    private StyleRange style(final MarkdownText.Run run) {
        final StyleRange range = new StyleRange(); range.start = run.start(); range.length = run.length();
        final int style = run.style();
        if ((style & MarkdownText.LINK) != 0) { range.underline = true; range.underlineStyle = SWT.UNDERLINE_LINK; range.data = run.url(); }
        if ((style & MarkdownText.STRIKE) != 0) { range.strikeout = true; }
        if ((style & MarkdownText.CODE) != 0) { range.font = fonts.code(); range.background = panel.getUserBackground(); }
        else if (run.headerLevel() > 0) { range.font = fonts.header(run.headerLevel()); }
        else {
            final boolean bold = (style & MarkdownText.BOLD) != 0, italic = (style & MarkdownText.ITALIC) != 0;
            range.font = bold && italic ? fonts.boldItalic() : bold ? fonts.bold() : italic ? fonts.italic() : null;
        }
        return range;
    }
}
