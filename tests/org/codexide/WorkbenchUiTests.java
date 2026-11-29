package org.codexide;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.e4.ui.model.application.ui.advanced.MPerspective;
import org.eclipse.e4.ui.model.application.ui.basic.MPart;
import org.eclipse.e4.ui.model.application.ui.basic.MPartStack;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.eclipse.jface.action.GroupMarker;
import org.eclipse.jface.action.ICoolBarManager;
import org.eclipse.jface.action.IMenuManager;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.IPageLayout;
import org.eclipse.ui.IPerspectiveFactory;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IViewReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.application.ActionBarAdvisor;
import org.eclipse.ui.application.IActionBarConfigurer;
import org.eclipse.ui.application.IWorkbenchConfigurer;
import org.eclipse.ui.application.IWorkbenchWindowConfigurer;
import org.eclipse.ui.application.WorkbenchAdvisor;
import org.eclipse.ui.application.WorkbenchWindowAdvisor;
import org.eclipse.ui.handlers.IHandlerService;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

/** A real Eclipse/OSGi workbench, real registered views/command handlers and an in-memory server. */
public final class WorkbenchUiTests implements IApplication {
    private static final String PERSPECTIVE = "org.codexide.workbench.tests.perspective";
    private static Throwable failure;
    private static boolean restoredRun;
    private static volatile Fixture server;
    private static final List<Fixture> fixtures = new CopyOnWriteArrayList<>();
    private static final AtomicReference<CountDownLatch> nextStartupGate = new AtomicReference<>();
    private static final AtomicBoolean failNextStartup = new AtomicBoolean();

    public static final class Perspective implements IPerspectiveFactory {
        @Override public void createInitialLayout(final IPageLayout layout) { layout.setEditorAreaVisible(true); }
    }

    private static final class Fixture implements AutoCloseable {
        final java.io.PipedInputStream incoming = new java.io.PipedInputStream(65536);
        final java.io.PipedOutputStream toClient = new java.io.PipedOutputStream(incoming);
        final java.io.PipedInputStream requests = new java.io.PipedInputStream(65536);
        final java.io.PipedOutputStream fromClient = new java.io.PipedOutputStream(requests);
        final org.codexide.codex.CodexHarnessClient client = org.codexide.codex.CodexHarnessClient.attach(incoming, fromClient);
        final AtomicInteger starts = new AtomicInteger();
        final AtomicInteger turns = new AtomicInteger();
        final AtomicInteger resumes = new AtomicInteger();
        Fixture(final CountDownLatch startupGate) throws java.io.IOException {
            final Thread thread = new Thread(() -> {
                try {
                    final var reader = new java.io.BufferedReader(new java.io.InputStreamReader(requests, java.nio.charset.StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        final JSONObject rpc = new JSONObject(line);
                        if (!rpc.has("id")) { continue; }
                        final String method = rpc.optString("method", "");
                        if ("initialize".equals(method) && startupGate != null) { startupGate.await(); }
                        if ("turn/start".equals(method)) { turns.incrementAndGet(); }
                        if ("thread/resume".equals(method)) { resumes.incrementAndGet(); }
                        final JSONObject result = new JSONObject();
                        if ("thread/start".equals(method)) {
                            result.put("thread", thread("new-test-" + starts.incrementAndGet()));
                        } else if ("thread/list".equals(method)) {
                            final JSONArray data = new JSONArray(); data.add(thread("existing-test")); result.put("data", data);
                        } else if ("thread/read".equals(method) || "thread/resume".equals(method)) {
                            final String id = rpc.optJSONObject("params").optString("threadId", "existing-test");
                            result.put("thread", thread(id));
                        }
                        if ("config/read".equals(method)) { result.put("config", new JSONObject("{\"model\":\"workbench-model\",\"model_reasoning_effort\":\"medium\"}")); }
                        final JSONObject response = new JSONObject(); response.put("id", rpc.opt("id")); response.put("result", result);
                        synchronized (toClient) {
                            toClient.write((response.toString() + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)); toClient.flush();
                        }
                    }
                } catch (final Exception ex) { /* Test shutdown closes the pipe. */ }
            }, "workbench-fake-app-server");
            thread.setDaemon(true); thread.start();
        }
        private static JSONObject thread(final String id) {
            final JSONObject result = new JSONObject("{\"id\":\"" + id + "\",\"name\":\"Test conversation\",\"status\":{\"type\":\"idle\"},\"turns\":[]}");
            if ("existing-test".equals(id)) {
                final var answer = new JSONObject().put("id", "stored-answer").put("type", "agentMessage")
                        .put("text", "| File | Status |\n| --- | --- |\n| stored.pdf | Verified |");
                final var turn = new JSONObject().put("id", "stored-turn").put("status", "completed")
                        .put("items", new JSONArray().put(0, answer));
                result.put("turns", new JSONArray().put(0, turn));
            }
            return result;
        }
        @Override public void close() throws Exception { client.close(); toClient.close(); }
    }

