package org.codexide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.codexide.codex.model.ApprovalPolicy;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.model.Turn;
import org.codexide.json.JSONObject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;

/**
 * Opens {@link ConversationView} instances. Eclipse views cannot receive
 * constructor arguments, so each open request deposits a {@link Payload}
 * keyed by the view's secondary id; the view picks it up in
 * {@code createPartControl}.
 */
public final class ConversationViews {

    public static final String VIEW_ID = "org.codexide.conversationView";

    /** Tab label of a conversation whose thread has no name yet. */
    static final String NEW_CONVERSATION_TITLE = "New conversation";

    private static final Map<String, Payload> PENDING = new HashMap<String, Payload>();
    private static final Map<String, List<Long>> THREAD_START_SAMPLES =
            new HashMap<String, List<Long>>();
    private static final AtomicInteger NEW_COUNTER = new AtomicInteger();

    /**
     * Secondary id prefix of the tabs on a brand-new thread. Unique per workbench run: tabs
     * restored from a previous run keep their own ids, so a fresh "New conversation" never reuses
     * one of them (which would just re-focus the old tab instead of opening a new one).
     */
    private static final String NEW_ID_PREFIX = "new-" + Long.toHexString(System.currentTimeMillis()) + "-";

    /**
     * Diagnostic timing: the millis of the last open request; each stage of the open pipeline logs
     * its delay relative to it through {@link #logStage} to pinpoint where the time between the
     * click and the input becoming editable is spent.
     */
    static volatile long openClickMillis;

    /** Logs {@code stage} with the elapsed time since the last open click (Error Log, INFO). */
    static void logStage(final String stage) {
        final long start = openClickMillis;
        if (start != 0) {
            CodexPlugin.log(IStatus.INFO,
                    "Codex perf: " + stage + " +" + (System.currentTimeMillis() - start) + " ms", null);
        }
    }

    /** Collects batches of five comparable RPC timings and logs their median. */
    static void recordThreadStartSample(final String cwd, final String sandbox,
            final boolean desktopBrowserTools, final long elapsedMillis) {
        final String key = "cwd=" + diagnosticValue(cwd) + " sandbox=" + diagnosticValue(sandbox)
                + " desktopBrowserTools=" + desktopBrowserTools;
        int sampleCount;
        long median = -1L;
        synchronized (THREAD_START_SAMPLES) {
            List<Long> samples = THREAD_START_SAMPLES.get(key);
            if (samples == null) {
                samples = new ArrayList<Long>();
                THREAD_START_SAMPLES.put(key, samples);
            }
            samples.add(Long.valueOf(elapsedMillis));
            sampleCount = samples.size();
            if (sampleCount == 5) {
                final List<Long> ordered = new ArrayList<Long>(samples);
                Collections.sort(ordered);
                median = ordered.get(2).longValue();
                samples.clear();
            }
        }
        CodexPlugin.log(IStatus.INFO, "Codex perf: thread/start benchmark " + key
                + " sample=" + sampleCount + "/5 elapsed=" + elapsedMillis + " ms", null);
        if (median >= 0L) {
            CodexPlugin.log(IStatus.INFO,
                    "Codex perf: thread/start benchmark median " + key + " median=" + median + " ms", null);
            compareAndStoreBenchmark(cwd, sandbox, desktopBrowserTools, median);
        }
    }

