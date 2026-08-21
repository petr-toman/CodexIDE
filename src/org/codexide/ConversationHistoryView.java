package org.codexide;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.Page;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStatus;
import org.codexide.codex.model.Turn;
import org.codexide.json.JSONObject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IToolBarManager;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MenuAdapter;
import org.eclipse.swt.events.MenuEvent;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.part.ViewPart;

/**
 * Workbench view listing the stored Codex conversations ({@code thread/list}), most recently
 * updated first. Double-clicking a conversation reads its past items ({@code thread/read}), resumes
 * it ({@code thread/resume}) and opens it in a {@link ConversationView} tab; a conversation already
 * open is focused instead.
 *
 * <p>
 * The search field queries the server ({@code searchTerm}) so it covers the whole history, not only
 * the loaded page; "Load more" pages through the rest with the server {@code cursor}. Account
 * settings (status, quotas, login/logout) live in the Eclipse preferences
 * ({@link AccountPreferencePage}). The context menu offers "Rename", "Archive " (= archive),
 * "Restore" .
 */
public final class ConversationHistoryView extends ViewPart {

    public static final String ID = "org.codexide.historyView";

    private static final int LIST_LIMIT = 100;
    private static final int SEARCH_DEBOUNCE_MS = 300;

    private Table table;
    private Label statusLabel;
    /** Code-rendered view tab icon; owned by this view and disposed with it. */
    private Image titleImage;

    private Text searchField;
    private Button showArchivedCheck;
    private boolean connected;
    private Link loadMoreLink;
    private Runnable searchDebounce;
    /** UI thread only: server cursor for the next page of the main (non-archived) list. */
    private String nextCursor;
    /** UI thread only: full list currently shown, newest first. */
    private final List<CodexThread> allThreads = new ArrayList<CodexThread>();
    /** UI thread only: ids of the listed threads that are archived. */
    private final Set<String> archivedIds = new HashSet<String>();

    /** True when the view is restored from a previous session (keep the user's placement). */
    private boolean restored;

    /**
     * The single thread-events listener of this view; re-registered (never duplicated) when
     * {@link #connect()} runs again, removed on dispose.
     */
    private CodexEventListener threadEventsListener;

    @Override
    public void init(final IViewSite site, final IMemento memento) throws PartInitException {
        super.init(site, memento);
        restored = memento != null;
    }

    @Override
    public void saveState(final IMemento memento) {
        super.saveState(memento);
        // Ensure a memento exists on the next restart so init() sees the view as restored.
        memento.putBoolean("codexHistory", true);
    }

    @Override
    public void createPartControl(final Composite parent) {
        parent.setLayout(new GridLayout(1, false));

        searchField = new Text(parent, SWT.SEARCH | SWT.ICON_SEARCH | SWT.ICON_CANCEL | SWT.BORDER);
        searchField.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        searchField.setMessage("Search the whole history");
        searchDebounce = new Runnable() {
            @Override
            public void run() {
                if (table != null && !table.isDisposed() && connected) {
                    refresh();
                }
            }
        };
        searchField.addModifyListener(new ModifyListener() {
            @Override
            public void modifyText(final ModifyEvent event) {
                final Display display = searchField.getDisplay();
                display.timerExec(-1, searchDebounce);
                display.timerExec(SEARCH_DEBOUNCE_MS, searchDebounce);
            }
        });

        statusLabel = new Label(parent, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Connecting to codex app-server");

        table = new Table(parent, SWT.SINGLE | SWT.FULL_SELECTION | SWT.BORDER);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table.setHeaderVisible(true);
        table.setLinesVisible(true);

        final TableColumn statusColumn = new TableColumn(table, SWT.LEFT);
        statusColumn.setText("Status");
        statusColumn.setWidth(80);
        final TableColumn nameColumn = new TableColumn(table, SWT.LEFT);
        nameColumn.setText("Conversation");
        nameColumn.setWidth(440);
        final TableColumn updatedColumn = new TableColumn(table, SWT.LEFT);
        updatedColumn.setText("Last activity");
        updatedColumn.setWidth(140);
        final TableColumn createdColumn = new TableColumn(table, SWT.LEFT);
        createdColumn.setText("Created");
        createdColumn.setWidth(140);

        table.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetDefaultSelected(final SelectionEvent event) {
                if (event.item instanceof TableItem) {
                    final Object data = event.item.getData();
                    if (data instanceof CodexThread) {
                        final CodexThread thread = (CodexThread) data;
                        if (isArchived(thread)) {
                            setStatus("This conversation is archived, restore it to open it");
                            return;
                        }
                        openConversation(thread);
                    }
                }
            }
        });

