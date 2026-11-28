package org.codexide;

import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseMoveListener;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Link;

/**
 * One entry of the conversation history. {@link Kind#USER} renders as a rounded, bordered
 * theme-tinted bubble inset to the right; {@link Kind#AGENT} spans the available width on the page background.
 * {@link Kind#INFO} is a compact summary with a lazily created, expandable detail area.
 *
 * <p>
 * Message text is kept as raw markdown and rendered through {@link MarkdownText}: headers,
 * bold/italic, strikethrough, inline code, fenced code blocks, lists, quotes, and links. Links open
 * the system browser on click.
 */
final class ChatBubble extends Composite {

    enum Kind {
        USER, AGENT, INFO
    }

    private static final int CORNER_RADIUS = 10;
    static final int MAX_PREVIEW_CHARS = 64 * 1024;
    private static final int MAX_FORMATTED_CHARS = 16 * 1024;
    private static final String TRUNCATED = "\n[Preview truncated; the full conversation is retained by Codex CLI.]";

    /** Streamed appends re-render at most every this many ms (the parse is quadratic otherwise). */
    private static final int RENDER_THROTTLE_MS = 100;

    private final Kind kind;
    private final ChatHistoryPanel panel;
    private final BubbleFonts fonts;
    private final StringBuilder text = new StringBuilder();
    private final StringBuilder infoStreamText = new StringBuilder();
    private Color background;
    private StyledText textWidget;
    private Label infoLabel;
    private Composite infoHeader;
    private Link detailButton;
    private boolean detailsExpanded;
    private boolean infoTruncated;
    private StyledText infoStreamWidget;
    private String infoDescription;
    private boolean commandOutput;
    private boolean infoFailed;
    private Link contextLink;
    private StyledText contextWidget;
    private String displayedContext;
    private boolean contextExpanded;
    private final TerminalOutput commandText = new TerminalOutput();
    private String infoStatus;
    /** UI thread only: a throttled {@link #renderText()} is scheduled and not yet executed. */
    private boolean renderPending;
    private boolean messageTruncated;
    private int plainRenderedLength;

    ChatBubble(final Composite parent, final ChatHistoryPanel panel, final BubbleFonts fonts, final Kind kind, final String initialText) {
        super(parent, SWT.NONE);
        this.kind = kind;
        this.panel = panel;
        this.fonts = fonts;
        if (kind == Kind.INFO) {
            buildInfo(initialText);
        } else {
            buildMessage(initialText);
        }
    }

