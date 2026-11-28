package org.codexide;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.custom.StyledText;

/**
 * Scrollable conversation history: a vertical stack of {@link ChatBubble} entries inside a
 * {@link ScrolledComposite}. Bubbles wrap to the panel width and the view auto-scrolls to the
 * newest entry.
 *
 * <p>
 * The panel shares host-supplied theme colors and owns the derived tints used by its bubbles.
 * Only those derived colors and its fonts are disposed with the panel.
 */
final class ChatHistoryPanel extends Composite {

    private final ScrolledComposite scroller;
    private final Composite content;
    private final BubbleFonts fonts;

    private final Color defaultBackground;
    private final Color defaultForeground;
    private final Color userBackground;
    private final Color userForeground;
    private final Color codeBackground;
    private final Color codeForeground;
    private final List<Color> ownedColors = new ArrayList<>();
    private final Color accentForeground;
    private final Color infoBackground;
    private final Color infoForeground;
    private final Color errorBackground;
    private final Color errorForeground;

    /** Coalesced reflows requested by streamed appends run at most every this many ms. */
    private static final int REFLOW_THROTTLE_MS = 100;
    /** UI thread only: bubbles whose content grew since the last reflow. */
    private final List<Control> pendingReflowBubbles = new ArrayList<Control>();
    /** UI thread only: the pending coalesced reflow must be a full layout. */
    private boolean pendingReflowFull;
    /** UI thread only: the pending coalesced reflow must scroll to the bottom. */
    private boolean pendingReflowScroll;
    /** UI thread only: a coalesced reflow is scheduled and not yet executed. */
    private boolean reflowScheduled;
    private boolean showCommandOutput;
    private boolean followOutput = true;
    private Composite welcome;
    private Link olderLink;
    private List<String> olderTranscript;
    private Runnable loadOlder;
    private Label welcomeTitle;
    private Label welcomeDescription;