        createContextMenu();

        final Composite bottomBar = new Composite(parent, SWT.NONE);
        bottomBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final GridLayout bottomLayout = new GridLayout(2, false);
        bottomLayout.marginWidth = 0;
        bottomLayout.marginHeight = 0;
        bottomBar.setLayout(bottomLayout);

        showArchivedCheck = new Button(bottomBar, SWT.CHECK);
        showArchivedCheck.setText("Show archived");
        showArchivedCheck.setToolTipText("Also list archived (deleted) conversations");
        showArchivedCheck.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        showArchivedCheck.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                refresh();
            }
        });

        loadMoreLink = new Link(bottomBar, SWT.NONE);
        loadMoreLink.setText("<a>Load more</a>");
        loadMoreLink.setToolTipText("Load the next page of older conversations");
        loadMoreLink.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        loadMoreLink.setVisible(false);
        loadMoreLink.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                loadMore();
            }
        });

        final IToolBarManager toolbar = getViewSite().getActionBars().getToolBarManager();

        final Action newConversationAction = new Action("New conversation") {
            @Override
            public void run() {
                ConversationViews.openNew();
            }
        };
        newConversationAction.setToolTipText("Open a new Codex conversation tab");
        newConversationAction.setImageDescriptor(ConversationTabIcons.newBubbleDescriptor());
        toolbar.add(newConversationAction);
        final Action refreshAction = new Action("Refresh") {
            @Override
            public void run() {
                connect();
            }
        };
        refreshAction.setToolTipText("Reload the conversation list");
        refreshAction.setImageDescriptor(ConversationTabIcons.refreshDescriptor());
        toolbar.add(refreshAction);

        titleImage = ConversationTabIcons.listDescriptor().createImage(parent.getDisplay());
        setTitleImage(titleImage);

        if (!restored) {
            // Deferred: the part is still being rendered in its default stack at this point.
            parent.getDisplay().asyncExec(new Runnable() {
                @Override
                public void run() {
                    if (!parent.isDisposed()) {
                        CodexViewPlacement.placeInCodexStack(ConversationHistoryView.this);
                    }
                }
            });
        }

        connect();
    }

    @Override
    public void dispose() {
        if (threadEventsListener != null) {
            final CodexPlugin plugin = CodexPlugin.getDefault();
            if (plugin != null && plugin.session() != null && plugin.session().client() != null) {
                plugin.session().client().removeListener(threadEventsListener);
            }
            threadEventsListener = null;
        }
        if (titleImage != null && !titleImage.isDisposed()) {
            titleImage.dispose();
            titleImage = null;
        }
        super.dispose();
    }

    private void createContextMenu() {
        final Menu contextMenu = new Menu(table);
        final MenuItem renameItem = new MenuItem(contextMenu, SWT.PUSH);
        renameItem.setText("Rename");
        renameItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                renameSelectedConversation();
            }
        });
        final MenuItem deleteItem = new MenuItem(contextMenu, SWT.PUSH);
        deleteItem.setText("Archive");
        deleteItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                deleteSelectedConversation();
            }
        });
        final MenuItem restoreItem = new MenuItem(contextMenu, SWT.PUSH);
        restoreItem.setText("Restore");
        restoreItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                restoreSelectedConversation();
            }
        });
        final MenuItem deleteForeverItem = new MenuItem(contextMenu, SWT.PUSH);
        deleteForeverItem.setText("Delete permanently");
        deleteForeverItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                deleteSelectedConversationPermanently();
            }
        });

        contextMenu.addMenuListener(new MenuAdapter() {
            @Override
            public void menuShown(final MenuEvent event) {
                final CodexThread selected = selectedThread();
                final boolean archived = selected != null && isArchived(selected);
                final boolean enabled = connected && selected != null;
                renameItem.setEnabled(enabled && !archived);
                deleteItem.setEnabled(enabled && !archived);
                restoreItem.setEnabled(enabled && archived);
                deleteForeverItem.setEnabled(enabled);
            }
        });
        table.setMenu(contextMenu);
    }

    /** Establishes (or re-tries) the connection, then refreshes the list. */
    private void connect() {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (table == null || table.isDisposed()) {
                return;
            }
            if (error != null) {
                connected = false;
                statusLabel.setText("Connection error: " + error.getMessage());
                return;
            }
            connected = true;
            if (threadEventsListener != null) {
                CodexPlugin.getDefault().session().client().removeListener(threadEventsListener);
            }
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

                @Override
                public void onThreadDeleted(final String threadId) {
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            removeThread(threadId);
                        }
                    });
                }

                @Override
                public void onThreadNameUpdated(final String threadId, final String threadName, final JSONObject params) {
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            updateThreadName(threadId, threadName);
                        }
                    });
                }

                @Override
                public void onThreadArchived(final String threadId) {
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            markThreadArchived(threadId);
                        }
                    });
                }

                @Override
                public void onThreadUnarchived(final String threadId) {
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            // The unarchived thread may not be in the current list; reload.
                            refresh();
                        }
                    });
                }
            };
            CodexPlugin.getDefault().session().client().addListener(threadEventsListener);
            refresh();
        });
    }

    // ------------------------------------------------------------------
    // Listing / search / pagination
    // ------------------------------------------------------------------

    /** UI thread only: reloads the first page for the current search term. */
    private void refresh() {
        if (!connected) {
            return;
        }
        final boolean includeArchived = showArchivedCheck != null && !showArchivedCheck.isDisposed() && showArchivedCheck.getSelection();
        final String searchTerm = searchTerm();
        setStatus("Loading history");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject filters = new JSONObject();
                    filters.put("limit", LIST_LIMIT);
                    if (searchTerm != null) {
                        filters.put("searchTerm", searchTerm);
                    }
                    final Page<CodexThread> page = session.client().threads().list(filters);
                    final List<CodexThread> threads = new ArrayList<CodexThread>(page.data());
                    final String cursor = page.nextCursor();
                    final Set<String> archived = new HashSet<String>();
                    if (includeArchived) {
                        final JSONObject archivedFilters = new JSONObject();
                        archivedFilters.put("limit", LIST_LIMIT);
                        archivedFilters.put("archived", true);
                        if (searchTerm != null) {
                            archivedFilters.put("searchTerm", searchTerm);
                        }
                        for (final CodexThread thread : session.client().threads().list(archivedFilters).data()) {
                            threads.add(thread);
                            if (thread.id() != null) {
                                archived.add(thread.id());
                            }
                        }
                    }
                    sortNewestFirst(threads);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            nextCursor = cursor;
                            allThreads.clear();
                            allThreads.addAll(threads);
                            archivedIds.clear();
                            archivedIds.addAll(archived);
                            fillTable(allThreads);
                            if (loadMoreLink != null && !loadMoreLink.isDisposed()) {
                                loadMoreLink.setVisible(nextCursor != null);
                            }
                            setStatus(threads.size() + " conversations" + (nextCursor != null ? " (more available)" : ""));
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to load the conversation list", ex);
                    setStatus("Error: " + ex.getMessage());
                }
            }
        });
    }

    /** UI thread only: appends the next server page to the current list. */
    private void loadMore() {
        if (!connected || nextCursor == null) {
            return;
        }
        final String cursor = nextCursor;
        final String searchTerm = searchTerm();
        setStatus("Loading more");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject filters = new JSONObject();
                    filters.put("limit", LIST_LIMIT);
                    filters.put("cursor", cursor);
                    if (searchTerm != null) {
                        filters.put("searchTerm", searchTerm);
                    }
                    final Page<CodexThread> page = session.client().threads().list(filters);
                    final List<CodexThread> more = new ArrayList<CodexThread>(page.data());
                    final String newCursor = page.nextCursor();
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            final Set<String> known = new HashSet<String>();
                            for (final CodexThread thread : allThreads) {
                                if (thread.id() != null) {
                                    known.add(thread.id());
                                }
                            }
                            for (final CodexThread thread : more) {
                                if (thread.id() == null || !known.contains(thread.id())) {
                                    allThreads.add(thread);
                                }
                            }
                            sortNewestFirst(allThreads);
                            nextCursor = newCursor;
                            fillTable(allThreads);
                            if (loadMoreLink != null && !loadMoreLink.isDisposed()) {
                                loadMoreLink.setVisible(nextCursor != null);
                            }
                            setStatus(allThreads.size() + " conversations" + (nextCursor != null ? " (more available)" : ""));
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to load more conversations", ex);
                    setStatus("Error: " + ex.getMessage());
                }
            }
        });
    }

    /** The current search term, or null when the field is empty. */
    private String searchTerm() {
        if (searchField == null || searchField.isDisposed()) {
            return null;
        }
        final String text = searchField.getText().trim();
        return text.isEmpty() ? null : text;
    }

    private static void sortNewestFirst(final List<CodexThread> threads) {
        threads.sort(new Comparator<CodexThread>() {
            @Override
            public int compare(final CodexThread a, final CodexThread b) {
                return Long.compare(ConversationLabels.sortKey(b), ConversationLabels.sortKey(a));
            }
        });
    }

    /** UI thread only. */
    private void fillTable(final List<CodexThread> threads) {
        table.setRedraw(false);
        table.removeAll();
        for (final CodexThread thread : threads) {
            final TableItem item = new TableItem(table, SWT.NONE);
            final boolean archived = isArchived(thread);
            item.setText(0, statusLabel(thread.status()));
            item.setText(1, ConversationLabels.threadLabel(thread) + (archived ? "  (archived)" : ""));
            item.setText(2, ConversationLabels.formatEpoch(thread.updatedAt()));
            item.setText(3, ConversationLabels.formatEpoch(thread.createdAt()));
            if (archived) {
                item.setForeground(table.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
            }
            item.setData(thread);
        }
        table.setRedraw(true);
    }

    /** UI thread only. */
    private boolean isArchived(final CodexThread thread) {
        return thread != null && thread.id() != null && archivedIds.contains(thread.id());
    }

    /**
     * Context menu "Restore": unarchives the conversation, then reloads the list.
     */
    private void restoreSelectedConversation() {
        final CodexThread thread = selectedThread();
        if (thread == null || !connected || !isArchived(thread)) {
            return;
        }
        setStatus("Restoring the conversation");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().unarchive(thread.id());
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            refresh();
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to restore the conversation", ex);
                    setStatus("Restore error: " + ex.getMessage());
                }
            }
        });
    }

    /** UI thread only: the selected thread, or null. */
    private CodexThread selectedThread() {
        final TableItem[] selection = table.getSelection();
        if (selection.length != 1) {
            return null;
        }
        final Object data = selection[0].getData();
        if (data instanceof CodexThread && ((CodexThread) data).id() != null) {
            return (CodexThread) data;
        }
        return null;
    }

    /**
     * Context menu "Rename": prompts for a new name and applies it through {@code thread/name/set},
     * then reloads the list.
     */
    private void renameSelectedConversation() {
        final CodexThread thread = selectedThread();
        if (thread == null || !connected) {
            return;
        }
        final String currentName = ConversationLabels.threadLabel(thread);
        final InputDialog dialog = new InputDialog(table.getShell(), "Rename conversation", "New name for the conversation:", currentName, null);
        if (dialog.open() != Window.OK) {
            return;
        }
        final String newName = dialog.getValue().trim();
        if (newName.isEmpty() || newName.equals(currentName)) {
            return;
        }
        setStatus("Renaming the conversation");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().setName(thread.id(), newName);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            refresh();
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to rename the conversation", ex);
                    setStatus("Rename error: " + ex.getMessage());
                }
            }
        });
    }

    /**
     * Context menu "Delete": archives the conversation after confirmation (the App Server has no
     * hard delete; archiving removes it from the list), then reloads the list.
     */
    private void deleteSelectedConversation() {
        final CodexThread thread = selectedThread();
        if (thread == null || !connected) {
            return;
        }
        final String label = ConversationLabels.threadLabel(thread);
        final boolean confirmed = MessageDialog.openConfirm(table.getShell(), "Delete conversation",
                "Delete the conversation \"" + label + "\"?\n\n" + "It will be archived and no longer appear in this list.");
        if (!confirmed) {
            return;
        }
        setStatus("Deleting the conversation");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().archive(thread.id());
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            refresh();
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to delete the conversation", ex);
                    setStatus("Delete error: " + ex.getMessage());
                }
            }
        });
    }

    /**
     * Context menu "Delete permanently": hard-deletes the conversation ({@code thread/delete})
     * after a strong confirmation. Works on live and archived conversations alike; the row is
     * removed by the {@code thread/deleted} notification.
     */
    private void deleteSelectedConversationPermanently() {
        final CodexThread thread = selectedThread();
        if (thread == null || !connected) {
            return;
        }
        final String label = ConversationLabels.threadLabel(thread);
        final boolean confirmed = MessageDialog.openConfirm(table.getShell(), "Delete permanently",
                "Permanently delete the conversation \"" + label + "\"?\n\n" + "This cannot be undone, the conversation and its history are removed from disk.");
        if (!confirmed) {
            return;
        }
        setStatus("Deleting the conversation permanently");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().delete(thread.id());
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            removeThread(thread.id());
                            setStatus("Conversation deleted");
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to permanently delete the conversation", ex);
                    setStatus("Delete error: " + ex.getMessage());
                }
            }
        });
    }

    /**
     * Opens the double-clicked conversation: focuses it if already open, otherwise reads its
     * history, resumes the thread and opens a tab.
     */
    private void openConversation(final CodexThread thread) {
        if (thread == null || thread.id() == null) {
            return;
        }
        final CodexUiSession session = CodexPlugin.getDefault().session();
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
                            ConversationViews.openThread(target, items);
                            setStatus("Ready");
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to open the conversation", ex);
                    setStatus("Error while opening: " + ex.getMessage());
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

    /** UI thread only: updates the status column of the row matching the given thread id. */
    private void updateThreadStatus(final String threadId, final ThreadStatus status) {
        if (threadId == null || table == null || table.isDisposed()) {
            return;
        }
        for (int i = 0; i < table.getItemCount(); i++) {
            final TableItem item = table.getItem(i);
            final Object data = item.getData();
            if (data instanceof CodexThread) {
                final CodexThread thread = (CodexThread) data;
                if (threadId.equals(thread.id())) {
                    item.setText(0, statusLabel(status));
                    break;
                }
            }
        }
    }

    /** UI thread only: drops a permanently deleted thread from the list and table. */
    private void removeThread(final String threadId) {
        if (threadId == null || table == null || table.isDisposed()) {
            return;
        }
        boolean removed = false;
        for (final java.util.Iterator<CodexThread> it = allThreads.iterator(); it.hasNext();) {
            final CodexThread thread = it.next();
            if (thread != null && threadId.equals(thread.id())) {
                it.remove();
                removed = true;
            }
        }
        if (!removed) {
            return;
        }
        archivedIds.remove(threadId);
        fillTable(allThreads);
        setStatus(allThreads.size() + " conversations" + (nextCursor != null ? " (more available)" : ""));
    }

    /**
     * UI thread only: reflects a thread archived elsewhere (another surface, the CLI). The row
     * turns gray when archived conversations are shown, and disappears otherwise.
     */
    private void markThreadArchived(final String threadId) {
        if (threadId == null || table == null || table.isDisposed() || archivedIds.contains(threadId)) {
            return;
        }
        boolean known = false;
        for (final CodexThread thread : allThreads) {
            if (thread != null && threadId.equals(thread.id())) {
                known = true;
                break;
            }
        }
        if (!known) {
            return;
        }
        final boolean showArchived = showArchivedCheck != null && !showArchivedCheck.isDisposed() && showArchivedCheck.getSelection();
        if (showArchived) {
            archivedIds.add(threadId);
        } else {
            for (final java.util.Iterator<CodexThread> it = allThreads.iterator(); it.hasNext();) {
                final CodexThread thread = it.next();
                if (thread != null && threadId.equals(thread.id())) {
                    it.remove();
                }
            }
        }
        fillTable(allThreads);
        setStatus(allThreads.size() + " conversations" + (nextCursor != null ? " (more available)" : ""));
    }

    /** UI thread only: reflects a renamed thread in the matching row. */
    private void updateThreadName(final String threadId, final String threadName) {
        if (threadId == null || table == null || table.isDisposed()) {
            return;
        }
        if (threadName == null || threadName.isEmpty()) {
            // Name cleared: reload so the fallback label is recomputed from the server.
            refresh();
            return;
        }
        for (int i = 0; i < table.getItemCount(); i++) {
            final TableItem item = table.getItem(i);
            final Object data = item.getData();
            if (data instanceof CodexThread && threadId.equals(((CodexThread) data).id())) {
                item.setText(1, threadName + (isArchived((CodexThread) data) ? "  (archived)" : ""));
                break;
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
        if ("notLoaded".equals(type)) {
            // Stored conversation not currently loaded in the app-server: at rest from the user's
            // point of view. Shown as "Idle" so the Status column is not blank for the whole list.
            return "Idle";
        }
        return "";
    }

    private void asyncExec(final Runnable runnable) {
        final Composite target = table;
        if (target == null) {
            return;
        }
        final org.eclipse.swt.widgets.Display display = target.getDisplay();
        if (display.isDisposed()) {
            return;
        }
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                if (!target.isDisposed()) {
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

    @Override
    public void setFocus() {
        if (searchField != null && !searchField.isDisposed()) {
            searchField.setFocus();
        }
    }
}
