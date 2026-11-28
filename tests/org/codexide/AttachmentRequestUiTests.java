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
        final JSONArray items = request.optJSONObject("params").optJSONArray("input");
        RegressionTests.require(items != null && items.size() == (imageOnly ? 1 : 2), "attachment and text are present on the wire");
        final JSONObject first = items.optJSONObject(0);
        RegressionTests.require("localImage".equals(first.optString("type", ""))
                && image.toString().equals(first.optString("path", "")), "localImage carries the exact selected path");
        if (!imageOnly) { RegressionTests.require("text".equals(items.optJSONObject(1).optString("type", "")), "prompt accompanies the image"); }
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
            RegressionTests.require(attach.getToolTipText().contains("image"), "existing image-only capability remains explicit");
            final List<String> attached = (List<String>) field(chat, "attachedImages");
            final byte[] png = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aJ9kAAAAASUVORK5CYII=");
            final Path first = Files.write(dir.resolve("first image.png"), png);
            final Path second = Files.write(dir.resolve("second image.png"), png);
            shell.open(); shell.layout(true, true);

            // This is the state populated by the existing file chooser / clipboard path.
            attached.add(first.toString()); invoke(chat, "refreshAttachments"); input.setText("Describe the image");
            send.notifyListeners(SWT.Selection, new Event());
            final JSONObject start = request(display, server, "turn/start"); hasImage(start, first, false);
            RegressionTests.require(attached.isEmpty(), "composer clears after creating the outgoing snapshot");
            pump(display, () -> chat.currentTurnId != null);

            attached.add(second.toString()); invoke(chat, "refreshAttachments"); input.setText("Check this second image");
            send.notifyListeners(SWT.Selection, new Event());
            hasImage(request(display, server, "turn/steer"), second, false);
            hasImage(start, first, false);

            // Queue an image-only message while the turn is running, then let it drain.
            attached.add(first.toString()); invoke(chat, "refreshAttachments"); input.setText("");
            final Event queued = new Event(); queued.stateMask = SWT.MOD1;
            send.notifyListeners(SWT.Selection, queued);
            chat.setTurnInProgressOnUi(false);
            hasImage(request(display, server, "turn/start"), first, true);
            shell.dispose(); RegressionTests.require(icon.isDisposed(), "view owns and releases the icon");
            System.out.println("PASS: actual chat sends image input in turn/start, turn/steer and queued image-only requests");
        } finally {
            if (!shell.isDisposed()) { shell.dispose(); }
            session.close(); server.close(); singleton.set(null, previous); PlanStepIcons.dispose(); display.dispose();
            try (var files = Files.list(dir)) { for (final Path path : files.toList()) { Files.delete(path); } }
            Files.delete(dir);
        }
    }
}
