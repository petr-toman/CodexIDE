package org.codexide;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.codexide.audio.AudioTranscriptionPreferences;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.InputItem;
import org.codexide.codex.model.ThreadItem;
import org.codexide.json.JSONObject;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.plugin.AbstractUIPlugin;

/** Exercises real SWT widgets with large persisted histories and streamed data. */
public final class PerformanceUiTests {
    private static Object field(final Object target, final String name) throws ReflectiveOperationException {
        final Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static ThreadItem answer(final String id, final String text) {
        return ThreadItem.fromJson(new JSONObject().put("type", "agentMessage").put("id", id).put("text", text));
    }

    private static void check(final boolean value, final String message) {
        RegressionTests.require(value, message);
    }

    public static void main(final String[] args) throws Exception {
        final Display display = new Display();
        final Field singleton = CodexPlugin.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        final Object oldPlugin = singleton.get(null);
        final var plugin = new CodexPlugin();
        final var store = new AttachmentRequestUiTests.MemoryStore();
        ConversationPreferences.initialize(store);
        AudioTranscriptionPreferences.initializeDefaults(store);
        final Field prefs = AbstractUIPlugin.class.getDeclaredField("preferenceStore");
        prefs.setAccessible(true);
        prefs.set(plugin, store);
        singleton.set(null, plugin);
        try (final var server = new RecoveryTests.Server()) {
            final var session = new CodexUiSession(display, sink -> server.client);
            try {
                final var connected = new CountDownLatch(1);
                session.connectAsync(error -> { if (error == null) { connected.countDown(); } });
                check(connected.await(8, TimeUnit.SECONDS), "fake app-server starts");
                final long start = System.nanoTime();
                final long initialHeap = usedHeap();
                final List<Shell> shells = new ArrayList<>();
                try {
                    for (int chatIndex = 0; chatIndex < 3; chatIndex++) {
                        final Shell shell = new Shell(display);
                        shells.add(shell);
                        shell.setSize(850, 620);
                        shell.setLayout(new FillLayout());
                        final var chat = new CodexChatComposite(shell, session);
                        final List<ThreadItem> items = new ArrayList<>();
                        for (int index = 0; index < 550; index++) {
                            items.add(answer("history-" + index, "**Response** " + index));
                        }
                        chat.bindThread(CodexThread.fromJson(new JSONObject().put("id", "perf-" + chatIndex)), items);
                        shell.layout(true, true);

                        int widgets = chat.history.getContent().getChildren().length;
                        check(widgets <= 164, "native transcript remains bounded during restore: " + widgets);
                        check(((List<?>) field(chat, "olderTranscript")).size() == 502, "older messages remain available separately");

                        final String longAnswer = ("WRITE 'example'.\n").repeat(8_000);
                        chat.handleItemStarted(answer("live", ""));
                        for (int burst = 0; burst < 190; burst++) {
                            chat.bufferDelta("live", longAnswer.substring(0, 1024));
                            chat.bufferDelta("synthetic-" + burst, longAnswer.substring(0, 4096));
                        }
                        check((int) field(chat, "pendingDeltaChars") <= 4 * ChatBubble.MAX_PREVIEW_CHARS, "bounded pending bytes across item ids");
                        // The unrelated synthetic ids model ingress pressure. Retire the registered item
                        // from the same stream and verify its authoritative final preview.
                        final Object lock = field(chat, "deltaLock");
                        synchronized (lock) {
                            final var deltas = (java.util.Map<?, ?>) field(chat, "pendingDeltas");
                            deltas.keySet().removeIf(id -> !"live".equals(id));
                        }
                        chat.flushDeltas();
                        chat.handleItemCompleted(answer("live", longAnswer));
                        widgets = chat.history.getContent().getChildren().length;
                        check(widgets <= 164, "completed live item archives the oldest native bubble");
                        check((int) field(chat, "pendingDeltaChars") == 0, "flush resets the pending budget");
                        check(ChatBubble.preview(longAnswer).contains("Preview truncated"), "oversized answer has an explicit preview limit");

                        final CTabFolder tabs = (CTabFolder) field(chat, "topTabs");
                        final CTabItem changes = (CTabItem) field(chat, "changesTab");
                        chat.updateDiff(new JSONObject().put("diff", "+ change\n".repeat(40_000)));
                        check((boolean) field(chat, "diffTruncated"), "oversized diff skips the compare renderer");
                        tabs.setSelection(changes);
                        tabs.notifyListeners(SWT.Selection, new Event());
                        check(((org.eclipse.swt.custom.StyledText) field(chat, "diffText")).getText().contains("Preview truncated"),
                                "large diff is restricted to a plain preview");
                        if (chatIndex == 0) {
                            verifyFileReferences(chat);
                            verifyScrolling(display);
                            verifyMcpDiagnostics(display, shell, session, server);
                        }
                        while (display.readAndDispatch()) { }
                    }
                    System.out.printf("PASS: three SWT chats, 1,650 restored items, bounded streaming and diffs (%d ms, heap delta %.1f MiB)%n",
                            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), (usedHeap() - initialHeap) / 1048576.0);
                } finally {
                    for (final Shell shell : shells) { if (!shell.isDisposed()) { shell.dispose(); } }
                }
            } finally {
                session.close();
            }
        } finally {
            singleton.set(null, oldPlugin);
            display.dispose();
        }
    }

