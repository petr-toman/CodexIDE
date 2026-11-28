package org.codexide;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.codexide.audio.AudioTranscriptionPreferences;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.codexide.codex.model.ThreadStatus;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.CodexThread;
import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

/** Real chat Send/queue actions against the fake app-server; inspect actual JSON-RPC requests. */
public final class AttachmentRequestUiTests {
    private static final class MemoryStore extends ScopedPreferenceStore {
        private final PreferenceStore values = new PreferenceStore();
        MemoryStore() { super(null, "codexide-attachment-test"); }
        @Override public boolean getBoolean(String n) { return values.getBoolean(n); }
        @Override public int getInt(String n) { return values.getInt(n); }
        @Override public String getString(String n) { return values.getString(n); }
        @Override public void setValue(String n, boolean v) { values.setValue(n, v); }
        @Override public void setValue(String n, int v) { values.setValue(n, v); }
        @Override public void setValue(String n, String v) { values.setValue(n, v); }
        @Override public void setDefault(String n, boolean v) { values.setDefault(n, v); }
        @Override public void setDefault(String n, int v) { values.setDefault(n, v); }
        @Override public void setDefault(String n, String v) { values.setDefault(n, v); }
        @Override public void addPropertyChangeListener(IPropertyChangeListener l) { values.addPropertyChangeListener(l); }
        @Override public void removePropertyChangeListener(IPropertyChangeListener l) { values.removePropertyChangeListener(l); }
        @Override public void save() { }
    }
    private static Object field(final Object target, final String name) throws Exception {
        final Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    private static void invoke(final Object target, final String name) throws Exception {
        final Method method = target.getClass().getDeclaredMethod(name); method.setAccessible(true); method.invoke(target);
    }
    private static void pump(final Display display, final BooleanSupplier done) throws Exception {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!done.getAsBoolean() && System.nanoTime() < end) {
            if (!display.readAndDispatch()) { Thread.sleep(5); }
        }
        RegressionTests.require(done.getAsBoolean(), "UI operation completed");
    }
    private static JSONObject request(final Display display, final RecoveryTests.Server server, final String method) throws Exception {
        final JSONObject[] found = new JSONObject[1];
        pump(display, () -> {
            JSONObject next;
            while ((next = server.requests.poll()) != null) {
                if (method.equals(next.optString("method", ""))) { found[0] = next; break; }
            }
            return found[0] != null;
        });
        return found[0];
    }
    private static void hasImage(final JSONObject request, final Path image, final boolean imageOnly) {
        hasAttachments(request, List.of(image), imageOnly);
    }
    private static void hasAttachments(final JSONObject request, final List<Path> paths, final boolean filesOnly) {
        final JSONArray items = request.optJSONObject("params").optJSONArray("input");
        RegressionTests.require(items != null && items.size() == paths.size() + (filesOnly ? 0 : 1), "attachments and text are present on the wire");
        for (int i = 0; i < paths.size(); i++) {
            final JSONObject file = items.optJSONObject(i);
            RegressionTests.require("localImage".equals(file.optString("type", ""))
                    && paths.get(i).toString().equals(file.optString("path", "")), "localImage keeps the existing exact local path for every file type");
        }
        if (!filesOnly) { RegressionTests.require("text".equals(items.optJSONObject(paths.size()).optString("type", "")), "prompt accompanies the files"); }
    }
    @SuppressWarnings("unchecked")
    public static void main(final String[] args) throws Exception {
        final Display display = new Display(); final Shell shell = new Shell(display);
        shell.setSize(750, 700); shell.setLayout(new FillLayout());
        final Field singleton = CodexPlugin.class.getDeclaredField("instance"); singleton.setAccessible(true);
        final Object previous = singleton.get(null);
        final CodexPlugin plugin = new CodexPlugin();
        final MemoryStore store = new MemoryStore(); ConversationPreferences.initialize(store);
        AudioTranscriptionPreferences.initializeDefaults(store);
        final Field preferences = AbstractUIPlugin.class.getDeclaredField("preferenceStore"); preferences.setAccessible(true);
        preferences.set(plugin, store); singleton.set(null, plugin);
        final RecoveryTests.Server server = new RecoveryTests.Server();
        final CodexUiSession session = new CodexUiSession(display, sink -> server.client);
        final Path dir = Files.createTempDirectory("codexide image request ");
        try {
            final AtomicBoolean connected = new AtomicBoolean();
            session.connectAsync(error -> { if (error != null) { throw new AssertionError(error); } connected.set(true); });
            pump(display, connected::get);
            final CodexChatComposite chat = new CodexChatComposite(shell, session);
            // Supply an established thread without a real account/workbench startup.
            chat.threadId = "attachment-test-thread";
            final Method available = CodexChatComposite.class.getDeclaredMethod("setComposerAvailableOnUi", boolean.class);
            available.setAccessible(true); available.invoke(chat, true);
            final Text input = (Text) field(chat, "input");
            final Button send = (Button) field(chat, "sendButton");
            final ToolItem attach = (ToolItem) field(chat, "attachButton");
            final Image icon = attach.getImage();
            RegressionTests.require(icon != null && !icon.isDisposed() && attach.getText().isEmpty(), "paperclip replaces plus without replacing its action");
            RegressionTests.require(attach.getToolTipText().startsWith("Attach local files"), "paperclip describes local files rather than image-only input");
            final List<String> attached = (List<String>) field(chat, "attachedImages");
            final byte[] png = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aJ9kAAAAASUVORK5CYII=");
            final Path first = Files.write(dir.resolve("first image.png"), png);
            final Path second = Files.write(dir.resolve("second image.png"), png);
            final Path csv = Files.writeString(dir.resolve("příloha with spaces.csv"), "contract,amount\n123,1250\n");
            final Path pdf = Files.writeString(dir.resolve("sample document.pdf"), "%PDF-1.4\n%%EOF\n");
            shell.open(); shell.layout(true, true);

            final Label status = (Label) field(chat, "connectionLabel");
            final int historyCount = chat.history.getContent().getChildren().length;
            final UiListener listener = new UiListener(chat, session.client());
            for (int i = 0; i < 30; i++) {
                listener.onThreadStatusChanged(chat.threadId, ThreadStatus.fromJson(new JSONObject("{\"type\":\"active\"}")));
                listener.onThreadStatusChanged(chat.threadId, ThreadStatus.fromJson(new JSONObject("{\"type\":\"idle\"}")));
            }
            pump(display, () -> status.getText().equals("Connected · ready"));
            while (display.readAndDispatch()) { }
            RegressionTests.require(chat.history.getContent().getChildren().length == historyCount, "thread status updates a persistent indicator without growing the transcript");
            chat.updateThreadStatusOnUi(ThreadStatus.fromJson(new JSONObject("{\"type\":\"systemError\"}")));
            RegressionTests.require(status.getText().contains("conversation error"), "thread error remains visible in the indicator");
            chat.updateThreadStatusOnUi(ThreadStatus.fromJson(new JSONObject("{\"type\":\"idle\"}")));

            // This is the state populated by the existing file chooser / clipboard path.
            attached.add(first.toString()); invoke(chat, "refreshAttachments"); input.setText("Describe the image");
            send.notifyListeners(SWT.Selection, new Event());
            final JSONObject start = request(display, server, "turn/start"); hasImage(start, first, false);
            RegressionTests.require(attached.isEmpty(), "composer clears after creating the outgoing snapshot");
            pump(display, () -> chat.currentTurnId != null);

            attached.add(second.toString()); invoke(chat, "refreshAttachments"); input.setText("Check this second image");
            send.notifyListeners(SWT.Selection, new Event());
            hasImage(request(display, server, "turn/steer"), second, false);
            pump(display, send::getEnabled);
            hasImage(start, first, false);

            // Local CSV/PDF files use the unchanged transport, including multiple queued files.
            attached.add(csv.toString()); attached.add(pdf.toString());
            invoke(chat, "refreshAttachments"); input.setText("");
            final Label filesLabel = (Label) field(chat, "attachmentsLabel");
            RegressionTests.require(filesLabel.getText().contains("2 file(s)") && !filesLabel.getText().contains("image(s)"), "attachment band uses general file wording");
            RegressionTests.require(filesLabel.getToolTipText().contains(csv.toString()) && filesLabel.getToolTipText().contains(pdf.toString()), "local paths remain inspectable");
            final JSONObject saved = chat.snapshotState();
            final Composite restoredParent = new Composite(shell, SWT.NONE);
            restoredParent.setLayout(new FillLayout());
            final CodexChatComposite restored = new CodexChatComposite(restoredParent, session);
            restored.bindThread(CodexThread.fromJson(new JSONObject("{\"id\":\"restored-thread\",\"status\":{\"type\":\"idle\"}}")), List.of(
                    ThreadItem.fromJson(new JSONObject("{\"id\":\"old-question\",\"type\":\"userMessage\",\"content\":[{\"type\":\"text\",\"text\":\"Earlier question\"}]}")),
                    ThreadItem.fromJson(new JSONObject("{\"id\":\"old-command\",\"type\":\"commandExecution\",\"command\":\"echo old\",\"aggregatedOutput\":\"old output\",\"status\":\"completed\"}")),
                    ThreadItem.fromJson(new JSONObject("{\"id\":\"old-answer\",\"type\":\"agentMessage\",\"text\":\"**Earlier answer**\"}"))));
            restored.restoreChoices(saved);
            RegressionTests.require(((List<String>) field(restored, "attachedImages")).equals(List.of(csv.toString(), pdf.toString())), "a recreated chat restores both local file paths from the existing draft format");
            RegressionTests.require(((Label) field(restored, "attachmentsLabel")).getText().contains("2 file(s)"), "restored draft renders general attachment wording");
            RegressionTests.require(restored.history.getContent().getChildren().length >= 3, "existing conversation renders its messages and collapsed command history");
            restoredParent.dispose();
            final Event queued = new Event(); queued.stateMask = SWT.MOD1;
            send.notifyListeners(SWT.Selection, queued);
            chat.setTurnInProgressOnUi(false);
            hasAttachments(request(display, server, "turn/start"), List.of(csv, pdf), true);
            RegressionTests.require(status.getText().equals("Connected · working"), "starting the queued turn updates the persistent indicator");
            chat.onWaitingForUser(true);
            pump(display, () -> status.getText().contains("waiting for your decision"));
            chat.onWaitingForUser(false);
            pump(display, () -> status.getText().equals("Connected · working"));
            chat.setTurnInProgressOnUi(false);
            RegressionTests.require(status.getText().equals("Connected · ready"), "turn completion clears the busy state");
            shell.dispose(); RegressionTests.require(icon.isDisposed(), "view owns and releases the icon");
            System.out.println("PASS: chat construction, persistent status and unchanged local image/CSV/PDF requests in start, steer and queue");
        } finally {
            if (!shell.isDisposed()) { shell.dispose(); }
            session.close(); server.close(); singleton.set(null, previous); PlanStepIcons.dispose(); display.dispose();
            try (var files = Files.list(dir)) { for (final Path path : files.toList()) { Files.delete(path); } }
            Files.delete(dir);
        }
    }
}
