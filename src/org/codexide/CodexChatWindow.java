package org.codexide;

import java.util.List;
import java.util.function.Consumer;

import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

/**
 * Standalone SWT shell hosting a {@link CodexChatComposite} for one Codex conversation. A window
 * opens either on a fresh thread ({@link #startNewThread()}) or on a resumed one with its past
 * items (see {@link ConversationListWindow}).
 *
 * <p>
 * Running this class directly opens a single new conversation. Requires the {@code codex} CLI on
 * the PATH (or the {@code CODEX_EXECUTABLE} environment variable).
 */
public final class CodexChatWindow {

    private final Shell shell;
    private final CodexChatComposite chat;

    public static void main(final String[] args) {
        final Display display = new Display();
        final CodexUiSession session = new CodexUiSession(display);
        final CodexChatWindow window = new CodexChatWindow(display, session, null, null);
        window.open();
        session.connectAsync(new Consumer<Exception>() {
            @Override
            public void accept(final Exception error) {
                display.asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        if (window.shell.isDisposed()) {
                            return;
                        }
                        if (error != null) {
                            window.chat.postInfo("✖ Unable to start the Codex client: " + error);
                        } else {
                            window.startNewThread();
                        }
                    }
                });
            }
        });
        while (!display.isDisposed() && display.getShells().length > 0) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        session.close();
        display.dispose();
    }

    /**
     * @param thread resumed thread to bind to, or null for a fresh conversation (call
     *        {@link #startNewThread()} once the session is connected)
     * @param historyItems past items to render immediately (may be null)
     */
    public CodexChatWindow(final Display display, final CodexUiSession session, final CodexThread thread, final List<ThreadItem> historyItems) {
        shell = new Shell(display);
        shell.setText(windowTitle(thread));
        shell.setSize(720, 640);
        shell.setLayout(new FillLayout());

        chat = new CodexChatComposite(shell, session);
        chat.setFocusHandler(new Runnable() {
            @Override
            public void run() {
                shell.setMinimized(false);
                shell.forceActive();
            }
        });

        if (thread != null) {
            chat.bindThread(thread, historyItems);
        }
    }

    private static String windowTitle(final CodexThread thread) {
        if (thread == null) {
            return "Codex Chat";
        }
        final String label = ConversationLabels.threadLabel(thread);
        if (label == null || label.isEmpty()) {
            return "Codex Chat";
        }
        return "Codex Chat, " + (label.length() > 60 ? label.substring(0, 57) + "…" : label);
    }

    public void open() {
        shell.open();
    }

    /**
     * Starts a fresh thread on the connected session and enables input. Callable from the UI thread
     * once the session is connected.
     */
    public void startNewThread() {
        chat.startNewThread();
    }

    /**
     * Starts a fresh thread with the given parameters. Callable from the UI thread
     * once the session is connected.
     */
    public void startNewThread(final ThreadStartParams params) {
        chat.startNewThread(params, null, null);
    }

    /** Brings this window to the front. Callable from any thread. */
    public void focus() {
        chat.focus();
    }
}
