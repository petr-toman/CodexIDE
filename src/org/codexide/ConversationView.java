package org.codexide;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.json.JSONObject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IToolBarManager;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.ViewPart;

/**
 * One Codex conversation as a workbench view tab. Multi-instance ({@code allowMultiple="true"}):
 * "New conversation" and each double-clicked history entry open a new tab. The actual chat UI is
 * the shared {@link CodexChatComposite}, also used by the standalone SWT windows.
 *
 * <p>
 * The view's mission (resume a thread / start a fresh one / send an initial analysis prompt)
 * travels through {@link ConversationViews} keyed by the secondary id. After a workbench restart
 * there is no mission left, so the tab rebuilds itself from the memento saved by
 * {@link #saveState(org.eclipse.ui.IMemento)} instead.
 *
 * <p>
 * The tab icon mirrors the turn state: a spinner animates while the agent works, and once the turn
 * ends a green (or red, on error) badge sticks to the icon until the tab is looked at
 * ({@link ConversationTabIcons}).
 */
public final class ConversationView extends ViewPart {

    public static final String ID = ConversationViews.VIEW_ID;

    private static final int SPINNER_INTERVAL_MS = 100;

    /** Memento keys of the state a tab needs to survive a workbench restart. */
    private static final String MEMENTO_THREAD_ID = "threadId";
    private static final String MEMENTO_TITLE = "title";

    private CodexChatComposite chat;

    /** State saved by the previous run, consumed once by {@link #restoreFromWorkbenchState()}. */
    private IMemento restoreState;
    private static final String MEMENTO_CHOICES = "choices";
    private static final String LAST_CHAT = "chat.lastOpenState";
    private Runnable savePending;
    private JSONObject restoredChoices;

    /** UI thread only: the full (untruncated) conversation title currently shown on the tab. */
    private String conversationTitle;

    /** Toolbar action interrupting the running turn; enabled only while the agent works. */
    private Action interruptAction;

    private Image baseIcon;
    private Image doneIcon;
    private Image errorIcon;
    private Image[] spinnerFrames;
    private int spinnerFrame;
    /** UI thread only: a turn is running and the tab icon is animating. */
    private boolean spinning;
    /** UI thread only: a finished turn's badge is shown until the tab is looked at. */
    private boolean resultPending;
    private IPartListener2 seenTracker;

    @Override
    public void createPartControl(final Composite parent) {
        createToolbar();
        createIcons(parent.getDisplay());
        setTitleImage(baseIcon);
        installSeenTracker();
        chat = new CodexChatComposite(parent, CodexPlugin.getDefault().session(), true);
        final IToolBarManager toolbar = getViewSite().getActionBars().getToolBarManager();
        toolbar.add(chat.connectionAction());
        chat.connectionAction().setAnimationVisible(getSite().getPage().isPartVisible(this));
        final var menu = getViewSite().getActionBars().getMenuManager();
        menu.add(chat.connectionAction());
        menu.add(new Action("MCP Diagnostics…") {
            @Override
            public void run() {
                final CodexUiSession session = CodexPlugin.getDefault().session();
                new McpDiagnosticsDialog(getSite().getShell(), session, chat.threadId()).open();
            }
        });
        getViewSite().getActionBars().updateActionBars();
        savePending = () -> {
            if (chat != null && !chat.isDisposed()) { persistConversationState(); }
        };
        chat.setStateChangeListener(() -> {
            if (!chat.isDisposed()) {
                chat.getDisplay().timerExec(-1, savePending);
                chat.getDisplay().timerExec(400, savePending);
            }
        });
        chat.setTurnStateListener(new CodexChatComposite.TurnStateListener() {
            @Override
            public void turnStarted() {
                onTurnStarted();
            }

            @Override
            public void turnFinished(final boolean error) {
                onTurnFinished(error);
            }
        });
        chat.setContextProvider(new CodexChatComposite.ContextProvider() {
            @Override
            public String ideContext() {
                return EclipseIDEContext.describe();
            }
        });
        chat.setFocusHandler(new Runnable() {
            @Override
            public void run() {
                getSite().getPage().activate(ConversationView.this);
            }
        });
        chat.setDiffViewer(new TurnDiffViewer(this));

        final ConversationViews.Payload payload = ConversationViews.consume(getViewSite().getSecondaryId());
        if (payload == null) {
            restoreFromWorkbenchState();
            return;
        }
        if (payload.title != null && !payload.title.isEmpty()) {
            applyTitle(payload.title);
        }
        if (payload.thread == null) {
            chat.prepareNewThread();
            chat.setDraft(payload.draftMessage);
            chat.showStartupPreview(payload.startupPreviewMessage);
        }
        CodexPlugin.getDefault().whenConnected(error -> {
            ConversationViews.logStage("whenConnected callback on UI thread");
            if (chat.isDisposed()) {
                return;
            }
            if (error != null) {
                chat.postInfo("✖ Unable to start the Codex client: " + error);
                return;
            }
            if (payload.thread != null) {
                chat.bindThread(payload.thread, payload.items);
                chat.restoreChoices(readState("chat.thread." + payload.thread.id()));
            } else {
                if (payload.outputSchema != null) {
                    chat.setNextTurnOutputSchema(payload.outputSchema);
                }
                chat.startNewThread(payload.startParams, payload.initialMessage, payload.planMode, payload.onThreadStarted);
            }
        });
    }

