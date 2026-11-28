package org.codexide;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;

/**
 * One entry of the conversation history. {@link Kind#USER} renders as a rounded, bordered
 * light-gray bubble; {@link Kind#AGENT} renders flat on the page background (white, no border).
 * {@link Kind#INFO} is a single discreet gray line used for tool calls, command executions,
 * reasoning, plans, and other non-message {@code ThreadItem} types.
 *
 * <p>
 * Message text is kept as raw markdown. {@link MessageContent} renders prose, native code cards
 * and tables, reusing completed blocks during streaming. Links prefer workspace editors.
 */
final class ChatBubble extends Composite {

    enum Kind {
        USER, AGENT, INFO
    }

    private static final int CORNER_RADIUS = 10;

    /** Coalesce streamed updates; completed document blocks retain their widgets. */
    private static final int RENDER_THROTTLE_MS = 160;

    private final Kind kind;
    private final ChatHistoryPanel panel;
    private final BubbleFonts fonts;
    private final StringBuilder text = new StringBuilder();
    private final StringBuilder infoStreamText = new StringBuilder();
    private Color background;
    private MessageContent messageContent;
    private Label attachmentSummary;
    private Label infoLabel;
    private StyledText infoStreamWidget;
    private String infoDescription;
    private boolean commandOutput;
    private final TerminalOutput commandText = new TerminalOutput();
    private String infoStatus;
    /** UI thread only: a throttled {@link #renderText()} is scheduled and not yet executed. */
    private boolean renderPending;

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
        layout.marginWidth = 12;
        layout.marginHeight = 10;
        layout.verticalSpacing = 8;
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
        header.setBackground(background);
        header.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        final GridLayout headerLayout = new GridLayout(2, false);
        headerLayout.marginWidth = 0; headerLayout.marginHeight = 0;
        header.setLayout(headerLayout);
        final Label author = new Label(header, SWT.NONE);
        author.setText(kind == Kind.USER ? "You" : "Codex");
        author.setFont(fonts.bold());
        author.setBackground(background); author.setForeground(foreground);
        author.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final org.eclipse.swt.widgets.Link copy = new org.eclipse.swt.widgets.Link(header, SWT.NONE);
        copy.setBackground(background); copy.setText("<a>Copy</a>");
        copy.addListener(SWT.Selection, event -> {
            if (text.length() == 0) { return; }
            final org.eclipse.swt.dnd.Clipboard clipboard = new org.eclipse.swt.dnd.Clipboard(getDisplay());
            try {
                clipboard.setContents(new Object[] { text.toString() },
                        new org.eclipse.swt.dnd.Transfer[] { org.eclipse.swt.dnd.TextTransfer.getInstance() });
            } finally { clipboard.dispose(); }
        });
        messageContent = new MessageContent(this, fonts, panel);
        messageContent.setForeground(foreground);
        messageContent.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        if (initialText != null && !initialText.isEmpty()) {
            text.append(initialText);
            renderText();
        }
    }

    private void buildInfo(final String description) {
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 8;
        layout.marginHeight = 2;
        setLayout(layout);
        infoDescription = description == null ? "" : description;
        infoLabel = new Label(this, SWT.WRAP);
        infoLabel.setText(infoDescription);
        infoLabel.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        infoLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    /** Reuse completed document blocks; update only blocks whose content changed. */
    private void renderText() {
        messageContent.setMarkdown(text.toString());
    }

    Kind kind() {
        return kind;
    }

    /** Display sent file names separately from the message text and its Copy action. */
    void setAttachments(final java.util.List<String> paths) {
        if (kind != Kind.USER || paths == null || paths.isEmpty()) { return; }
        if (attachmentSummary == null) {
            attachmentSummary = new Label(this, SWT.WRAP);
            attachmentSummary.setBackground(background);
            attachmentSummary.setForeground(panel.getUserForeground());
            final GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
            data.widthHint = 200; attachmentSummary.setLayoutData(data);
        }
        attachmentSummary.setText("Attachments: " + String.join(" · ", paths.stream().map(path -> new java.io.File(path).getName()).toList()));
        attachmentSummary.setToolTipText(String.join("\n", paths));
        panel.reflowSoon(this, false);
    }

    /** Appends streamed delta text (USER/AGENT bubbles only). */
    void appendText(final String delta) {
        if (messageContent == null || messageContent.isDisposed() || delta == null || delta.isEmpty()) {
            return;
        }
        text.append(delta);
        scheduleRender();
    }

    /**
     * Coalesces streamed appends into at most one {@link #renderText()} per
     * {@value #RENDER_THROTTLE_MS} ms: each render splits the accumulated markdown into blocks, so
     * rendering on every delta would still be costly. Unchanged blocks are reused. The deferred render asks the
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
                if (messageContent == null || messageContent.isDisposed()) {
                    return;
                }
                renderText();
                panel.reflowSoon(ChatBubble.this, true);
            }
        });
    }

    /** Replaces the whole text with the final accumulated value. */
    void setFinalText(final String finalText) {
        if (messageContent == null || messageContent.isDisposed() || finalText == null) {
            return;
        }
        if (!finalText.contentEquals(text)) {
            text.setLength(0);
            text.append(finalText);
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
        infoDescription = text;
        refreshInfoLabel();
    }

    /** Appends a status suffix to an INFO line (e.g. "done"). */
    void setInfoStatus(final String status) {
        infoStatus = status;
        refreshInfoLabel();
    }

    private void refreshInfoLabel() {
        if (infoLabel == null || infoLabel.isDisposed()) { return; }
        final String description = commandOutput && infoDescription.length() > 140
                ? infoDescription.substring(0, 140) + "…" : infoDescription;
        infoLabel.setText(description + (infoStatus == null || infoStatus.isEmpty() ? "" : " · " + infoStatus));
        infoLabel.setToolTipText(infoDescription);
        infoLabel.setForeground(getDisplay().getSystemColor("failed".equals(infoStatus) ? SWT.COLOR_DARK_RED : SWT.COLOR_DARK_GRAY));
    }

    void setCommandOutput(final boolean command) {
        commandOutput = command;
        refreshInfoLabel();
        refreshCommandOutputVisibility();
    }

    void refreshCommandOutputVisibility() {
        if (!commandOutput || isDisposed()) { return; }
        final boolean visible = panel.isCommandOutputVisible();
        if (visible && infoStreamWidget == null && !commandText.text().isEmpty()) { ensureInfoStream(); }
        if (infoStreamWidget != null && !infoStreamWidget.isDisposed()) {
            ((GridData) infoStreamWidget.getLayoutData()).exclude = !visible;
            infoStreamWidget.setVisible(visible);
            if (visible) { infoStreamWidget.setText(commandText.text()); }
        }
    }

    /**
     * Appends streamed delta text to an INFO bubble (reasoning, command output). A read-only
     * StyledText is lazily created below the info label on first call.
     */
    void appendInfoText(final String delta) {
        if (delta == null || delta.isEmpty()) { return; }
        if (commandOutput) {
            if (commandText.append(delta) && panel.isCommandOutputVisible()) {
                ensureInfoStream();
                infoStreamWidget.setText(commandText.text());
            }
            return;
        }
        if (infoStreamWidget == null || infoStreamWidget.isDisposed()) { return; }
        infoStreamText.append(delta);
        infoStreamWidget.append(delta);
    }

    /** Replaces the whole streamed text of an INFO bubble (e.g. a completed plan). */
    void setInfoStreamText(final String text) {
        if (text == null) { return; }
        if (commandOutput) {
            commandText.clear(); commandText.append(text);
            refreshCommandOutputVisibility();
            return;
        }
        if (infoStreamWidget == null || infoStreamWidget.isDisposed()) { return; }
        if (text.contentEquals(infoStreamText)) {
            return;
        }
        infoStreamText.setLength(0);
        infoStreamText.append(text);
        infoStreamWidget.setText(text);
    }

    /** Returns whether this INFO bubble has a streaming text area initialized. */
    boolean hasInfoStream() {
        return commandOutput || infoStreamWidget != null && !infoStreamWidget.isDisposed();
    }

    /** Ensures the streaming StyledText exists (created lazily on first delta). */
    void ensureInfoStream() {
        if (commandOutput && !panel.isCommandOutputVisible()) { return; }
        if (infoStreamWidget != null && !infoStreamWidget.isDisposed()) {
            return;
        }
        if (isDisposed()) {
            return;
        }
        infoStreamWidget = new StyledText(this, commandOutput
                ? SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL : SWT.WRAP | SWT.READ_ONLY);
        infoStreamWidget.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        infoStreamWidget.setBackground(getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));
        infoStreamWidget.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        final GridData streamData = new GridData(SWT.FILL, SWT.TOP, true, false);
        if (commandOutput) {
            streamData.heightHint = 144;
            infoStreamWidget.setFont(fonts.code());
        }
        infoStreamWidget.setLayoutData(streamData);
        layout(true, true);
    }
}