    private static void verifyScrolling(final Display display) throws Exception {
        final Shell shell = new Shell(display);
        try {
            shell.setLayout(new FillLayout());
            shell.setSize(570, 340);
            final var bg = display.getSystemColor(SWT.COLOR_LIST_BACKGROUND);
            final var fg = display.getSystemColor(SWT.COLOR_LIST_FOREGROUND);
            final var history = new ChatHistoryPanel(shell, bg, fg, bg, fg, bg, fg);
            history.showLoadingStatus("Loading conversation…");
            shell.open();
            history.showLoadingStatus(null);
            final String response = "WRITE 'example ABAP line'.\n".repeat(700);
            final ChatBubble restored = history.addBubble(ChatBubble.Kind.AGENT, response, false);
            final var body = (org.eclipse.swt.custom.StyledText) field(restored, "textWidget");
            final var scroller = (org.eclipse.swt.custom.ScrolledComposite) field(history, "scroller");
            history.reflowSoon(null, true);
            pump(display, () -> scroller.getOrigin().y > 500);
            check(body.getVerticalBar() == null, "the restored message body does not intercept scrolling");
            final int bottom = scroller.getOrigin().y;
            final Event wheel = new Event();
            wheel.count = 4;
            body.notifyListeners(SWT.MouseVerticalWheel, wheel);
            final int reviewed = scroller.getOrigin().y;
            check(reviewed < bottom, "wheel over a restored response scrolls the transcript");

            final ChatBubble live = history.addBubble(ChatBubble.Kind.AGENT, "", false);
            live.appendText(response);
            history.reflowSoon(null, true);
            pump(display, () -> scroller.getMinHeight() > bottom * 1.5);
            check(scroller.getOrigin().y == reviewed, "streaming preserves a user-selected scroll position");
            final var liveBody = (org.eclipse.swt.custom.StyledText) field(live, "textWidget");
            final Event down = new Event();
            down.count = -4;
            liveBody.notifyListeners(SWT.MouseVerticalWheel, down);
            check(scroller.getOrigin().y > reviewed, "wheel over a newly streamed response scrolls the transcript");
            shell.setSize(420, 360);
            live.setFinalText(response + "Completed.");
            history.reflowSoon(live, true);
            pump(display, () -> scroller.getMinHeight() > scroller.getClientArea().height);
            check(scroller.getMinWidth() == 0, "the scrollbar does not depend on a horizontal layout minimum");
        } finally {
            shell.dispose();
        }
    }

    private static void verifyFileReferences(final CodexChatComposite chat) throws Exception {
        final Path first = Path.of("src A", "same.abap").toAbsolutePath();
        final Path second = Path.of("src B", "same.abap").toAbsolutePath();
        final String input = "@{" + first.toUri().toASCIIString() + "} @{" + second.toUri().toASCIIString() + "} ";
        final Method method = CodexChatComposite.class.getDeclaredMethod("buildInput", String.class, List.class);
        method.setAccessible(true);
        final List<?> items = (List<?>) method.invoke(chat, input, List.of());
        check(items.size() == 2, "both same-named files become independent input references");
        check(((InputItem) items.get(0)).toJson().optString("path", "").equals(first.toString()), "first file retains its path");
        check(((InputItem) items.get(1)).toJson().optString("path", "").equals(second.toString()), "second file retains its path");
    }

    private static void verifyMcpDiagnostics(final Display display, final Shell shell,
            final CodexUiSession session, final RecoveryTests.Server server) throws Exception {
        server.responses.put("mcpServerStatus/list", new JSONObject("""
                {"data":[{"name":"sap_adt","runtimeStatus":"connected","authStatus":"bearerToken",
                  "tools":{"abap_lists_destinations":{}}}]}
                """));
        server.responses.put("mcpServer/tool/call", new JSONObject("{\"isError\":false,\"content\":[]}"));
        final McpDiagnosticsDialog dialog = new McpDiagnosticsDialog(shell, session, "perf-0");
        dialog.create();
        try {
            final var test = (org.eclipse.swt.widgets.Button) field(dialog, "test");
            final var status = (org.eclipse.swt.widgets.Label) field(dialog, "status");
            pump(display, test::isEnabled);
            test.notifyListeners(SWT.Selection, new Event());
            pump(display, () -> status.getText().contains("SAP MCP read succeeded"));
            final var request = server.waitFor("mcpServer/tool/call").optJSONObject("params");
            check("abap_lists_destinations".equals(request.optString("tool", "")), "probe uses only the SAP destination list");
            check("perf-0".equals(request.optString("threadId", "")), "probe is scoped to the selected chat");
        } finally {
            dialog.close();
        }
    }

    private static void pump(final Display display, final java.util.function.BooleanSupplier done) throws InterruptedException {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!done.getAsBoolean() && System.nanoTime() < deadline) {
            if (!display.readAndDispatch()) { Thread.sleep(5); }
        }
        check(done.getAsBoolean(), "SWT callback completed");
    }

    private static long usedHeap() {
        final Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }
}