    // ------------------------------------------------------------------
    // Surviving a workbench restart
    // ------------------------------------------------------------------

    @Override
    public void init(final IViewSite site, final IMemento memento) throws PartInitException {
        super.init(site, memento);
        restoreState = memento;
    }

    /**
     * Saves what the tab needs to come back to life after a restart: the conversation it shows and
     * its name. A tab whose thread never started saves nothing and reopens as a fresh conversation.
     */
    @Override
    public void saveState(final IMemento memento) {
        super.saveState(memento);
        // Unmaterialized views must keep their existing memento on the next shutdown.
        final JSONObject state = chat != null && !chat.isDisposed() ? currentState() : readState(stateKey());
        if (state != null) {
            memento.putString(MEMENTO_THREAD_ID, state.optString("threadId", ""));
            memento.putString(MEMENTO_TITLE, state.optString("title", ConversationViews.NEW_CONVERSATION_TITLE));
            memento.putString(MEMENTO_CHOICES, state.toString());
        } else if (restoreState != null) {
            for (final String key : new String[] { MEMENTO_THREAD_ID, MEMENTO_TITLE, MEMENTO_CHOICES }) {
                final String value = restoreState.getString(key);
                if (value != null) { memento.putString(key, value); }
            }
        }
    }

    private String stateKey() {
        final String secondary = getViewSite().getSecondaryId();
        return "chat.view." + (secondary == null ? "primary" : secondary);
    }

    private JSONObject currentState() {
        final JSONObject state = chat.snapshotState();
        state.put("threadId", chat.threadId() == null ? "" : chat.threadId());
        state.put("title", conversationTitle == null ? ConversationViews.NEW_CONVERSATION_TITLE : conversationTitle);
        return state;
    }

    private void persistConversationState() {
        final JSONObject state = currentState();
        final org.eclipse.jface.preference.IPreferenceStore store = CodexPlugin.getDefault().getPreferenceStore();
        store.setValue(stateKey(), state.toString());
        if (chat.threadId() != null) {
            store.setValue("chat.thread." + chat.threadId(), state.toString());
            store.setValue(LAST_CHAT, state.toString());
        }
        CodexPlugin.flushPreferences();
    }

    private static JSONObject readState(final String key) {
        return parseState(CodexPlugin.getDefault().getPreferenceStore().getString(key));
    }

    private static JSONObject parseState(final String json) {
        if (json == null || json.isEmpty()) { return null; }
        try { return new JSONObject(json); }
        catch (final RuntimeException ex) {
            CodexPlugin.log(IStatus.WARNING, "Ignoring invalid saved Codex view state", ex);
            return null;
        }
    }