    @Override public Object start(final IApplicationContext context) throws Exception {
        final String[] args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
        restoredRun = java.util.Arrays.asList(args).contains("--restore-test");
        final Display display = PlatformUI.createDisplay();
        try {
            final Bundle host = FrameworkUtil.getBundle(CodexPlugin.class); host.start(Bundle.START_TRANSIENT);
            final CodexPlugin plugin = CodexPlugin.getDefault();
            plugin.getPreferenceStore().setValue(ConversationPreferences.REOPEN, false);
            final CodexUiSession session = new CodexUiSession(display, sink -> {
                if (failNextStartup.getAndSet(false)) { throw new java.io.IOException("Test startup failure"); }
                final Fixture next = new Fixture(nextStartupGate.getAndSet(null));
                fixtures.add(next); server = next; return next.client;
            });
            final Field field = CodexPlugin.class.getDeclaredField("session"); field.setAccessible(true); field.set(plugin, session);
            PlatformUI.createAndRunWorkbench(display, new WorkbenchAdvisor() {
                @Override public String getInitialWindowPerspectiveId() { return PERSPECTIVE; }
                @Override public void initialize(final IWorkbenchConfigurer configurer) { configurer.setSaveAndRestore(true); }
                @Override public WorkbenchWindowAdvisor createWorkbenchWindowAdvisor(final IWorkbenchWindowConfigurer configurer) {
                    return new WorkbenchWindowAdvisor(configurer) {
                        @Override public void preWindowOpen() { configurer.setInitialSize(new Point(1050, 750)); configurer.setShowCoolBar(true); }
                        @Override public ActionBarAdvisor createActionBarAdvisor(final IActionBarConfigurer bars) {
                            return new ActionBarAdvisor(bars) {
                                @Override protected void fillMenuBar(final IMenuManager menu) { menu.add(new GroupMarker("additions")); }
                                @Override protected void fillCoolBar(final ICoolBarManager bar) { bar.add(new GroupMarker("additions")); }
                            };
                        }
                    };
                }
                @Override public void postStartup() {
                    display.asyncExec(() -> {
                        try { exercise(display); }
                        catch (final Throwable ex) { failure = ex; ex.printStackTrace(); }
                        finally { PlatformUI.getWorkbench().close(); }
                    });
                }
            });
            if (failure != null) { return Integer.valueOf(1); }
            System.out.println("PASS: real workbench " + (restoredRun ? "restored" : "fresh") + " docking, command, history, close/reopen, connection toolbar and recovery");
            return IApplication.EXIT_OK;
        } finally { for (final Fixture fixture : fixtures) { fixture.close(); } display.dispose(); }
    }
    @Override public void stop() { }

