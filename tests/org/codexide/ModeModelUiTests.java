package org.codexide;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.codexide.audio.AudioTranscriptionPreferences;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.ReasoningEffort;
import org.codexide.json.JSONObject;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.*;
import org.eclipse.ui.plugin.AbstractUIPlugin;

/** Exercise the actual chat composer, mode controls and turn/start JSON without a paid model. */
@SuppressWarnings("unchecked")
public final class ModeModelUiTests {
    private static void check(boolean ok, String message) { RegressionTests.require(ok, message); }
    private static Object field(Object target, String name) throws Exception {
        final Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(target);
    }
    private static void call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        final Method m = target.getClass().getDeclaredMethod(name, types); m.setAccessible(true); m.invoke(target, args);
    }
    private static void pump(Display display, BooleanSupplier done) throws Exception {
        final long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(8);
        do {
            while (display.readAndDispatch()) { }
            if (done.getAsBoolean()) { return; }
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("UI action completed before timeout");
    }
    private static JSONObject request(Display display, RecoveryTests.Server server, String method) throws Exception {
        final JSONObject[] found = {null};
        pump(display, () -> {
            JSONObject r;
            while ((r = server.requests.poll()) != null) {
                if (method.equals(r.optString("method", ""))) { found[0] = r; break; }
            }
            return found[0] != null;
        });
        return found[0].optJSONObject("params");
    }
    private static void choose(CodexChatComposite chat, String model, ReasoningEffort effort) throws Exception {
        call(chat, "applyModelSelection", new Class<?>[]{String.class,String.class,ReasoningEffort.class}, model, model, effort);
        call(chat, "rememberChoices", new Class<?>[]{});
    }
    private static void mode(CodexChatComposite chat, int index) throws Exception {
        call(chat, "setMode", new Class<?>[]{int.class}, index);
    }
    private static void send(CodexChatComposite chat, String text) throws Exception {
        ((Text) field(chat,"input")).setText(text);
        ((Button) field(chat,"sendButton")).notifyListeners(SWT.Selection,new Event());
    }
    private static JSONObject turn(Display display, RecoveryTests.Server server, CodexChatComposite chat, String text) throws Exception {
        chat.setTurnInProgressOnUi(false); send(chat,text);
        final JSONObject params=request(display,server,"turn/start");
        pump(display, () -> chat.currentTurnId != null);
        return params;
    }
    private static void matches(JSONObject params, String model, String effort, String collaboration, String sandbox) {
        check(model.equals(params.optString("model", "")), "turn/start model is the resolved source, not the catalog recommendation or old thread model");
        check(effort.equals(params.optString("effort", "")), "effort resolves separately");
        final JSONObject c=params.optJSONObject("collaborationMode");
        check(collaboration.equals(c.optString("mode","")) && model.equals(c.optJSONObject("settings").optString("model","")), "collaboration mode uses the same model");
        check(sandbox.equals(params.optJSONObject("sandboxPolicy").optString("type","")), "mode permissions unchanged");
    }
    public static void main(String[] args) throws Exception {
        final Display display=new Display(); final Shell shell=new Shell(display);
        shell.setSize(950,760); shell.setLayout(new FillLayout());
        final Field singleton=CodexPlugin.class.getDeclaredField("instance"); singleton.setAccessible(true);
        final Object previous=singleton.get(null); final CodexPlugin plugin=new CodexPlugin();
        final var store=new AttachmentRequestUiTests.MemoryStore(); ConversationPreferences.initialize(store); AudioTranscriptionPreferences.initializeDefaults(store);
        final Field prefs=AbstractUIPlugin.class.getDeclaredField("preferenceStore"); prefs.setAccessible(true); prefs.set(plugin,store); singleton.set(null,plugin);
        final RecoveryTests.Server server=new RecoveryTests.Server();
        server.config=new JSONObject("{\"model\":\"from-cli-config\",\"model_reasoning_effort\":\"high\"}");
        final CodexUiSession session=new CodexUiSession(display,sink -> server.client);
        final Path cwd=Files.createTempDirectory("codexide-model-project-");
        try {
            final AtomicBoolean connected=new AtomicBoolean(); session.connectAsync(error -> { if(error!=null)throw new AssertionError(error);connected.set(true); });
            pump(display,connected::get);
            final CodexChatComposite chat=new CodexChatComposite(shell,session);
            final JSONObject t=new JSONObject(); t.put("id","model-test");t.put("cwd",cwd.toString());
            chat.bindThread(CodexThread.fromJson(t),List.of());
            shell.open();shell.layout(true,true);
            final Text input=(Text)field(chat,"input"); final ToolItem model=(ToolItem)field(chat,"modelItem");
            final ToolItem mode=(ToolItem)field(chat,"modeItem");
            pump(display,()->model.getText().contains("from-cli-config"));
            check(field(chat,"selectedModelId")==null,"resolving a CLI model must not turn inheritance into a saved explicit choice");
            check(model.getText().startsWith("CLI:") && model.getToolTipText().contains("effective CLI configuration"),"model and origin are visible");
            final Composite welcome=(Composite)field(chat.history,"welcome");
            input.setText("keep my draft");
            final List<String> attachments=(List<String>)field(chat,"attachedImages");
            attachments.add(cwd.resolve("local file.csv").toString());
            attachments.add(cwd.resolve("local file.pdf").toString());
            final int count=chat.history.getContent().getChildren().length;
            for(int i=0;i<4;i++) {
                mode(chat,i);
                check(input.getText().equals("keep my draft") && attachments.size()==2,"mode changes preserve drafts and local attachments");
                check(mode.getText().equals(ChatModeHelp.LABELS[i]),"mode label matches help");
                check(((Label)field(chat.history,"welcomeTitle")).getText().contains(ChatModeHelp.LABELS[i]),"empty-state help follows mode");
                check(welcome.getVisible(),"empty conversation shows mode help");
                check(input.getMessage().contains(ChatModeHelp.shortHint(i)),"input placeholder follows mode");
                check(((Label)field(chat,"modeHint")).getToolTipText().contains("MCP"),"read-only boundary remains explicit");
            }
            check(chat.history.getContent().getChildren().length==count,"mode changes do not add status strips to history");
            attachments.clear();
            mode(chat,1);
            if(args.length>0) {
                shell.layout(true,true); while(display.readAndDispatch()) { }
                final org.eclipse.swt.graphics.Image image = new org.eclipse.swt.graphics.Image(display,shell.getClientArea().width,shell.getClientArea().height);
                final org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(shell);
                try { gc.copyArea(image,0,0); final org.eclipse.swt.graphics.ImageLoader loader=new org.eclipse.swt.graphics.ImageLoader();loader.data=new org.eclipse.swt.graphics.ImageData[]{image.getImageData()};loader.save(args[0],SWT.IMAGE_PNG); }
                finally {gc.dispose();image.dispose();}
            }
            final JSONObject first=turn(display,server,chat,"inherit CLI");
            matches(first,"from-cli-config","high","default","workspaceWrite");
            check(!welcome.getVisible(),"help disappears when conversation begins");

            choose(chat,"explicit-ui-model",ReasoningEffort.LOW);
            send(chat,"steer the running task");
            final JSONObject steer=request(display,server,"turn/steer");
            check(!steer.has("model") && !steer.has("sandboxPolicy"),"changing selection never changes a running turn through steer");
            matches(turn(display,server,chat,"use selected model"),"explicit-ui-model","low","default","workspaceWrite");
            check(store.getString(ConversationPreferences.MODEL).equals("explicit-ui-model"),"explicit choice is persisted");
            choose(chat,null,null);
            check(store.getString(ConversationPreferences.MODEL).isEmpty(),"CLI inheritance is persisted as inheritance");
            matches(turn(display,server,chat,"return to CLI after explicit override"),"from-cli-config","high","default","workspaceWrite");
            server.config=new JSONObject("{\"model\":\"changed-on-disk\",\"model_reasoning_effort\":\"medium\"}");
            mode(chat,3);
            matches(turn(display,server,chat,"plan using current CLI config"),"changed-on-disk","medium","plan","readOnly");
            pump(display,()->model.getText().contains("changed-on-disk"));
            mode(chat,2);
            matches(turn(display,server,chat,"full access remains full access"),"changed-on-disk","medium","default","dangerFullAccess");
            mode(chat,0);
            matches(turn(display,server,chat,"chat remains read-only"),"changed-on-disk","medium","default","readOnly");
            chat.setTurnInProgressOnUi(false);
            mode(chat, 1);
            turn(display, server, chat, "hold the queue");
            mode(chat, 3);
            input.setText("queued as Plan");
            call(chat, "queueFromInput", new Class<?>[]{});
            mode(chat, 2);
            call(chat, "setApproval", new Class<?>[]{int.class}, 1);
            chat.setTurnInProgressOnUi(false);
            final JSONObject queued = request(display, server, "turn/start");
            matches(queued, "changed-on-disk", "medium", "plan", "readOnly");
            pump(display, () -> chat.currentTurnId != null);
            check(!chat.isAutoApprove(chat.currentTurnId), "switching the selector cannot auto-approve an active plan");
            check(!chat.isAutoApprove("another-turn"), "requests from another turn cannot use this turn's policy");
            chat.setTurnInProgressOnUi(false);
            call(chat, "setApproval", new Class<?>[]{int.class}, 0);
            final JSONObject saved=chat.snapshotState(); saved.put("draft","restored draft");
            choose(chat,"temporary",ReasoningEffort.LOW); chat.restoreChoices(saved);
            check(field(chat,"selectedModelId")==null && input.getText().equals("restored draft"),"restored conversation retains CLI inheritance and draft");

            // config/read must be resolved against the conversation directory, not Eclipse's launcher cwd.
            server.requests.clear();
            CliModelSettings.resolve(server.client,cwd.toString(),null,null,List.of());
            final JSONObject read=request(display,server,"config/read");
            check(cwd.toString().equals(read.optString("cwd","")),"CLI resolves project config with conversation cwd");
            final int turns=server.turns.get(); server.config=null;
            choose(chat,null,null); send(chat,"must not silently use the old model");
            pump(display,()->!Boolean.TRUE.equals(unchecked(chat,"turnInProgress")) && ((List<?>)unchecked(chat,"submissions")).size()>0);
            check(server.turns.get()==turns,"failed config lookup does not start an unintended task");
            check(chat.snapshotState().optJSONArray("submissions").toString().contains("must not silently"),"failed resolution preserves the pending message for recovery");
            choose(chat,"offline-explicit",ReasoningEffort.LOW);
            check(CliModelSettings.resolve(server.client,cwd.toString(),"offline-explicit",ReasoningEffort.LOW,List.of()).model().equals("offline-explicit"),"explicit model and effort need no config read");
            System.out.println("PASS: mode help, preserved drafts, CLI/model precedence, sticky override reset, plan/steer parity, project cwd and failed-read recovery");
        } finally {
            shell.dispose();session.close();server.close();singleton.set(null,previous);PlanStepIcons.dispose();display.dispose();Files.delete(cwd);
        }
    }
    private static Object unchecked(Object target,String name) { try{return field(target,name);}catch(Exception ex){throw new RuntimeException(ex);} }
}