    /**
     * Rebuilds a tab the workbench recreated on its own, i.e. one opened in a previous run: the E4
     * model keeps the conversation parts across restarts, so {@code createPartControl} then runs
     * with no pending {@link ConversationViews.Payload} (the map only lives in the previous
     * process). The saved conversation is resumed in place; a tab whose thread had never started
     * becomes a usable new conversation.
     */
    private void restoreFromWorkbenchState() {
        final IMemento memento = restoreState;
        restoreState = null;
        restoredChoices = memento == null ? null : parseState(memento.getString(MEMENTO_CHOICES));
        if (restoredChoices == null) { restoredChoices = readState(stateKey()); }
        if (restoredChoices == null && getViewSite().getSecondaryId() == null) { restoredChoices = readState(LAST_CHAT); }
        final String savedTitle = memento != null && memento.getString(MEMENTO_TITLE) != null
                ? memento.getString(MEMENTO_TITLE) : restoredChoices == null ? null : restoredChoices.optString("title", null);
        final String savedThreadId = memento != null && memento.getString(MEMENTO_THREAD_ID) != null
                ? memento.getString(MEMENTO_THREAD_ID) : restoredChoices == null ? null : restoredChoices.optString("threadId", null);
        chat.restoreChoices(restoredChoices);
        applyTitle(savedTitle == null || savedTitle.isEmpty() ? ConversationViews.NEW_CONVERSATION_TITLE : savedTitle);
        if (savedThreadId == null || savedThreadId.isEmpty()) {
            restoreAsNewConversation();
            return;
        }
        chat.postInfo("⟳ Reopening this conversation…");
        whenConnected(new Runnable() {
            @Override
            public void run() {
                ConversationViews.resumeThread(savedThreadId, new BiConsumer<CodexThread, List<ThreadItem>>() {
                    @Override
                    public void accept(final CodexThread thread, final List<ThreadItem> items) {
                        if (!chat.isDisposed()) {
                            chat.bindThread(thread, items);
                            chat.restoreChoices(restoredChoices != null ? restoredChoices : readState("chat.thread." + thread.id()));
                        }
                    }
                }, new Consumer<Exception>() {
                    @Override
                    public void accept(final Exception error) {
                        if (!chat.isDisposed()) {
                            chat.postInfo("Unable to reopen the saved conversation: " + error.getMessage()
                                    + "\nStarting a new conversation; older conversations remain in History.");
                            restoreAsNewConversation();
                        }
                    }
                });
            }
        });
    }

    /** The tab held a conversation that never started: reopen it as an empty, usable one. */
    private void restoreAsNewConversation() {
        chat.prepareNewThread();
        final ThreadStartParams params = ConversationViews.defaultStartParams();
        whenConnected(new Runnable() {
            @Override
            public void run() {
                chat.startNewThread(params, null, CodexPlugin.getDefault().getPreferenceStore()
                        .getInt(ConversationPreferences.MODE) == 3, null);
                chat.restoreChoices(restoredChoices);
            }
        });
    }

