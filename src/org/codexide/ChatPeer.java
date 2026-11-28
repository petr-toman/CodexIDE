package org.codexide;

import org.codexide.codex.event.ApprovalDecision;
import org.codexide.json.JSONObject;
import org.eclipse.swt.widgets.Shell;

/**
 * One open chat surface (a standalone {@link CodexChatWindow} shell or an
 * embedded {@link CodexChatComposite}, e.g. inside an Eclipse view) registered
 * on the shared {@link CodexUiSession} under its thread id. Used to route
 * approval requests to the right conversation and to focus an already-open
 * conversation instead of opening it twice.
 */
public interface ChatPeer {

    /** Whether command/file-change approvals should be accepted automatically. */
    boolean isAutoApprove();

    default boolean isAutoApprove(final String turnId) { return false; }

    /** Whether a turn is currently running on this conversation. Callable from any thread. */
    boolean isTurnInProgress();

    /**
     * Re-binds this conversation to a freshly spawned app-server process after a
     * {@link CodexUiSession#restart(java.util.function.Consumer)}: the surface re-attaches its
     * event listener to the new client and resumes its thread. Callable from any thread;
     * implementations marshal to their UI thread.
     */
    void onSessionRestarted();

    /** EOF or crash, including while no RPC is pending. Any thread. */
    void onSessionDisconnected();

    /** A prompt is waiting for a user decision. Any thread, paired calls. */
    void onWaitingForUser(boolean waiting);

    /** Optional account/voice capabilities finished loading. Any thread. */
    default void onCapabilitiesLoaded() { }

    /** Adds a discreet info line to the conversation. Callable from any thread. */
    void postInfo(String message);

    /** Brings this conversation to the front. Callable from any thread. */
    void focus();

    /**
     * Shell used to parent approval dialogs. UI thread only; may return null
     * when the surface is disposed.
     */
    Shell approvalShell();

    /**
     * A pending inline approval shown in the conversation. {@link #await()} blocks the
     * calling (worker) thread until the user decides; {@link #resolveElsewhere()} unblocks
     * it when the request was answered on another surface (any thread).
     */
    interface ApprovalPrompt {

        /** Blocks until decided, then removes the inline panel. Worker thread only. */
        ApprovalDecision await();

        /** Unblocks {@link #await()} because the request was answered elsewhere. */
        void resolveElsewhere();

        /** Whether the request was answered elsewhere while pending. */
        boolean isResolvedElsewhere();
    }

    /**
     * Shows an approval request inline in the conversation with Accept / Decline buttons.
     * Callable from a worker thread. Returns null when the surface is disposed (the caller
     * should fall back to another prompt mechanism).
     *
     * @param title   short question ("Approve the command?")
     * @param message full description of the request
     * @return the pending prompt, or null when the surface cannot show it
     */
    ApprovalPrompt promptApproval(String title, String message);

    /**
     * Prompts the user to answer one or more questions from the agent
     * ({@code item/tool/requestUserInput}). Blocks the calling (worker) thread
     * until the user submits answers. Returns a {@code JSONObject} matching the
     * {@code ToolRequestUserInputResponse} schema, or an empty object if the
     * surface is disposed or the user cancels.
     *
     * @param params the raw request params containing {@code questions}
     * @return the answers object
     */
    JSONObject promptUserInput(JSONObject params);
}
