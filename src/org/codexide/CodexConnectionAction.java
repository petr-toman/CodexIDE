package org.codexide;

import java.util.EnumMap;
import java.util.Map;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.widgets.Display;

/** The view-toolbar equivalent of the chat's connection label and Reconnect button. */
final class CodexConnectionAction extends Action {
    static final String ID = "org.codexide.connectionStatus";
    enum Indicator { CONNECTING, READY, WORKING, WAITING, ERROR }
    record Status(Indicator indicator, String text, boolean reconnectEnabled) { }
    private static final Map<Indicator, ImageDescriptor> ICONS = new EnumMap<>(Indicator.class);
    static {
        for (final Indicator indicator : Indicator.values()) {
            ICONS.put(indicator, ConversationTabIcons.connectionDescriptor(indicator));
        }
    }
    private static final int FRAME_COUNT = 8;
    private static final int FRAME_INTERVAL_MS = 250;
    private final Display display;
    private final Runnable reconnect;
    private final Runnable animate = this::advanceFrame;
    private Status status;
    private boolean visible;
    private int frame;

    private static final class WorkingIcons {
        private static final ImageDescriptor[] FRAMES = new ImageDescriptor[FRAME_COUNT];
        static {
            for (int i = 0; i < FRAMES.length; i++) {
                FRAMES[i] = ConversationTabIcons.connectionSpinnerDescriptor(i, FRAME_COUNT);
            }
        }
    }

    CodexConnectionAction(final Display display, final Runnable reconnect) {
        super("Reconnect Codex");
        setId(ID);
        this.display = display;
        this.reconnect = reconnect;
        update(new Status(Indicator.CONNECTING, "Connecting…", false));
    }

    @Override public void run() { if (isEnabled()) { reconnect.run(); } }

    void update(final Status next) {
        if (next.equals(status)) { return; }
        final boolean indicatorChanged = status == null || status.indicator() != next.indicator();
        status = next;
        if (indicatorChanged) { updateAnimation(); }
        setEnabled(next.reconnectEnabled());
        setToolTipText("Codex CLI: " + next.text() + "\n"
                + (next.reconnectEnabled() ? "Reconnect Codex — click to restore the shared connection."
                        : "Reconnecting Codex — please wait.")
                + "\nReconnect affects all open conversations and may interrupt a running task."
                + " Messages are not resent automatically.");
    }

    void setAnimationVisible(final boolean visible) {
        if (this.visible == visible) { return; }
        this.visible = visible;
        updateAnimation();
    }

    private void updateAnimation() {
        if (display.isDisposed()) { return; }
        display.timerExec(-1, animate);
        if (visible && status.indicator() == Indicator.WORKING) {
            frame = 0;
            advanceFrame();
        } else {
            setImageDescriptor(ICONS.get(status.indicator()));
        }
    }

    private void advanceFrame() {
        if (!visible || status.indicator() != Indicator.WORKING || display.isDisposed()) { return; }
        setImageDescriptor(WorkingIcons.FRAMES[frame]);
        frame = (frame + 1) % FRAME_COUNT;
        display.timerExec(FRAME_INTERVAL_MS, animate);
    }

    Status status() { return status; }
}
