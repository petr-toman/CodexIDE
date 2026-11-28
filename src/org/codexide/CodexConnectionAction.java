package org.codexide;

import java.util.EnumMap;
import java.util.Map;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.resource.ImageDescriptor;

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
    private final Runnable reconnect;
    private Status status;

    CodexConnectionAction(final Runnable reconnect) {
        super("Reconnect Codex");
        setId(ID);
        this.reconnect = reconnect;
        update(new Status(Indicator.CONNECTING, "Connecting…", false));
    }

    @Override public void run() { if (isEnabled()) { reconnect.run(); } }

    void update(final Status next) {
        if (next.equals(status)) { return; }
        status = next;
        setImageDescriptor(ICONS.get(next.indicator()));
        setEnabled(next.reconnectEnabled());
        setToolTipText("Codex CLI: " + next.text() + "\n"
                + (next.reconnectEnabled() ? "Reconnect Codex — click to restore the shared connection."
                        : "Reconnecting Codex — please wait.")
                + "\nReconnect affects all open conversations and may interrupt a running task."
                + " Messages are not resent automatically.");
    }

    Status status() { return status; }
}
