package org.codexide;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.Page;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.model.ThreadStatus;
import org.codexide.codex.model.Turn;
import org.codexide.json.JSONObject;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

/**
 * Window listing the stored Codex conversations (via {@code thread/list}),
 * most recently updated first. Clicking a conversation reads its past items
 * ({@code thread/read}), resumes it ({@code thread/resume}), and opens it in
 * a {@link CodexChatWindow}; a conversation already open is focused instead.
 * Also offers "Refresh" and "New conversation".
 *
 * <p>This is the main entry point of the UI:
 * <pre>
 *   java org.codexide.codex.ui.ConversationListWindow
 * </pre>
 */
public final class ConversationListWindow {

    private static final Logger LOGGER = Logger.getLogger(ConversationListWindow.class.getName());

    private static final int LIST_LIMIT = 100;

    private final Display display;
    private final CodexUiSession session;
    private final Shell shell;
    private final Table table;
    private final Label statusLabel;
    private final Button refreshButton;
    private final Button newConversationButton;
    private boolean connected;
    /** Registered once on connection, removed when the window closes. */
    private CodexEventListener threadEventsListener;

    public static void main(final String[] args) {
        final Display display = new Display();
        final CodexUiSession session = new CodexUiSession(display);
        final ConversationListWindow window = new ConversationListWindow(display, session);
        window.open();
        session.connectAsync(new Consumer<Exception>() {
            @Override
            public void accept(final Exception error) {
                display.asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        window.onConnected(error);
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

    public ConversationListWindow(final Display display, final CodexUiSession session) {
        this.display = display;
        this.session = session;

        shell = new Shell(display);
        shell.setText("Codex Conversations");
        shell.setSize(760, 520);
        shell.setLayout(new GridLayout(1, false));
        shell.addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                if (threadEventsListener != null && session.client() != null) {
                    session.client().removeListener(threadEventsListener);
                    threadEventsListener = null;
                }
            }
        });

        final Composite toolbar = new Composite(shell, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        toolbar.setLayout(new GridLayout(3, false));

        statusLabel = new Label(toolbar, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Connecting to codex app-server");

        refreshButton = new Button(toolbar, SWT.PUSH);
        refreshButton.setText("Refresh");
        refreshButton.setEnabled(false);
        refreshButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                refresh();
            }
        });

        newConversationButton = new Button(toolbar, SWT.PUSH);
        newConversationButton.setText("New conversation");
        newConversationButton.setEnabled(false);
        newConversationButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                openNewConversation();
            }
        });

        table = new Table(shell, SWT.SINGLE | SWT.FULL_SELECTION | SWT.BORDER);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table.setHeaderVisible(true);
        table.setLinesVisible(true);

        final TableColumn nameColumn = new TableColumn(table, SWT.LEFT);
        nameColumn.setText("Conversation");
        nameColumn.setWidth(440);
        final TableColumn updatedColumn = new TableColumn(table, SWT.LEFT);
        updatedColumn.setText("Last activity");
        updatedColumn.setWidth(140);
        final TableColumn createdColumn = new TableColumn(table, SWT.LEFT);
        createdColumn.setText("Created");
        createdColumn.setWidth(140);
        final TableColumn statusColumn = new TableColumn(table, SWT.LEFT);
        statusColumn.setText("Status");
        statusColumn.setWidth(80);

        table.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (event.item instanceof TableItem) {
                    final Object data = event.item.getData();
                    if (data instanceof CodexThread) {
                        openConversation((CodexThread) data);
                    }
                }
            }
        });
    }

    public void open() {
        shell.open();
    }

    /** Called on the UI thread once the shared session finished connecting. */
    public void onConnected(final Exception error) {
        if (shell.isDisposed()) {
            return;
        }
        if (error != null) {
            statusLabel.setText("Connection error: " + error.getMessage());
            return;
        }
        connected = true;
        refreshButton.setEnabled(true);
        newConversationButton.setEnabled(true);
        if (threadEventsListener == null) {
            threadEventsListener = new CodexEventListener() {
                @Override
                public void onThreadStatusChanged(final String threadId, final ThreadStatus status) {
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            updateThreadStatus(threadId, status);
                        }
                    });
                }
            };
            session.client().addListener(threadEventsListener);
        }
        refresh();
    }

    private void refresh() {
        if (!connected) {
            return;
        }
        setStatus("Loading conversations");
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject filters = new JSONObject();
                    filters.put("limit", LIST_LIMIT);
                    final Page<CodexThread> page = session.client().threads().list(filters);
                    final List<CodexThread> threads = new ArrayList<CodexThread>(page.data());
                    threads.sort(new Comparator<CodexThread>() {
                        @Override
                        public int compare(final CodexThread a, final CodexThread b) {
                            return Long.compare(ConversationLabels.sortKey(b), ConversationLabels.sortKey(a));
                        }
                    });
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            fillTable(threads);
                            setStatus(threads.size() + " conversation(s)");
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.SEVERE, "Unable to load the conversation list", ex);
                    setStatus("Error: " + ex.getMessage());
                }
            }
        });
    }

    /** UI thread only. */
    private void fillTable(final List<CodexThread> threads) {
        table.setRedraw(false);
        table.removeAll();
        for (final CodexThread thread : threads) {
            final TableItem item = new TableItem(table, SWT.NONE);
            item.setText(0, ConversationLabels.threadLabel(thread));
            item.setText(1, ConversationLabels.formatEpoch(thread.updatedAt()));
            item.setText(2, ConversationLabels.formatEpoch(thread.createdAt()));
            item.setText(3, statusLabel(thread.status()));
            item.setData(thread);
        }
        table.setRedraw(true);
    }

    /**
     * Opens the clicked conversation: focuses its window if already open,
     * otherwise reads its history, resumes the thread and opens a chat window.
     */
    private void openConversation(final CodexThread thread) {
        if (thread == null || thread.id() == null) {
            return;
        }
        final ChatPeer existing = session.chatFor(thread.id());
        if (existing != null) {
            existing.focus();
            return;
        }
        setStatus("Opening the conversation");
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final CodexThread full = session.client().threads().read(thread.id(), true);
                    final List<ThreadItem> items = collectItems(full);
                    final CodexThread resumed = session.client().threads().resume(thread.id(), null);
                    final CodexThread target = resumed != null ? resumed : full;
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            final CodexChatWindow window =
                                    new CodexChatWindow(display, session, target, items);
                            window.open();
                            setStatus("Ready");
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.SEVERE, "Unable to open the conversation", ex);
                    setStatus("Error opening: " + ex.getMessage());
                }
            }
        });
    }

    private static List<ThreadItem> collectItems(final CodexThread thread) {
        final List<ThreadItem> items = new ArrayList<ThreadItem>();
        if (thread == null) {
            return items;
        }
        for (final Turn turn : thread.turns()) {
            if (turn != null) {
                items.addAll(turn.items());
            }
        }
        return items;
    }

    private void openNewConversation() {
        final CodexChatWindow window = new CodexChatWindow(display, session, null, null);
        window.open();
        final ThreadStartParams params = new ThreadStartParams()
                .sandbox(ThreadStartParams.SANDBOX_DANGER_FULL_ACCESS);
        window.startNewThread(params);
    }

    /** UI thread only: updates the status column of the row matching the given thread id. */
    private void updateThreadStatus(final String threadId, final ThreadStatus status) {
        if (threadId == null || table.isDisposed()) {
            return;
        }
        for (int i = 0; i < table.getItemCount(); i++) {
            final TableItem item = table.getItem(i);
            final Object data = item.getData();
            if (data instanceof CodexThread) {
                final CodexThread thread = (CodexThread) data;
                if (threadId.equals(thread.id())) {
                    item.setText(3, statusLabel(status));
                    break;
                }
            }
        }
    }

    private static String statusLabel(final ThreadStatus status) {
        if (status == null) {
            return "";
        }
        final String type = status.type();
        if (type == null) {
            return "";
        }
        if ("idle".equals(type)) {
            return "Idle";
        }
        if ("active".equals(type)) {
            return "Active";
        }
        if ("systemError".equals(type)) {
            return "Error";
        }
        return "";
    }

    private void asyncExec(final Runnable runnable) {
        if (display.isDisposed()) {
            return;
        }
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                if (!shell.isDisposed()) {
                    runnable.run();
                }
            }
        });
    }

    private void setStatus(final String status) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                statusLabel.setText(status);
            }
        });
    }
}