    void setModeHelp(final String title, final String description) {
        if (welcome == null) {
            welcome = new Composite(content, SWT.NONE);
            welcome.setBackground(defaultBackground);
            welcome.setBackgroundMode(SWT.INHERIT_FORCE);
            final GridLayout layout = new GridLayout(1, false);
            layout.marginWidth = 20; layout.marginHeight = 48; layout.verticalSpacing = 20;
            welcome.setLayout(layout);
            welcome.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, true));
            welcomeTitle = new Label(welcome, SWT.WRAP | SWT.CENTER);
            welcomeTitle.setFont(fonts.header(2));
            welcomeTitle.setForeground(accentForeground);
            welcomeTitle.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            welcomeDescription = new Label(welcome, SWT.WRAP | SWT.CENTER);
            welcomeDescription.setForeground(defaultForeground);
            welcomeDescription.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            final Label boundary = new Label(welcome, SWT.WRAP | SWT.CENTER);
            boundary.setText(ChatModeHelp.BOUNDARY);
            boundary.setForeground(infoForeground);
            boundary.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        }
        welcomeTitle.setText(title);
        welcomeDescription.setText(description);
        reflow(false);
    }

    void showOlderTranscript(final List<String> entries, final Runnable load) {
        if (olderLink == null && entries.isEmpty() && load == null) { return; }
        olderTranscript = entries;
        loadOlder = load;
        if (olderLink == null) {
            olderLink = new Link(content, SWT.NONE);
            olderLink.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            olderLink.moveAbove(null);
            olderLink.addListener(SWT.Selection, event -> {
                if ("browse".equals(event.text)) { openOlderTranscript(); }
                else if (loadOlder != null) { loadOlder.run(); }
            });
        }
        final String browse = entries.isEmpty() ? "" : "<a href=\"browse\">Browse earlier messages</a> (" + entries.size() + ")";
        final String more = load == null ? "" : "<a href=\"load\">Load older turns</a>";
        final String label = browse + (!browse.isEmpty() && !more.isEmpty() ? "   " : "") + more;
        olderLink.setText(label);
        olderLink.setVisible(!label.isEmpty());
        ((GridData) olderLink.getLayoutData()).exclude = label.isEmpty();
        reflowSoon(null, false);
    }

    private void openOlderTranscript() {
        final Shell dialog = new Shell(getShell(), SWT.DIALOG_TRIM | SWT.RESIZE);
        dialog.setText("Earlier conversation messages");
        dialog.setLayout(new GridLayout(3, false));
        final StyledText page = new StyledText(dialog, SWT.READ_ONLY | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        page.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 3, 1));
        final Button older = new Button(dialog, SWT.PUSH);
        older.setText("Older");
        final Button newer = new Button(dialog, SWT.PUSH);
        newer.setText("Newer");
        final Label range = new Label(dialog, SWT.NONE);
        range.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final int pageSize = 12;
        final List<String> snapshot = List.copyOf(olderTranscript);
        final int count = snapshot.size();
        final int[] end = { count };
        final Runnable refresh = () -> {
            final int start = Math.max(0, end[0] - pageSize);
            page.setText(String.join("\n\n────────────────\n\n", snapshot.subList(start, end[0])));
            range.setText((start + 1) + "–" + end[0] + " of " + count);
            older.setEnabled(start > 0);
            newer.setEnabled(end[0] < count);
        };
        older.addListener(SWT.Selection, event -> { end[0] -= pageSize; refresh.run(); });
        newer.addListener(SWT.Selection, event -> { end[0] = Math.min(count, end[0] + pageSize); refresh.run(); });
        refresh.run();
        dialog.setSize(800, 600);
        dialog.open();
    }

    private void updateWelcome() {
        if (welcome == null || welcome.isDisposed()) { return; }
        final boolean empty = java.util.Arrays.stream(content.getChildren()).allMatch(c -> c == welcome);
        welcome.setVisible(empty);
        ((GridData) welcome.getLayoutData()).exclude = !empty;
    }

    /**
     * @param defaultBackground page background behind agent messages (white in a light theme)
     * @param defaultForeground default text color, used for agent messages (black in a light theme)
     * @param userBackground legacy bubble color (the current tint is derived from the page)
     * @param userForeground legacy bubble color (current message text uses the page foreground)
     * @param codeBackground background behind inline/fenced code (white in a light theme)
     * @param codeForeground text color of inline/fenced code (black in a light theme)
     */
    ChatHistoryPanel(final Composite parent, final Color defaultBackground, final Color defaultForeground, final Color userBackground, final Color userForeground, final Color codeBackground,
            final Color codeForeground) {
        super(parent, SWT.NONE);
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        this.defaultBackground = defaultBackground;
        this.defaultForeground = defaultForeground;
        // Tint the supplied theme colors rather than hard-coding a light palette. Keep text
        // close to the page foreground so the same distinction remains readable in dark themes.
        final Color selection = getDisplay().getSystemColor(SWT.COLOR_LIST_SELECTION);
        this.userBackground = blend(defaultBackground, selection, 9);
        this.userForeground = defaultForeground;
        this.codeBackground = blend(codeBackground, codeForeground, 5);
        this.codeForeground = codeForeground;
        accentForeground = blend(defaultForeground, selection, 35);
        infoBackground = blend(defaultBackground, defaultForeground, 2);
        infoForeground = blend(defaultForeground, defaultBackground, 35);
        errorBackground = blend(defaultBackground, getDisplay().getSystemColor(SWT.COLOR_RED), 7);
        errorForeground = blend(defaultForeground, getDisplay().getSystemColor(SWT.COLOR_RED), 45);
        setLayout(new FillLayout());

        fonts = new BubbleFonts(getDisplay(), getFont());
        addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                fonts.dispose();
                for (final Color color : ownedColors) { color.dispose(); }
            }
        });

        scroller = new ScrolledComposite(this, SWT.V_SCROLL | SWT.BORDER);
        scroller.setExpandHorizontal(true);
        scroller.setExpandVertical(true);

        content = new Composite(scroller, SWT.NONE);
        content.setBackground(defaultBackground);
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 12;
        layout.marginHeight = 12;
        layout.verticalSpacing = 6;
        content.setLayout(layout);
        scroller.setContent(content);
        scroller.getVerticalBar().addListener(SWT.Selection, event -> {
            final org.eclipse.swt.widgets.ScrollBar bar = scroller.getVerticalBar();
            followOutput = bar.getSelection() + bar.getThumb() >= bar.getMaximum() - 24;
        });

        scroller.addControlListener(new ControlAdapter() {
            @Override
            public void controlResized(final ControlEvent event) {
                reflow(false);
            }
        });
    }

    /**
     * Adds a bubble at the bottom of the history and scrolls to it.
     * 
     * @param reflow
     */
    ChatBubble addBubble(final ChatBubble.Kind kind, final String initialText, boolean reflow) {
        final ChatBubble bubble = new ChatBubble(content, this, fonts, kind, initialText);
        bubble.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        if (kind != ChatBubble.Kind.INFO) { ((GridData) bubble.getLayoutData()).verticalIndent = 8; }
        if (kind == ChatBubble.Kind.USER) { ((GridData) bubble.getLayoutData()).horizontalIndent = userIndent(scroller.getClientArea().width); }
        updateWelcome();
        if (reflow)
            reflow(true);
        return bubble;
    }

    /**
     * Adds an arbitrary composite at the bottom of the history and scrolls to it.
     * Used for inline panels like {@link UserInputPanel}.
     */
    Composite addComposite(final Composite child, final boolean reflow) {
        child.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        updateWelcome();
        if (reflow) {
            reflow(true);
        }
        return child;
    }

    boolean isCommandOutputVisible() { return showCommandOutput; }

    void setCommandOutputVisible(final boolean visible) {
        showCommandOutput = visible;
        for (final Control control : content.getChildren()) {
            if (control instanceof ChatBubble) { ((ChatBubble) control).refreshCommandOutputVisibility(); }
        }
        reflow(false);
    }

    /** Returns the inner content composite where bubbles are added. */
    Composite getContent() {
        return content;
    }

    public Color getDefaultBackground() {
        return defaultBackground;
    }

    public Color getDefaultForeground() {
        return defaultForeground;
    }

    public Color getUserBackground() {
        return userBackground;
    }

    public Color getUserForeground() {
        return userForeground;
    }

    public Color getCodeBackground() {
        return codeBackground;
    }

    public Color getCodeForeground() {
        return codeForeground;
    }

    Color getAccentForeground() { return accentForeground; }
    Color getInfoBackground() { return infoBackground; }
    Color getInfoForeground() { return infoForeground; }
    Color getErrorBackground() { return errorBackground; }
    Color getErrorForeground() { return errorForeground; }
    org.eclipse.swt.graphics.Font getSmallFont() { return fonts.small(); }

    private Color blend(final Color base, final Color tint, final int percent) {
        final RGB a = base.getRGB(), b = tint.getRGB();
        final Color color = new Color(getDisplay(),
                (a.red * (100 - percent) + b.red * percent) / 100,
                (a.green * (100 - percent) + b.green * percent) / 100,
                (a.blue * (100 - percent) + b.blue * percent) / 100);
        ownedColors.add(color);
        return color;
    }

    /**
     * Recomputes the content height for the current width (so wrapping text reflows) and optionally
     * scrolls to the bottom. This full layout also absorbs any pending coalesced reflow.
     */
    void reflow(final boolean scrollToBottom) {
        updateWelcome();
        final boolean scroll = scrollToBottom || pendingReflowScroll;
        reflowScheduled = false;
        pendingReflowFull = false;
        pendingReflowScroll = false;
        pendingReflowBubbles.clear();
        final int width = scroller.getClientArea().width;
        updateUserIndents(width);
        content.layout(true, true);
        scroller.setMinSize(content.computeSize(width, SWT.DEFAULT));
        if (scroll && followOutput) {
            scroller.setOrigin(0, Math.max(0, content.getSize().y));
        }
    }

    /** Fade the inset out in narrow docks; cap it so a wide conversation stays comfortable. */
    private void updateUserIndents(final int width) {
        final int indent = userIndent(width);
        for (final Control child : content.getChildren()) {
            if (child instanceof ChatBubble bubble && bubble.kind() == ChatBubble.Kind.USER
                    && child.getLayoutData() instanceof GridData data && data.horizontalIndent != indent) {
                data.horizontalIndent = indent;
            }
        }
    }

    private int userIndent(final int width) {
        final int available = Math.max(0, width - 2 * ((GridLayout) content.getLayout()).marginWidth);
        return Math.min(120, Math.max(0, (available - 240) / 5));
    }

    /**
     * Schedules a coalesced reflow, run at most every {@value #REFLOW_THROTTLE_MS} ms: a full
     * {@link #reflow} on every streamed append lays out and re-measures every bubble of the
     * history, which makes long conversations slow down the stream. When {@code bubble} is
     * non-null, only that bubble's cached size is flushed and the other entries keep theirs;
     * structural changes (bubble added or removed) must pass {@code null} to force a full layout.
     */
    void reflowSoon(final Control bubble, final boolean scrollToBottom) {
        if (bubble == null) {
            pendingReflowFull = true;
        } else if (!pendingReflowBubbles.contains(bubble)) {
            pendingReflowBubbles.add(bubble);
        }
        pendingReflowScroll |= scrollToBottom;
        if (reflowScheduled) {
            return;
        }
        reflowScheduled = true;
        getDisplay().timerExec(REFLOW_THROTTLE_MS, new Runnable() {
            @Override
            public void run() {
                if (!reflowScheduled) {
                    return;
                }
                reflowScheduled = false;
                runPendingReflow();
            }
        });
    }

    /** UI thread only: applies the state accumulated by {@link #reflowSoon}. */
    private void runPendingReflow() {
        if (isDisposed() || content.isDisposed()) {
            return;
        }
        final boolean full = pendingReflowFull;
        final boolean scroll = pendingReflowScroll;
        final List<Control> changed = new ArrayList<Control>(pendingReflowBubbles);
        pendingReflowFull = false;
        pendingReflowScroll = false;
        pendingReflowBubbles.clear();
        if (full) {
            reflow(scroll);
            return;
        }
        changed.removeIf(Control::isDisposed);
        if (changed.isEmpty()) {
            return;
        }
        final int width = scroller.getClientArea().width;
        content.layout(changed.toArray(new Control[0]));
        scroller.setMinSize(content.computeSize(width, SWT.DEFAULT, false));
        if (scroll && followOutput) {
            scroller.setOrigin(0, Math.max(0, content.getSize().y));
        }
    }
}