    private static void pump(final Display display, final BooleanSupplier done, final String message) throws Exception {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            while (display.readAndDispatch()) { }
            if (done.getAsBoolean()) { return; }
            Thread.sleep(10);
        }
        throw new AssertionError(message);
    }
    private static List<IViewReference> chats(final IWorkbenchPage page) {
        return java.util.Arrays.stream(page.getViewReferences()).filter(ref -> ConversationView.ID.equals(ref.getId())).toList();
    }
    private static void requireVisible(final IWorkbenchPage page, final IViewPart view, final String message) {
        final MPart part = view.getSite().getService(MPart.class);
        final Control widget = (Control) part.getWidget();
        RegressionTests.require(page.isPartVisible(view) && widget != null && widget.isVisible()
                && widget.getSize().x > 0 && widget.getSize().y > 0, message + " (native widget must be visible with non-zero bounds)");
    }
    private static void openNew(final IWorkbenchWindow window, final Display display) throws Exception {
        final IWorkbenchPage page = window.getActivePage();
        final int before = chats(page).size(), starts = server == null ? 0 : server.starts.get();
        window.getService(IHandlerService.class).executeCommand("org.codexide.open", null);
        pump(display, () -> chats(page).size() == before + 1 && server.starts.get() == starts + 1, "new command completes once");
        final IViewPart active = page.getActivePart() instanceof IViewPart view ? view : null;
        RegressionTests.require(active instanceof ConversationView, "new command activates the conversation");
        requireVisible(page, active, "new conversation is docked immediately");
    }
    private static void closeChats(final IWorkbenchPage page) {
        for (final IViewReference ref : chats(page)) { page.hideView(ref); }
    }
    private static MPartStack stack(final IWorkbenchWindow window) {
        final EModelService models = window.getService(EModelService.class);
        final MWindow modelWindow = window.getService(MWindow.class);
        final MPerspective perspective = models.getActivePerspective(modelWindow);
        final var stacks = models.findElements(perspective, "org.codexide.viewStack", MPartStack.class, null);
        if (!stacks.isEmpty()) { return stacks.get(0); }
        for (final MPartStack candidate : models.findElements(perspective, null, MPartStack.class, null)) {
            for (final var child : candidate.getChildren()) {
                if (child.getElementId() != null && child.getElementId().startsWith(ConversationView.ID)) { return candidate; }
            }
        }
        return null;
    }
    private static void exercise(final Display display) throws Exception {
        final IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        final IWorkbenchPage page = window.getActivePage();
        closeChats(page);
        if (restoredRun) {
            final MPartStack restored = stack(window);
            RegressionTests.require(restored != null && !restored.isVisible() && !restored.isToBeRendered(),
                    "second process restores the saved hidden Codex container");
        }
        openNew(window, display);
        closeChats(page);
        final MPartStack hidden = stack(window);
        RegressionTests.require(hidden != null, "placement created the shared stack");
        hidden.setVisible(false); hidden.setToBeRendered(false);
        openNew(window, display);
        openNew(window, display);
        final ToolItem toolbarNew = findNewTool(window.getShell());
        RegressionTests.require(toolbarNew != null && toolbarNew.getImage() != null, "main toolbar has the new-conversation action");
        RegressionTests.require(toolbarNew.getImage().getBounds().width == 16 && toolbarNew.getImage().getBounds().height == 16,
                "main toolbar uses the same logical 16px HiDPI icon as view toolbars");
        final int previous = chats(page).size(), starts = server.starts.get();
        toolbarNew.notifyListeners(SWT.Selection, new Event());
        pump(display, () -> chats(page).size() == previous + 1 && server.starts.get() == starts + 1, "toolbar starts exactly one visible conversation");
        requireVisible(page, (IViewPart) page.getActivePart(), "toolbar opens a visible conversation");
        connectionToolbar(window, display);
        closeChats(page);

        final IViewPart history = page.showView(ConversationHistoryView.ID);
        pump(display, () -> history.getSite().getService(MPart.class).getWidget() != null, "history materializes");
        final Table table = findTable((Composite) history.getSite().getService(MPart.class).getWidget());
        pump(display, () -> table.getItemCount() > 0, "history loads fake stored conversation");
        table.setSelection(0);
        final Event doubleClick = new Event(); doubleClick.item = table.getItem(0);
        table.notifyListeners(SWT.DefaultSelection, doubleClick);
        pump(display, () -> !chats(page).isEmpty(), "double-click history opens a conversation");
        requireVisible(page, (IViewPart) page.getActivePart(), "history conversation is visible");
        final var historyChat = (CodexChatComposite) field(page.getActivePart(), "chat");
        final var restoredBubbles = (java.util.Map<?, ?>) field(historyChat, "bubblesById");
        final var restoredAnswer = (ChatBubble) restoredBubbles.get("stored-answer");
        RegressionTests.require(restoredAnswer != null
                && !((java.util.List<?>) field(restoredAnswer, "tableSections")).isEmpty(),
                "restored conversation renders the stored table");
        openNew(window, display);
        closeChats(page); page.hideView(history);
        // Persist the exact hidden-container case, then test it in a separate workbench process.
        final MPartStack saved = stack(window);
        if (saved != null) { saved.setVisible(false); saved.setToBeRendered(false); }
    }
    private static Object field(final Object target, final String name) throws Exception {
        final Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(target);
    }
    private static ToolItem findActionTool(final Composite parent, final CodexConnectionAction action) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof ToolBar toolbar) {
                for (final ToolItem item : toolbar.getItems()) {
                    if (item.getData() instanceof org.eclipse.jface.action.ActionContributionItem contribution
                            && contribution.getAction() == action) { return item; }
                }
            }
            if (child instanceof Composite nested) { final ToolItem found = findActionTool(nested, action); if (found != null) { return found; } }
        }
        return null;
    }
    private static void connectionToolbar(final IWorkbenchWindow window, final Display display) throws Exception {
        final IWorkbenchPage page = window.getActivePage();
        final ConversationView view = (ConversationView) page.getActivePart();
        final CodexChatComposite chat = (CodexChatComposite) field(view, "chat");
        final CodexConnectionAction action = chat.connectionAction();
        final org.eclipse.swt.widgets.Label hint = (org.eclipse.swt.widgets.Label) field(chat, "modeHint");
        RegressionTests.require(Boolean.TRUE.equals(hint.getData("org.eclipse.e4.ui.css.disabled"))
                && hint.getForeground().equals(chat.history.getInfoForeground()), "Eclipse CSS preserves the quiet mode hint tint");
        RegressionTests.require(field(chat, "connectionLabel") == null && field(chat, "reconnectButton") == null,
                "Eclipse chat has no redundant connection strip or Reconnect button");
        RegressionTests.require(view.getViewSite().getActionBars().getToolBarManager().find(CodexConnectionAction.ID) != null,
                "connection action belongs to the real view toolbar next to New/Stop");
        final ToolItem item = findActionTool(window.getShell(), action);
        RegressionTests.require(item != null && item.getParent().isVisible() && item.getImage() != null
                && item.getImage().getBounds().width == 16, "connection icon is rendered in the active toolbar at logical 16px");
        pump(display, () -> item.getToolTipText().contains("Connected · ready"), "ready status reaches the native toolbar tooltip");
        final String preview = System.getenv("CODEXIDE_WORKBENCH_PREVIEW");
        if (preview != null && !preview.isBlank()) {
            final var shell = window.getShell(); shell.layout(true, true);
            final var image = new org.eclipse.swt.graphics.Image(display, shell.getClientArea().width, shell.getClientArea().height);
            final var gc = new org.eclipse.swt.graphics.GC(shell);
            try {
                gc.copyArea(image, 0, 0);
                final var loader = new org.eclipse.swt.graphics.ImageLoader();
                loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData() };
                loader.save(preview, SWT.IMAGE_PNG);
            } finally { gc.dispose(); image.dispose(); }
        }
        final int historyCount = chat.history.getContent().getChildren().length;
        chat.updateThreadStatusOnUi(org.codexide.codex.model.ThreadStatus.fromJson(new JSONObject("{\"type\":\"active\"}")));
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.WORKING
                && item.getToolTipText().contains("working"), "working state is visible through tooltip and distinct icon");
        final var animatedFrame = action.getImageDescriptor();
        pump(display, () -> action.getImageDescriptor() != animatedFrame && item.getImage() != null,
                "visible working toolbar animates without asking app-server");
        final CodexChatComposite other = chats(page).stream().map(ref -> (ConversationView) ref.getView(false))
                .filter(candidate -> candidate != null && candidate != view)
                .map(candidate -> {
                    try { return (CodexChatComposite) field(candidate, "chat"); }
                    catch (final Exception e) { throw new AssertionError(e); }
                }).findFirst().orElseThrow();
        final var activeStatus = org.codexide.codex.model.ThreadStatus.fromJson(new JSONObject("{\"type\":\"active\"}"));
        final var idleStatus = org.codexide.codex.model.ThreadStatus.fromJson(new JSONObject("{\"type\":\"idle\"}"));
        chat.updateThreadStatusOnUi(idleStatus);
        other.updateThreadStatusOnUi(activeStatus);
        final int beforeCancel = fixtures.size();
        final boolean[] confirmationShown = {false};
        display.timerExec(100, () -> {
            for (final org.eclipse.swt.widgets.Shell shell : display.getShells()) {
                if ("Reconnect Codex?".equals(shell.getText()) && shell.isVisible()) {
                    confirmationShown[0] = true;
                    shell.close();
                    return;
                }
            }
        });
        action.run();
        RegressionTests.require(confirmationShown[0] && fixtures.size() == beforeCancel,
                "cancelled reconnect protects a running task in another conversation");
        other.updateThreadStatusOnUi(idleStatus);
        chat.updateThreadStatusOnUi(activeStatus);
        chat.onWaitingForUser(true);
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.WAITING
                && item.getToolTipText().contains("waiting for your decision"), "approval waiting state is preserved");
        chat.onWaitingForUser(false);
        chat.updateThreadStatusOnUi(org.codexide.codex.model.ThreadStatus.fromJson(new JSONObject("{\"type\":\"systemError\"}")));
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.ERROR
                && item.getToolTipText().contains("conversation error"), "conversation errors remain distinct from a transport failure");
        chat.updateThreadStatusOnUi(org.codexide.codex.model.ThreadStatus.fromJson(new JSONObject("{\"type\":\"idle\"}")));
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.READY, "ready state restored");
        RegressionTests.require(chat.history.getContent().getChildren().length == historyCount,
                "status changes update the toolbar rather than adding history rows");
        final org.eclipse.swt.widgets.Text input = (org.eclipse.swt.widgets.Text) field(chat, "input");
        input.setText("unsent draft survives reconnect");
        final int viewCount = chats(page).size(), fixtureCount = fixtures.size();
        final CountDownLatch gate = new CountDownLatch(1); nextStartupGate.set(gate);
        item.notifyListeners(SWT.Selection, new Event());
        pump(display, () -> fixtures.size() == fixtureCount + 1 && !item.getEnabled(), "toolbar click starts a reconnect and disables itself");
        RegressionTests.require(action.status().indicator() == CodexConnectionAction.Indicator.CONNECTING
                && item.getToolTipText().contains("please wait"), "connecting status is visible while initialization is held");
        action.run(); item.notifyListeners(SWT.Selection, new Event());
        RegressionTests.require(fixtures.size() == fixtureCount + 1, "repeated activation while reconnecting is ignored");
        gate.countDown();
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.READY && item.getEnabled()
                && server.resumes.get() == viewCount, "reconnect resumes all open conversations and restores the ready icon");
        RegressionTests.require(chats(page).size() == viewCount && server.starts.get() == 0 && server.turns.get() == 0,
                "reconnect neither creates replacement threads nor replays user turns");
        RegressionTests.require(input.getText().equals("unsent draft survives reconnect"), "reconnect preserves the composer draft");
        final Fixture disconnected = server; disconnected.client.close();
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.ERROR
                && item.getToolTipText().contains("Connection interrupted"), "transport closure reaches the red toolbar indicator");
        failNextStartup.set(true); item.notifyListeners(SWT.Selection, new Event());
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.ERROR && item.getEnabled(),
                "failed reconnect exposes a retryable error state");
        item.notifyListeners(SWT.Selection, new Event());
        pump(display, () -> action.status().indicator() == CodexConnectionAction.Indicator.READY && item.getEnabled()
                && server != disconnected, "toolbar can recover after a failed restart");
        RegressionTests.require(input.getText().equals("unsent draft survives reconnect") && server.turns.get() == 0,
                "error and retry keep the draft without submitting it");
        input.setText("");
        System.out.println("PASS: actual connection toolbar, all status tooltips, restart gating, EOF/failure recovery, all-view resume and no message replay");
    }
    private static ToolItem findNewTool(final Composite parent) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof ToolBar toolbar) {
                for (final ToolItem item : toolbar.getItems()) {
                    if ("New Codex conversation".equals(item.getToolTipText())) { return item; }
                }
            }
            if (child instanceof Composite nested) { final ToolItem found = findNewTool(nested); if (found != null) { return found; } }
        }
        return null;
    }
    private static Table findTable(final Composite parent) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof Table table) { return table; }
            if (child instanceof Composite nested) { final Table table = findTable(nested); if (table != null) { return table; } }
        }
        return null;
    }
}