    /** Compares consecutive five-sample medians and identifies a single changed dimension. */
    private static void compareAndStoreBenchmark(final String cwd, final String sandbox,
            final boolean desktopBrowserTools, final long median) {
        final IPreferenceStore store = CodexPlugin.getDefault().getPreferenceStore();
        final long previousMedian = store.getLong(CodexPlugin.PREF_BENCHMARK_MEDIAN);
        final String currentCwd = cwd == null ? "" : cwd;
        final String currentSandbox = sandbox == null ? "" : sandbox;
        final String previousCwd = store.getString(CodexPlugin.PREF_BENCHMARK_CWD);
        final String previousSandbox = store.getString(CodexPlugin.PREF_BENCHMARK_SANDBOX);
        final boolean previousBrowserTools =
                store.getBoolean(CodexPlugin.PREF_BENCHMARK_BROWSER_TOOLS);
        if (previousMedian > 0L && Math.abs(previousMedian - median) >= 2000L) {
            int changedDimensions = 0;
            String changedDimension = null;
            if (!previousCwd.equals(currentCwd)) {
                changedDimensions++;
                changedDimension = "cwd";
            }
            if (!previousSandbox.equals(currentSandbox)) {
                changedDimensions++;
                changedDimension = "sandbox";
            }
            if (previousBrowserTools != desktopBrowserTools) {
                changedDimensions++;
                changedDimension = "desktopBrowserTools";
            }
            if (changedDimensions == 1) {
                final String fasterVariant = median < previousMedian ? "current" : "previous";
                CodexPlugin.log(IStatus.INFO, "Codex perf: probable thread/start cause="
                        + changedDimension + " fasterVariant=" + fasterVariant
                        + " improvement=" + Math.abs(previousMedian - median) + " ms", null);
            }
        }
        store.setValue(CodexPlugin.PREF_BENCHMARK_CWD, currentCwd);
        store.setValue(CodexPlugin.PREF_BENCHMARK_SANDBOX, currentSandbox);
        store.setValue(CodexPlugin.PREF_BENCHMARK_BROWSER_TOOLS, desktopBrowserTools);
        store.setValue(CodexPlugin.PREF_BENCHMARK_MEDIAN, median);
    }

    private static String diagnosticValue(final String value) {
        return value == null || value.isEmpty() ? "<default>" : value;
    }

    private ConversationViews() {
    }

    /** What a freshly created view instance should do once connected. */
    static final class Payload {
        String title;
        /** Resumed thread to display (with its past items) */
        CodexThread thread;
        List<ThreadItem> items;
        /** or parameters of a brand-new thread, with an optional first message. */
        ThreadStartParams startParams;
        String initialMessage;
        /** Optional text placed in the composer without starting a turn. */
        String draftMessage;
        /** Optional user bubble shown while the thread carrying {@link #initialMessage} starts. */
        String startupPreviewMessage;
        Consumer<String> onThreadStarted;
        /** Optional JSON schema constraining the first turn's final reply (outputSchema). */
        JSONObject outputSchema;
        /** Start the conversation in plan mode (the first turn runs read-only, proposing a plan). */
        boolean planMode;
    }

    /**
     * "New conversation": opens a new tab on a fresh thread right away. Sandbox and approval
     * policy start on the conversation tab's defaults (workspace write, ask for approval) and are
     * adjusted from the selectors in the tab itself.
     */
    public static void openNew() {
        final Payload payload = new Payload();
        payload.title = NEW_CONVERSATION_TITLE;
        payload.startParams = defaultStartParams();
        payload.planMode = CodexPlugin.getDefault().getPreferenceStore().getInt(ConversationPreferences.MODE) == 3;
        open(payload, NEW_ID_PREFIX + NEW_COUNTER.incrementAndGet());
    }

    /**
     * Parameters of a conversation started from a tab: workspace write, approval on request, rooted
     * in the active project (or the workspace) when there is one.
     */
    static ThreadStartParams defaultStartParams() {
        final ThreadStartParams params = ConversationPreferences.startParams(
                CodexPlugin.getDefault().getPreferenceStore());
        final String projectOrWorkspace = EclipseIDEContext.activeProjectOrWorkspacePath();
        if (projectOrWorkspace != null) {
            params.cwd(projectOrWorkspace);
        }
        return params;
    }

