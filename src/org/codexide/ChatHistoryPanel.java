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
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;

/**
 * Scrollable conversation history: a vertical stack of {@link ChatBubble} entries inside a
 * {@link ScrolledComposite}. Bubbles wrap to the panel width and the view auto-scrolls to the
 * newest entry.
 *
 * <p>
 * The panel holds the six theme colors used by every {@link ChatBubble} it creates (see the
 * constructor parameters). Bubbles read these back through the panel reference they are handed. The
 * colors are supplied by the host and are expected to be shared/theme colors (e.g. SWT system
 * colors mapped onto the active Eclipse theme); the panel does not own or dispose them.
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

    /**
     * @param defaultBackground page background behind agent messages (white in a light theme)
     * @param defaultForeground default text color, used for agent messages (black in a light theme)
     * @param userBackground background of user bubbles (light gray in a light theme)
     * @param userForeground text color inside user bubbles (black in a light theme)
     * @param codeBackground background behind inline/fenced code (white in a light theme)
     * @param codeForeground text color of inline/fenced code (black in a light theme)
     */
    ChatHistoryPanel(final Composite parent, final Color defaultBackground, final Color defaultForeground, final Color userBackground, final Color userForeground, final Color codeBackground,
            final Color codeForeground) {
        super(parent, SWT.NONE);
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        this.defaultBackground = defaultBackground;
        this.defaultForeground = defaultForeground;
        this.userBackground = userBackground;
        this.userForeground = userForeground;
        this.codeBackground = codeBackground;
        this.codeForeground = codeForeground;
        setLayout(new FillLayout());

        fonts = new BubbleFonts(getDisplay(), getFont());
        addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                fonts.dispose();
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
        layout.verticalSpacing = 12;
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

    /**
     * Recomputes the content height for the current width (so wrapping text reflows) and optionally
     * scrolls to the bottom. This full layout also absorbs any pending coalesced reflow.
     */
    void reflow(final boolean scrollToBottom) {
        final boolean scroll = scrollToBottom || pendingReflowScroll;
        reflowScheduled = false;
        pendingReflowFull = false;
        pendingReflowScroll = false;
        pendingReflowBubbles.clear();
        final int width = scroller.getClientArea().width;
        content.layout(true, true);
        scroller.setMinSize(content.computeSize(width, SWT.DEFAULT));
        if (scroll && followOutput) {
            scroller.setOrigin(0, Math.max(0, content.getSize().y));
        }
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