    /** Runs {@code action} on the UI thread once the shared client is up, reporting its failure. */
    private void whenConnected(final Runnable action) {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (chat.isDisposed()) {
                return;
            }
            if (error != null) {
                chat.postInfo("✖ Unable to start the Codex client: " + error);
                return;
            }
            action.run();
        });
    }

    // ------------------------------------------------------------------
    // Tab icon: spinner while the agent works, badge until the result is seen
    // ------------------------------------------------------------------

    /** Grabs the shared (cached) tab icons; they are owned by {@link ConversationTabIcons}. */
    private void createIcons(final Display display) {
        baseIcon = ConversationTabIcons.base(display);
        doneIcon = ConversationTabIcons.done(display);
        errorIcon = ConversationTabIcons.error(display);
        spinnerFrames = ConversationTabIcons.spinner(display);
    }

    /** UI thread: starts the tab spinner. Idempotent while the turn is running. */
    private void onTurnStarted() {
        resultPending = false;
        if (interruptAction != null) {
            interruptAction.setEnabled(true);
        }
        if (spinning) {
            return;
        }
        spinning = true;
        animateSpinner();
    }

    /** UI thread: advances the spinner and re-arms itself until the turn ends. */
    private void animateSpinner() {
        if (!spinning || chat == null || chat.isDisposed()) {
            return;
        }
        setTitleImage(spinnerFrames[spinnerFrame]);
        spinnerFrame = (spinnerFrame + 1) % spinnerFrames.length;
        chat.getDisplay().timerExec(SPINNER_INTERVAL_MS, new Runnable() {
            @Override
            public void run() {
                animateSpinner();
            }
        });
    }

    /**
     * UI thread: stops the spinner. When the tab is not visible the icon keeps a green (done) or
     * red (error) badge until the user looks at it; a visible tab goes straight back to normal.
     */
    private void onTurnFinished(final boolean error) {
        spinning = false;
        if (interruptAction != null) {
            interruptAction.setEnabled(false);
        }
        if (chat == null || chat.isDisposed()) {
            return;
        }
        if (getSite().getPage().isPartVisible(this)) {
            setTitleImage(baseIcon);
        } else {
            resultPending = true;
            setTitleImage(error ? errorIcon : doneIcon);
        }
    }

    /** Clears the "finished, not seen yet" badge as soon as this tab becomes visible. */
    private void installSeenTracker() {
        seenTracker = new IPartListener2() {
            @Override
            public void partActivated(final IWorkbenchPartReference ref) {
                clearBadgeIfSeen(ref);
            }

            @Override
            public void partVisible(final IWorkbenchPartReference ref) {
                clearBadgeIfSeen(ref);
            }

            @Override
            public void partBroughtToTop(final IWorkbenchPartReference ref) {
                clearBadgeIfSeen(ref);
            }

            @Override
            public void partClosed(final IWorkbenchPartReference ref) {
            }

            @Override
            public void partDeactivated(final IWorkbenchPartReference ref) {
            }

            @Override
            public void partOpened(final IWorkbenchPartReference ref) {
            }

            @Override
            public void partHidden(final IWorkbenchPartReference ref) {
                if (chat != null && ref.getPart(false) == ConversationView.this) {
                    chat.connectionAction().setAnimationVisible(false);
                }
            }

            @Override
            public void partInputChanged(final IWorkbenchPartReference ref) {
            }
        };
        getSite().getPage().addPartListener(seenTracker);
    }

    private void clearBadgeIfSeen(final IWorkbenchPartReference ref) {
        if (ref.getPart(false) != this) { return; }
        if (chat != null && !chat.isDisposed()) { chat.connectionAction().setAnimationVisible(true); }
        if (resultPending && !spinning) {
            resultPending = false;
            setTitleImage(baseIcon);
        }
    }

    @Override
    public void dispose() {
        spinning = false;
        if (seenTracker != null) {
            getSite().getPage().removePartListener(seenTracker);
            seenTracker = null;
        }
        // The tab icons are shared instances cached by ConversationTabIcons; the plugin
        // activator disposes them at shutdown.
        setTitleImage(null);
        spinnerFrames = null;
        super.dispose();
    }

    /**
     * View toolbar (shown in the tab bar while this tab is selected): "New conversation",
     * "Conversation list" and "Interrupt". The connection action is added once the chat exists.
     */
    private void createToolbar() {
        final ISharedImages images = PlatformUI.getWorkbench().getSharedImages();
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

        final Action showListAction = new Action("Conversation list") {
            @Override
            public void run() {
                showHistoryView();
            }
        };
        showListAction.setToolTipText("Show the conversation list");
        showListAction.setImageDescriptor(ConversationTabIcons.listDescriptor());
        toolbar.add(showListAction);

        final Action compactAction = new Action("Compact context") {
            @Override
            public void run() {
                compactCurrent();
            }
        };
        compactAction.setToolTipText("Compact the context of this conversation");
        compactAction.setImageDescriptor(ConversationTabIcons.compactDescriptor());
        getViewSite().getActionBars().getMenuManager().add(compactAction);
        final Action renameAction = new Action("Rename") {
            @Override
            public void run() {
                renameConversation();
            }
        };
        renameAction.setToolTipText("Rename this conversation");
        renameAction.setImageDescriptor(ConversationTabIcons.renameDescriptor());

        getViewSite().getActionBars().getMenuManager().add(renameAction);

        interruptAction = new Action("Interrupt") {
            @Override
            public void run() {
                if (chat != null && !chat.isDisposed()) {
                    chat.interruptTurn();
                }
            }
        };
        interruptAction.setToolTipText("Interrupt the running turn");
        interruptAction.setImageDescriptor(images.getImageDescriptor(ISharedImages.IMG_ELCL_STOP));
        interruptAction.setEnabled(false);
        toolbar.add(interruptAction);

        getViewSite().getActionBars().updateActionBars();
    }

    // ------------------------------------------------------------------
    // Compact on the current thread
    // ------------------------------------------------------------------

    private void compactCurrent() {
        final String threadId = chat == null ? null : chat.threadId();
        if (threadId == null) {
            return;
        }
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().compactStart(threadId);
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to compact the conversation", ex);
                    chat.postInfo("✖ Unable to compact the context: " + ex.getMessage());
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // Rename the current conversation (toolbar / view menu)
    // ------------------------------------------------------------------

    /**
     * Prompts for a new name and applies it through {@code thread/name/set}, then relabels this
     * tab. The conversation list view picks up the same change through its {@code thread/name}
     * listener.
     */
    private void renameConversation() {
        final String threadId = chat == null ? null : chat.threadId();
        if (threadId == null) {
            if (chat != null && !chat.isDisposed()) {
                chat.postInfo("This conversation has not started yet, it cannot be renamed.");
            }
            return;
        }
        final String currentName = conversationTitle == null ? "" : conversationTitle;
        final InputDialog dialog = new InputDialog(getSite().getShell(), "Rename conversation", "New name for the conversation:", currentName, null);
        if (dialog.open() != Window.OK) {
            return;
        }
        final String newName = dialog.getValue().trim();
        if (newName.isEmpty() || newName.equals(currentName)) {
            return;
        }
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    session.client().threads().setName(threadId, newName);
                    session.display().asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            if (chat != null && !chat.isDisposed()) {
                                applyTitle(newName);
                            }
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to rename the conversation", ex);
                    session.display().asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            if (chat != null && !chat.isDisposed()) {
                                chat.postInfo("✖ Unable to rename the conversation: " + ex.getMessage());
                            }
                        }
                    });
                }
            }
        });
    }

    /**
     * UI thread only: records the full title and reflects it on the tab (truncated) and tooltip.
     */
    private void applyTitle(final String title) {
        conversationTitle = title;
        setPartName(truncateTitle(title));
        setTitleToolTip(title);
        if (chat != null && !chat.isDisposed() && savePending != null) {
            chat.getDisplay().timerExec(-1, savePending);
            chat.getDisplay().timerExec(400, savePending);
        }
    }

    private static final int MAX_TITLE_LENGTH = 20;

    /** Tab titles are capped at {@value #MAX_TITLE_LENGTH} chars, ellipsized with "...". */
    private static String truncateTitle(final String title) {
        if (title.length() <= MAX_TITLE_LENGTH) {
            return title;
        }
        return title.substring(0, MAX_TITLE_LENGTH - 3) + "...";
    }

    private void showHistoryView() {
        try {
            getSite().getPage().showView(ConversationHistoryView.ID);
        } catch (final PartInitException ex) {
            CodexPlugin.log(IStatus.ERROR, "Unable to open the conversation list view", ex);
        }
    }

    @Override
    public void setFocus() {
        if (chat != null && !chat.isDisposed()) {
            chat.setFocus();
        }
    }
}