    private void buildMessage(final String initialText) {
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = kind == Kind.USER ? 12 : 0;
        layout.marginHeight = 10;
        layout.verticalSpacing = 6;
        setLayout(layout);
        final Color page = panel.getDefaultBackground();
        background = kind == Kind.USER ? panel.getUserBackground() : page;
        final Color foreground = kind == Kind.USER ? panel.getUserForeground() : panel.getDefaultForeground();
        // The composite shares the bubble background so the StyledText sits on
        // a matching color; the paint listener carves rounded corners by painting
        // the parent background in the corner areas.
        // Opt out of the e4 CSS theme engine: it re-applies the theme colors on SWT.Skin
        // events (after widget creation), which would override setBackground with the
        // theme default.
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        setBackground(background);
        if (kind == Kind.USER) {
            addPaintListener(new PaintListener() {
                @Override
                public void paintControl(final PaintEvent event) {
                    final Rectangle area = getClientArea();
                    event.gc.setAntialias(SWT.ON);
                    // Paint the parent (page) background in the corners to create the rounded
                    // shape.
                    event.gc.setBackground(panel.getDefaultBackground());
                    event.gc.fillRectangle(area);
                    // Fill the rounded bubble with the user background color.
                    event.gc.setBackground(background);
                    event.gc.fillRoundRectangle(0, 0, area.width - 1, area.height - 1, CORNER_RADIUS, CORNER_RADIUS);
                }
            });
            addListener(SWT.Resize, new Listener() {
                @Override
                public void handleEvent(final Event event) {
                    redraw();
                }
            });
        }
        this.setBackgroundMode(SWT.INHERIT_NONE);
        final Composite header = new Composite(this, SWT.NONE);
        header.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        header.setBackground(background);
        header.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        final GridLayout headerLayout = new GridLayout(2, false);
        headerLayout.marginWidth = 0; headerLayout.marginHeight = 0;
        header.setLayout(headerLayout);
        final Label author = new Label(header, SWT.NONE);
        author.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        author.setText(kind == Kind.USER ? "You" : "Codex");
        author.setFont(fonts.bold());
        author.setBackground(background);
        author.setForeground(kind == Kind.USER ? foreground : panel.getAccentForeground());
        author.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final org.eclipse.swt.widgets.Link copy = new org.eclipse.swt.widgets.Link(header, SWT.NONE);
        copy.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        copy.setBackground(background); copy.setText("<a>Copy</a>");
        copy.addListener(SWT.Selection, event -> {
            if (text.length() == 0) { return; }
            final org.eclipse.swt.dnd.Clipboard clipboard = new org.eclipse.swt.dnd.Clipboard(getDisplay());
            try {
                clipboard.setContents(new Object[] { text.toString() + (messageTruncated ? TRUNCATED : "") },
                        new org.eclipse.swt.dnd.Transfer[] { org.eclipse.swt.dnd.TextTransfer.getInstance() });
            } finally { clipboard.dispose(); }
        });
        textWidget = new StyledText(this, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);
        textWidget.setWordWrap(true);
        textWidget.getVerticalBar().setVisible(false);
        textWidget.getHorizontalBar().setVisible(false);
        // Same opt-out for the StyledText, which the theme engine styles as well.
        textWidget.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        textWidget.setBackground(background);
        textWidget.setForeground(foreground);
        textWidget.setLineSpacing(2);
        textWidget.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        textWidget.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseDown(final MouseEvent event) {
                if (event.button != 1) {
                    return;
                }
                final String url = linkAt(event.x, event.y);
                if (url == null || url.startsWith("@")) {
                    // Links starting with "@" (e.g. mentions) are inert.
                    return;
                }
                // Prefer opening the target inside Eclipse when it is a file of the
                // current workspace (honoring a trailing ":line"); otherwise fall back
                // to the system handler. Web URLs are launched verbatim; file targets
                // drop the line-number suffix.
                if (!EclipseIDEContext.openWorkspaceFile(url)) {
                    final boolean webUrl = url.startsWith("http://") || url.startsWith("https://");
                    final String target = url.regionMatches(true, 0, "adt:", 0, 4)
                            ? EclipseIDEContext.adtNavigationTarget(url) : webUrl ? url : EclipseIDEContext.stripLineNumber(url);
                    if (target != null) { Program.launch(target); }
                }
            }
        });
        textWidget.addMouseMoveListener(new MouseMoveListener() {
            @Override
            public void mouseMove(final MouseEvent event) {
                final boolean overLink = linkAt(event.x, event.y) != null;
                textWidget.setCursor(overLink ? getDisplay().getSystemCursor(SWT.CURSOR_HAND) : null);
            }
        });
        if (initialText != null && !initialText.isEmpty()) {
            text.append(initialText, 0, Math.min(MAX_PREVIEW_CHARS, initialText.length()));
            messageTruncated = initialText.length() > MAX_PREVIEW_CHARS;
            renderText();
        }
    }

    private void buildInfo(final String description) {
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 6;
        layout.marginHeight = 2;
        layout.verticalSpacing = 3;
        setLayout(layout);
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        setBackground(panel.getInfoBackground());
        infoDescription = description == null ? "" : preview(description);
        infoHeader = new Composite(this, SWT.NONE);
        infoHeader.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        infoHeader.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final GridLayout headerLayout = new GridLayout(2, false);
        headerLayout.marginWidth = 0; headerLayout.marginHeight = 0;
        infoHeader.setLayout(headerLayout);
        detailButton = new Link(infoHeader, SWT.NONE);
        detailButton.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        detailButton.setText("<a>▸</a>");
        detailButton.setFont(fonts.small());
        detailButton.getAccessible().addAccessibleListener(new org.eclipse.swt.accessibility.AccessibleAdapter() {
            @Override public void getName(final org.eclipse.swt.accessibility.AccessibleEvent event) {
                event.result = detailsExpanded ? "Hide event details" : "Show event details";
            }
        });
        final GridData buttonData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        buttonData.widthHint = 16;
        detailButton.setLayoutData(buttonData);
        detailButton.setToolTipText("Show details");
        detailButton.addListener(SWT.Selection, event -> setDetailsExpanded(!detailsExpanded));
        infoLabel = new Label(infoHeader, SWT.WRAP);
        infoLabel.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        infoLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        infoLabel.setCursor(getDisplay().getSystemCursor(SWT.CURSOR_HAND));
        infoLabel.addListener(SWT.MouseDown, event -> {
            if (event.button == 1) { setDetailsExpanded(!detailsExpanded); }
        });
        addPaintListener(event -> {
            if (infoFailed) {
                event.gc.setBackground(panel.getErrorForeground());
                event.gc.fillRectangle(0, 0, 2, getClientArea().height);
            }
        });
        refreshInfoLabel();
    }

    /** URL of the link under the given widget coordinates, or null. */
    private String linkAt(final int x, final int y) {
        final int offset = textWidget.getOffsetAtPoint(new Point(x, y));
        if (offset < 0 || offset >= textWidget.getCharCount()) {
            return null;
        }
        final StyleRange range = textWidget.getStyleRangeAtOffset(offset);
        if (range != null && range.data instanceof String) {
            return (String) range.data;
        }
        return null;
    }

    /**
     * Re-renders the raw markdown into styled display text. Re-parsing the whole text on every
     * append keeps constructs whose syntax was split across several streamed deltas correct.
     */
    private void renderText() {
        final UserMessageDisplay display = kind == Kind.USER ? UserMessageDisplay.split(text.toString())
                : new UserMessageDisplay(text.toString(), null);
        updateContext(display.context());
        final boolean large = needsPlainPreview(display.body());
        final GridData layout = (GridData) textWidget.getLayoutData();
        final int height = large ? 300 : SWT.DEFAULT;
        if (layout.heightHint != height) {
            layout.heightHint = height;
            textWidget.setWordWrap(!large);
            textWidget.getVerticalBar().setVisible(large);
            textWidget.getHorizontalBar().setVisible(large);
        }
        if (large) {
            if (plainRenderedLength > 0 && !messageTruncated && display.body().length() >= plainRenderedLength) {
                if (display.body().length() > plainRenderedLength) {
                    textWidget.append(display.body().substring(plainRenderedLength));
                }
            } else {
                textWidget.setText(display.body() + (messageTruncated ? TRUNCATED : ""));
            }
            plainRenderedLength = display.body().length();
            return;
        }
        plainRenderedLength = 0;
        final MarkdownText parsed = MarkdownText.parse(display.body());
        textWidget.setText(parsed.displayText());
        final List<MarkdownText.Run> runs = parsed.runs();
        if (runs.isEmpty()) {
            return;
        }
        final StyleRange[] ranges = new StyleRange[runs.size()];
        for (int i = 0; i < runs.size(); i++) {
            ranges[i] = toStyleRange(runs.get(i));
        }
        textWidget.setStyleRanges(ranges);
        for (final MarkdownText.Run run : runs) {
            if ((run.style() & MarkdownText.CODE_BLOCK) != 0) {
                final int firstLine = textWidget.getLineAtOffset(run.start());
                final int lastLine = textWidget.getLineAtOffset(Math.max(run.start(), run.start() + run.length() - 1));
                textWidget.setLineBackground(firstLine, lastLine - firstLine + 1, panel.getCodeBackground());
            }
        }
    }

    private void updateContext(final String context) {
        displayedContext = context;
        if (context != null && contextLink == null) {
            contextLink = new Link(this, SWT.NONE);
            contextLink.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
            contextLink.setBackground(background);
            contextLink.setFont(fonts.small());
            contextLink.setLinkForeground(panel.getInfoForeground());
            contextLink.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            contextLink.setToolTipText("Show or hide the attached IDE metadata. Copy retains the full original message.");
            contextLink.addListener(SWT.Selection, event -> {
                contextExpanded = !contextExpanded;
                refreshContext();
                panel.reflowSoon(this, false);
            });
        }
        if (context == null) { contextExpanded = false; }
        refreshContext();
    }

    private void refreshContext() {
        if (contextLink == null) { return; }
        final boolean present = displayedContext != null;
        contextLink.setText(contextExpanded ? "<a>▾ Eclipse context</a>" : "<a>▸ Eclipse context</a>");
        contextLink.setVisible(present);
        ((GridData) contextLink.getLayoutData()).exclude = !present;
        if (present && contextExpanded && contextWidget == null) {
            contextWidget = new StyledText(this, SWT.READ_ONLY | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
            contextWidget.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
            contextWidget.setBackground(background);
            contextWidget.setForeground(panel.getDefaultForeground());
            contextWidget.setFont(fonts.small());
            final GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
            data.heightHint = 96; contextWidget.setLayoutData(data);
        }
        if (contextWidget != null) {
            contextWidget.setText(present ? displayedContext : "");
            contextWidget.setVisible(present && contextExpanded);
            ((GridData) contextWidget.getLayoutData()).exclude = !present || !contextExpanded;
        }
    }

    private StyleRange toStyleRange(final MarkdownText.Run run) {
        final StyleRange range = new StyleRange();
        range.start = run.start();
        range.length = run.length();
        final int style = run.style();
        if ((style & MarkdownText.LINK) != 0) {
            range.underline = true;
            range.underlineStyle = SWT.UNDERLINE_LINK;
            range.data = run.url();
        }
        if ((style & MarkdownText.STRIKE) != 0) {
            range.strikeout = true;
        }
        if ((style & (MarkdownText.CODE | MarkdownText.CODE_BLOCK)) != 0) {
            range.font = fonts.code();
            range.foreground = panel.getCodeForeground();
            if ((style & MarkdownText.CODE) != 0) {
                range.background = panel.getCodeBackground();
            }
        } else if (run.headerLevel() > 0) {
            range.font = fonts.header(run.headerLevel());
        } else {
            final boolean bold = (style & MarkdownText.BOLD) != 0;
            final boolean italic = (style & MarkdownText.ITALIC) != 0;
            if (bold && italic) {
                range.font = fonts.boldItalic();
            } else if (bold) {
                range.font = fonts.bold();
            } else if (italic) {
                range.font = fonts.italic();
            }
        }
        return range;
    }

    Kind kind() {
        return kind;
    }

    /** Appends streamed delta text (USER/AGENT bubbles only). */
    void appendText(final String delta) {
        if (textWidget == null || textWidget.isDisposed() || delta == null || delta.isEmpty()) {
            return;
        }
        final int remaining = MAX_PREVIEW_CHARS - text.length();
        if (messageTruncated) { return; }
        if (delta.length() > remaining) { messageTruncated = true; }
        if (remaining > 0) { text.append(delta, 0, Math.min(remaining, delta.length())); }
        scheduleRender();
    }

    /**
     * Coalesces streamed appends into at most one {@link #renderText()} per
     * {@value #RENDER_THROTTLE_MS} ms: each render re-parses the whole accumulated markdown, so
     * rendering on every delta is quadratic in the message length. The deferred render asks the
     * panel to reflow, since the bubble height may have changed by then.
     */
    private void scheduleRender() {
        if (renderPending) {
            return;
        }
        renderPending = true;
        getDisplay().timerExec(RENDER_THROTTLE_MS, new Runnable() {
            @Override
            public void run() {
                if (!renderPending) {
                    return;
                }
                renderPending = false;
                if (textWidget == null || textWidget.isDisposed()) {
                    return;
                }
                renderText();
                panel.reflowSoon(ChatBubble.this, true);
            }
        });
    }

    /** Replaces the whole text with the final accumulated value. */
    void setFinalText(final String finalText) {
        if (textWidget == null || textWidget.isDisposed() || finalText == null) {
            return;
        }
        final int length = Math.min(MAX_PREVIEW_CHARS, finalText.length());
        if (!finalText.contentEquals(text) || messageTruncated) {
            text.setLength(0);
            text.append(finalText, 0, length);
            messageTruncated = finalText.length() > length;
            plainRenderedLength = 0;
        } else if (!renderPending) {
            return;
        }
        // Supersedes any scheduled streaming render; the final text renders right away.
        renderPending = false;
        renderText();
    }

    /** Replaces the whole text of an INFO line (e.g. a live-updating plan). */
    void setInfoText(final String text) {
        if (infoLabel == null || infoLabel.isDisposed() || text == null) {
            return;
        }
        infoDescription = preview(text);
        refreshInfoLabel();
    }

    /** Appends a status suffix to an INFO line (e.g. "done"). */
    static boolean needsPlainPreview(final String value) {
        if (value.length() > MAX_FORMATTED_CHARS) { return true; }
        int column = 0;
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) == '\n') { column = 0; }
            else if (++column > 2048) { return true; }
        }
        return false;
    }

    static String preview(final String value) {
        return value.length() <= MAX_PREVIEW_CHARS ? value : value.substring(0, MAX_PREVIEW_CHARS) + TRUNCATED;
    }

    static String archivePreview(final String value) {
        final int limit = 8 * 1024;
        return value.length() <= limit ? value : value.substring(0, limit) + TRUNCATED;
    }

    String transcriptText() {
        if (kind != Kind.INFO) {
            return (kind == Kind.USER ? "You" : "Codex") + "\n" + text + (messageTruncated ? TRUNCATED : "");
        }
        final String detail = commandOutput ? commandText.text() : infoStreamText.toString();
        return infoDescription + (detail.isEmpty() ? "" : "\n" + detail);
    }

    void setInfoStatus(final String status) {
        infoStatus = status;
        refreshInfoLabel();
    }

    private void refreshInfoLabel() {
        if (infoLabel == null || infoLabel.isDisposed()) { return; }
        String description = infoDescription.replace('\r', ' ').replace('\n', ' ');
        if (commandOutput) { description = "Command"; }
        if (description.length() > 88) { description = description.substring(0, 88) + "…"; }
        infoFailed = "failed".equals(infoStatus) || infoDescription.startsWith("✖")
                || infoDescription.startsWith("Unable to") || infoDescription.startsWith("Could not")
                || infoDescription.startsWith("Connection interrupted");
        if (infoFailed && (description.startsWith("✖") || description.startsWith("×"))) { description = description.substring(1).stripLeading(); }
        final String marker = infoFailed ? "× " : "done".equals(infoStatus) ? "✓ " : "";
        infoLabel.setText(marker + description + (infoStatus == null || infoStatus.isEmpty() ? "" : " · " + infoStatus));
        infoLabel.setToolTipText(infoDescription);
        final Color bg = panel.getInfoBackground();
        final Color fg = infoFailed ? panel.getErrorForeground() : panel.getInfoForeground();
        setBackground(bg); infoHeader.setBackground(bg); infoLabel.setBackground(bg);
        detailButton.setBackground(bg); detailButton.setLinkForeground(fg); infoLabel.setForeground(fg);
        infoLabel.setFont(fonts.small());
        redraw();
        refreshDetailText();
    }

    void setCommandOutput(final boolean command) {
        if (commandOutput == command) { return; }
        commandOutput = command;
        refreshInfoLabel();
        refreshCommandOutputVisibility();
    }

    void refreshCommandOutputVisibility() {
        if (!commandOutput || isDisposed()) { return; }
        setDetailsExpanded(panel.isCommandOutputVisible());
    }

    /** Only presentation changes: opening a detail never executes or repeats a tool call. */
    private void setDetailsExpanded(final boolean expanded) {
        detailsExpanded = expanded;
        detailButton.setText(expanded ? "<a>▾</a>" : "<a>▸</a>");
        detailButton.setToolTipText(expanded ? "Hide details" : "Show details");
        if (expanded) { ensureInfoStream(); refreshDetailText(); }
        if (infoStreamWidget != null && !infoStreamWidget.isDisposed()) {
            ((GridData) infoStreamWidget.getLayoutData()).exclude = !expanded;
            infoStreamWidget.setVisible(expanded);
        }
        panel.reflowSoon(this, false);
    }

    private void refreshDetailText() {
        if (!detailsExpanded || infoStreamWidget == null || infoStreamWidget.isDisposed()) { return; }
        final String detail = commandOutput ? commandText.text() : infoStreamText.toString()
                + (infoTruncated ? "\n[Detail preview truncated at 32 KiB]" : "");
        final String value = infoDescription + (detail.isEmpty() ? "" : "\n\n" + detail);
        if (!value.equals(infoStreamWidget.getText())) { infoStreamWidget.setText(value); }
    }

    /**
     * Appends streamed delta text to an INFO bubble (reasoning, command output). A read-only
     * StyledText is lazily created below the info label on first call.
     */
    void appendInfoText(final String delta) {
        if (delta == null || delta.isEmpty()) { return; }
        if (commandOutput) {
            if (commandText.append(delta)) { refreshDetailText(); }
            return;
        }
        // Keep hidden details available, without allocating a native text widget per event.
        final int remaining = TerminalOutput.LIMIT - infoStreamText.length();
        if (remaining > 0) { infoStreamText.append(delta, 0, Math.min(remaining, delta.length())); }
        infoTruncated |= delta.length() > remaining;
        refreshDetailText();
    }

    /** Replaces the whole streamed text of an INFO bubble (e.g. a completed plan). */
    void setInfoStreamText(final String text) {
        if (text == null) { return; }
        if (commandOutput) {
            commandText.clear(); commandText.append(text);
            refreshDetailText();
            return;
        }
        if (text.contentEquals(infoStreamText)) {
            return;
        }
        infoStreamText.setLength(0);
        infoStreamText.append(text, 0, Math.min(TerminalOutput.LIMIT, text.length()));
        infoTruncated = text.length() > TerminalOutput.LIMIT;
        refreshDetailText();
    }

    /** Whether appending needs no new native stream widget (including collapsed details). */
    boolean hasInfoStream() {
        // The caller uses this to decide whether a streamed delta needs a structural reflow.
        return !detailsExpanded || infoStreamWidget != null && !infoStreamWidget.isDisposed();
    }

    /** Ensures the streaming StyledText exists only when its detail is expanded. */
    void ensureInfoStream() {
        if (!detailsExpanded) { return; }
        if (infoStreamWidget != null && !infoStreamWidget.isDisposed()) {
            return;
        }
        if (isDisposed()) {
            return;
        }
        infoStreamWidget = new StyledText(this, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL
                | (commandOutput ? SWT.H_SCROLL : SWT.WRAP));
        infoStreamWidget.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        infoStreamWidget.setBackground(panel.getInfoBackground());
        infoStreamWidget.setForeground(panel.getDefaultForeground());
        final GridData streamData = new GridData(SWT.FILL, SWT.TOP, true, false);
        streamData.heightHint = 144;
        if (commandOutput) {
            infoStreamWidget.setFont(fonts.code());
        }
        infoStreamWidget.setLayoutData(streamData);
        refreshDetailText();
        layout(true, true);
    }
}