    /**
     * Reads and resumes {@code threadId} on the session executor, then hands the resumed thread and
     * its past items to {@code onResumed} on the UI thread; {@code onFailure} gets the error on the
     * UI thread when the conversation cannot be reopened (deleted thread, server error). Callable
     * from the UI thread.
     */
    static void resumeThread(final String threadId,
            final BiConsumer<CodexThread, List<ThreadItem>> onResumed,
            final Consumer<Exception> onFailure) {
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final CodexThread full = session.client().threads().read(threadId, true);
                    final List<ThreadItem> items = collectItems(full);
                    final CodexThread resumed = session.client().threads().resume(threadId, null);
                    final CodexThread target = resumed != null ? resumed : full;
                    session.display().asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            onResumed.accept(target, items);
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to reopen the conversation " + threadId, ex);
                    session.display().asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            onFailure.accept(ex);
                        }
                    });
                }
            }
        });
    }

    /**
     * New tab on a fresh thread that immediately launches the native Codex
     * reviewer ({@code review/start}) against {@code target} (e.g.
     * {@code {"type":"uncommittedChanges"}}). The review runs as a turn whose
     * items (findings, review mode) stream into the conversation.
     */
    public static void openNewWithReview(final String title, final ThreadStartParams startParams,
            final JSONObject target) {
        final Payload payload = new Payload();
        payload.title = title;
        payload.startParams = startParams;
        payload.onThreadStarted = new Consumer<String>() {
            @Override
            public void accept(final String threadId) {
                startReview(threadId, target);
            }
        };
        open(payload, NEW_ID_PREFIX + NEW_COUNTER.incrementAndGet());
    }

    /** Runs on the session executor: kicks off the native reviewer on the thread. */
    private static void startReview(final String threadId, final JSONObject target) {
        try {
            CodexPlugin.getDefault().session().client().review().start(threadId, "inline", target);
        } catch (final Exception ex) {
            CodexPlugin.log(IStatus.ERROR, "Unable to start the Codex review", ex);
        }
    }

    /**
     * New tab on a fresh thread that immediately sends {@code prompt} (code
     * analysis, exception analysis). {@code onThreadStarted} runs on the
     * session executor with the thread id before the prompt is sent.
     */
    public static void openNewWithPrompt(final String title, final ThreadStartParams startParams,
            final String prompt, final Consumer<String> onThreadStarted) {
        openNewWithPrompt(title, startParams, prompt, null, onThreadStarted);
    }

    /**
     * Like {@link #openNewWithPrompt(String, ThreadStartParams, String, Consumer)}, additionally
     * constraining the first turn's final reply to {@code outputSchema}
     * ({@code TurnStartParams.outputSchema}) so automated flows get guaranteed-parseable JSON.
     */
    public static void openNewWithPrompt(final String title, final ThreadStartParams startParams,
            final String prompt, final JSONObject outputSchema, final Consumer<String> onThreadStarted) {
        openNewWithPrompt(title, startParams, prompt, outputSchema, false, onThreadStarted);
    }

    /**
     * Like {@link #openNewWithPrompt(String, ThreadStartParams, String, JSONObject, Consumer)} but
     * starts the conversation in plan mode when {@code planMode} is set: the first turn runs
     * read-only and the agent proposes a plan instead of acting.
     */
    public static void openNewWithPrompt(final String title, final ThreadStartParams startParams,
            final String prompt, final JSONObject outputSchema, final boolean planMode,
            final Consumer<String> onThreadStarted) {
        final Payload payload = new Payload();
        payload.title = title;
        payload.startParams = startParams;
        payload.initialMessage = prompt;
        // Auto-executed prompts run a turn as soon as the thread exists; show the prompt right away
        // so the conversation is not visibly empty while thread/start is in flight. The real user
        // bubble (identical text) replaces it once the turn actually starts.
        payload.startupPreviewMessage = prompt;
        payload.onThreadStarted = onThreadStarted;
        payload.outputSchema = outputSchema;
        payload.planMode = planMode;
        open(payload, NEW_ID_PREFIX + NEW_COUNTER.incrementAndGet());
    }

    /**
     * Opens a fresh conversation with an immediate prompt preview while its thread is created,
     * then sends the prompt as the first turn.
     */
    public static void openNewWithPromptPreview(final String title,
            final ThreadStartParams startParams, final String prompt, final boolean planMode) {
        final Payload payload = new Payload();
        payload.title = title;
        payload.startParams = startParams;
        payload.initialMessage = prompt;
        payload.startupPreviewMessage = prompt;
        payload.planMode = planMode;
        open(payload, NEW_ID_PREFIX + NEW_COUNTER.incrementAndGet());
    }

    /** Opens a fresh conversation and leaves {@code prompt} editable in its composer. */
    public static void openNewWithDraft(final String title, final ThreadStartParams startParams,
            final String prompt, final boolean planMode) {
        final Payload payload = new Payload();
        payload.title = title;
        payload.startParams = startParams;
        payload.draftMessage = prompt;
        payload.planMode = planMode;
        open(payload, NEW_ID_PREFIX + NEW_COUNTER.incrementAndGet());
    }

    /**
     * Tab for a resumed conversation. If the conversation is already open
     * (view or standalone window), it is focused instead.
     */
    public static void openThread(final CodexThread thread, final List<ThreadItem> items) {
        if (thread == null || thread.id() == null) {
            return;
        }
        final ChatPeer existing = CodexPlugin.getDefault().session().chatFor(thread.id());
        if (existing != null) {
            existing.focus();
            return;
        }
        final Payload payload = new Payload();
        payload.title = ConversationLabels.threadLabel(thread);
        payload.thread = thread;
        payload.items = items;
        open(payload, "thread-" + sanitize(thread.id()));
    }

    /**
     * Forks {@code threadId} ({@code thread/fork}) and opens the copy in a new
     * tab. Runs the blocking calls on the session executor. Callable from the UI
     * thread.
     */
    public static void forkAndOpen(final String threadId) {
        if (threadId == null) {
            return;
        }
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final CodexThread forked = session.client().threads().fork(threadId);
                    if (forked == null || forked.id() == null) {
                        return;
                    }
                    final CodexThread full = session.client().threads().read(forked.id(), true);
                    final List<ThreadItem> items = collectItems(full);
                    final CodexThread resumed = session.client().threads().resume(forked.id(), null);
                    final CodexThread target = resumed != null ? resumed : full;
                    session.display().asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            openThread(target, items);
                        }
                    });
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Unable to fork the conversation", ex);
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

    /** UI thread only. */
    private static void open(final Payload payload, final String secondaryId) {
        openClickMillis = System.currentTimeMillis();
        final IWorkbenchPage page = activePage(PlatformUI.getWorkbench().getActiveWorkbenchWindow(),
                PlatformUI.getWorkbench().getWorkbenchWindows());
        if (page == null) {
            CodexPlugin.log(IStatus.WARNING, "Cannot open a Codex conversation: no workbench page is available", null);
            MessageDialog.openWarning(org.eclipse.swt.widgets.Display.getCurrent().getActiveShell(),
                    "Codex conversation", "Open an Eclipse perspective, then try New Conversation again.");
            return;
        }
        synchronized (PENDING) {
            PENDING.put(secondaryId, payload);
        }
        try {
            final IViewPart view = page.showView(VIEW_ID, secondaryId, IWorkbenchPage.VIEW_ACTIVATE);
            logStage("showView returned");
            CodexViewPlacement.placeInCodexStack(view);
            logStage("placeInCodexStack returned");
            page.activate(view);
            logStage("conversation activated after placement");
        } catch (final PartInitException | RuntimeException ex) {
            synchronized (PENDING) {
                PENDING.remove(secondaryId);
            }
            CodexPlugin.log(IStatus.ERROR, "Unable to open the conversation view", ex);
            MessageDialog.openError(page.getWorkbenchWindow().getShell(), "Codex conversation",
                    "Unable to open the conversation. See Window > Show View > Error Log for details.");
        }
    }

    /** macOS menu/restore events may temporarily have no active workbench window. */
    static IWorkbenchPage activePage(final IWorkbenchWindow active, final IWorkbenchWindow[] windows) {
        if (active != null && active.getActivePage() != null) { return active.getActivePage(); }
        for (final IWorkbenchWindow candidate : windows) {
            if (candidate != null && candidate.getActivePage() != null) { return candidate.getActivePage(); }
        }
        return null;
    }

    static Payload consume(final String secondaryId) {
        if (secondaryId == null) {
            return null;
        }
        synchronized (PENDING) {
            return PENDING.remove(secondaryId);
        }
    }

    /** Secondary view ids must not contain ':'. */
    private static String sanitize(final String threadId) {
        final StringBuilder out = new StringBuilder(threadId.length());
        for (int i = 0; i < threadId.length(); i++) {
            final char c = threadId.charAt(i);
            out.append(Character.isLetterOrDigit(c) || c == '-' || c == '_' ? c : '_');
        }
        return out.toString();
    }
}
