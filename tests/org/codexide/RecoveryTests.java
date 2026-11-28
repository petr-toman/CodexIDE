package org.codexide;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.rpc.*;
import org.codexide.json.*;

/** Fake app-server fault injection; no network, real account, or workbench required. */
public final class RecoveryTests {
    private static void check(boolean value, String message) { RegressionTests.require(value, message); }
    private static void await(CountDownLatch latch, String message) throws Exception { check(latch.await(3, TimeUnit.SECONDS), message); }

    static final class Server implements AutoCloseable {
        final PipedInputStream clientOutput = new PipedInputStream(65536);
        final PipedOutputStream serverOutput;
        final PipedInputStream serverInput = new PipedInputStream(65536);
        final PipedOutputStream clientInput;
        final CodexHarnessClient client;
        final Set<String> held = ConcurrentHashMap.newKeySet();
        final BlockingQueue<JSONObject> requests = new LinkedBlockingQueue<>();
        final java.util.Map<String, JSONObject> responses = new ConcurrentHashMap<>();
        volatile JSONObject config = new JSONObject("{\"model\":\"cli-test-model\",\"model_reasoning_effort\":\"medium\"}");
        final AtomicInteger turns = new AtomicInteger();
        final AtomicBoolean alive = new AtomicBoolean(true);
        Server() throws IOException {
            serverOutput = new PipedOutputStream(clientOutput);
            clientInput = new PipedOutputStream(serverInput);
            client = CodexHarnessClient.attach(clientOutput, clientInput);
            final Thread worker = new Thread(() -> {
                try {
                    final BufferedReader reader = new BufferedReader(new InputStreamReader(serverInput, StandardCharsets.UTF_8));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        final JSONObject request = new JSONObject(line);
                        if (request.has("method")) {
                            requests.add(request);
                            final String method = request.optString("method", "");
                            if ("turn/start".equals(method)) { turns.incrementAndGet(); }
                            if (request.has("id") && !held.contains(method)) {
                                final JSONObject result = new JSONObject();
                                if ("turn/start".equals(method)) { result.put("turn", new JSONObject("{\"id\":\"turn1\",\"status\":\"inProgress\"}")); }
                                if ("config/read".equals(method) && config != null) { result.put("config", config); }
                                if ("model/list".equals(method)) { result.put("data", new JSONArray("[{\"id\":\"catalog-recommendation\",\"model\":\"catalog-recommendation\",\"isDefault\":true,\"defaultReasoningEffort\":\"medium\"}]")); }
                                reply(request, responses.getOrDefault(method, result));
                            }
                        }
                    }
                } catch (IOException ex) { /* client deliberately killed */ }
            }, "fake-codex-server");
            worker.setDaemon(true); worker.start();
        }
        synchronized void send(JSONObject json) throws IOException {
            serverOutput.write((json.toString()+"\n").getBytes(StandardCharsets.UTF_8)); serverOutput.flush();
        }
        void reply(JSONObject request, JSONObject result) throws IOException {
            final JSONObject response = new JSONObject(); response.put("id", request.opt("id")); response.put("result", result); send(response);
        }
        JSONObject waitFor(String method) throws Exception {
            final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (System.nanoTime() < end) {
                JSONObject request = requests.poll(100, TimeUnit.MILLISECONDS);
                if (request != null && method.equals(request.optString("method", ""))) { return request; }
            }
            throw new AssertionError("Fake server did not receive " + method);
        }
        @Override public void close() throws IOException { if (alive.compareAndSet(true, false)) { serverOutput.close(); } }
    }

    public static void main(String[] args) throws Exception {
        eofCleanup();
        timeoutAndLateResponse();
        controlAndReconnect();
        messageSnapshots();
        pagedHistory();
        System.out.println("PASS: EOF cleanup, streaming crash, RPC timeouts/late acknowledgement, urgent Stop, reconnect, stale work and message recovery");
    }
    private static void pagedHistory() throws Exception {
        try (final Server server = new Server()) {
            server.client.start();
            server.responses.put("thread/resume", new JSONObject("{\"thread\":{\"id\":\"page-test\"}}"));
            server.responses.put("thread/turns/list", new JSONObject("""
                    {"nextCursor":"next","data":[
                      {"id":"two","items":[{"id":"item2","type":"agentMessage","text":"second"}]},
                      {"id":"one","items":[{"id":"item1","type":"agentMessage","text":"first"}]}
                    ]}
                    """));
            final var loaded = ConversationViews.resumeRecent(server.client, "page-test");
            check("next".equals(loaded.olderCursor()), "older page cursor is retained");
            check(loaded.items().getFirst().id().equals("item1") && loaded.items().getLast().id().equals("item2"),
                    "a descending turn page renders in chronological order");
            check(server.waitFor("thread/resume").optJSONObject("params").optBoolean("excludeTurns", false),
                    "resume does not request full history when pagination is available");
            check(server.waitFor("thread/turns/list").optJSONObject("params").optInt("limit", 0) == 12,
                    "restore requests a bounded recent page");
            check(server.requests.stream().noneMatch(request -> "thread/read".equals(request.optString("method", ""))),
                    "a supported page does not trigger full history hydration");
            server.responses.remove("thread/turns/list");
            server.responses.put("thread/read", new JSONObject("{\"thread\":{\"id\":\"page-test\",\"turns\":[]}}"));
            check(ConversationViews.resumeRecent(server.client, "page-test").olderCursor() == null,
                    "older servers can fall back to a full history read");
            server.waitFor("thread/read");
        }
        final JSONObject schema = new JSONObject("""
                {"type":"object","required":["system"],"properties":{"system":{"type":"string","enum":["DEV"]}}}
                """);
        check(McpFormDialog.validate(new JSONObject(), schema, "Form") != null, "missing required form input is rejected");
        check(McpFormDialog.validate(new JSONObject().put("system", "DEV"), schema, "Form") == null,
                "a typed MCP form answer is accepted");
        check(WorkspaceRefresher.isReadOnly(new JSONArray("[{\"type\":\"read\"},{\"type\":\"search\"}]")),
                "known read-only commands do not schedule a refresh");
        check(!WorkspaceRefresher.isReadOnly(new JSONArray("[{\"type\":\"unknown\"}]")),
                "unclassified commands can still trigger a scoped refresh");
    }

    private static void eofCleanup() throws Exception {
        final AtomicBoolean inClosed = new AtomicBoolean(), outClosed = new AtomicBoolean();
        final CountDownLatch disconnected = new CountDownLatch(1); final AtomicInteger notices = new AtomicInteger();
        final InputStream input = new ByteArrayInputStream(new byte[0]) { @Override public void close() { inClosed.set(true); } };
        final OutputStream output = new ByteArrayOutputStream() { @Override public void close() { outClosed.set(true); } };
        final JsonRpcPeer peer = new JsonRpcPeer(input, output);
        peer.setDisconnectHandler(error -> { notices.incrementAndGet(); disconnected.countDown(); });
        peer.start(); await(disconnected, "EOF without an outstanding request notifies UI"); peer.close();
        check(inClosed.get() && outClosed.get(), "EOF and later close release both streams");
        check(notices.get()==1, "close notification occurs once");
        try { peer.call("turn/start", new JSONObject()); throw new AssertionError("closed call accepted"); }
        catch(JsonRpcException ex) { check(!ex.outcomeUnknown(), "a request refused before writing is known unsent"); }
    }
    private static void timeoutAndLateResponse() throws Exception {
        try (Server server = new Server()) {
            server.held.add("turn/start"); server.client.start();
            final ExecutorService workers=Executors.newSingleThreadExecutor();
            try {
                final Future<?> timed = workers.submit(() -> server.client.peer().call("turn/start", new JSONObject(), 60));
                final JSONObject request=server.waitFor("turn/start");
                try { timed.get(2, TimeUnit.SECONDS); throw new AssertionError("missing timeout"); }
                catch(ExecutionException ex) { check(((JsonRpcException)ex.getCause()).outcomeUnknown(), "timeout leaves delivery unknown"); }
                server.reply(request,new JSONObject("{\"turn\":{\"id\":\"late\"}}"));
                server.client.peer().call("account/read",new JSONObject(),500);
                check(server.turns.get()==1,"late response does not replay the turn");
                server.held.add("test/reject");
                final Future<?> rejected = workers.submit(() -> server.client.peer().call("test/reject", new JSONObject(), 500));
                final JSONObject rejection = server.waitFor("test/reject");
                final JSONObject errorResponse = new JSONObject(); errorResponse.put("id", rejection.opt("id"));
                errorResponse.put("error", new JSONObject("{\"code\":-32602,\"message\":\"Invalid input\"}")); server.send(errorResponse);
                try { rejected.get(2, TimeUnit.SECONDS); throw new AssertionError("server rejection missing"); }
                catch(ExecutionException ex) { check(!((JsonRpcException)ex.getCause()).outcomeUnknown(), "explicit RPC rejection is safely known failed"); }
                server.held.add("thread/read");
                final Future<?> blocked=workers.submit(() -> server.client.peer().call("thread/read",new JSONObject(),5000));
                server.waitFor("thread/read"); server.close();
                try { blocked.get(2,TimeUnit.SECONDS); throw new AssertionError("missing disconnect failure"); }
                catch(ExecutionException ex) { check(((JsonRpcException)ex.getCause()).outcomeUnknown(),"disconnect unblocks RPC with ambiguous result"); }
            } finally { workers.shutdownNow(); server.client.close(); }
        }
        check(JsonRpcPeer.timeoutFor("turn/interrupt")==5000,"urgent Stop has short deadline");
        check(JsonRpcPeer.timeoutFor("model/list")<JsonRpcPeer.timeoutFor("thread/resume"),"metadata and thread restoration have different deadlines");
    }
    private static void controlAndReconnect() throws Exception {
        final List<Server> servers=new CopyOnWriteArrayList<>();
        final CodexUiSession session=new CodexUiSession(null, sink -> { Server server=new Server(); servers.add(server); return server.client; });
        final CountDownLatch connected=new CountDownLatch(1), restarted=new CountDownLatch(1), lost=new CountDownLatch(1);
        final AtomicReference<Exception> failure=new AtomicReference<>();
        final AtomicInteger rebinds=new AtomicInteger();
        final AtomicBoolean staleWork=new AtomicBoolean();
        session.registerChat("thread1", new StubChat() {
            @Override public void onSessionDisconnected() { lost.countDown(); }
            @Override public void onSessionRestarted() { rebinds.incrementAndGet(); }
        });
        try {
            session.connectAsync(error -> { failure.set(error); connected.countDown(); }); await(connected,"session initializes");
            check(failure.get()==null && session.isConnected(),"fake server connection ready");
            final Server first=servers.get(0);
            first.held.add("test/hang");
            final CountDownLatch rpcDone=new CountDownLatch(1), stopDone=new CountDownLatch(1);
            session.execute(() -> { try { first.client.peer().call("test/hang",new JSONObject(),5000); } catch(JsonRpcException ex) { } finally { rpcDone.countDown(); } });
            first.waitFor("test/hang");
            session.executeControl(() -> { first.client.turns().interrupt("thread1","turn1"); stopDone.countDown(); });
            await(stopDone,"Stop bypasses blocked ordinary RPC");
            // Old work deliberately queued behind the stalled request must not reach a fresh process.
            session.execute(() -> staleWork.set(true));
            session.restart(error -> { failure.set(error); restarted.countDown(); });
            await(rpcDone,"restart wakes old blocking RPC"); await(lost,"old connection announces interruption");
            await(restarted,"restart does not wait for metadata/ordinary executor");
            check(failure.get()==null && session.isConnected(),"fresh server connects");
            final CountDownLatch drained=new CountDownLatch(1); session.execute(drained::countDown); await(drained,"new task executes");
            check(!staleWork.get(),"stale queued tasks are not migrated");
            final CountDownLatch rebound=new CountDownLatch(1); session.executeControl(rebound::countDown); await(rebound,"control remains live");
            // A streamed response can lose transport even with no call pending.
            final CountDownLatch streamLost=new CountDownLatch(1);
            session.addConnectionListener(state -> { if(state==CodexUiSession.ConnectionState.DISCONNECTED) streamLost.countDown(); });
            servers.get(1).close(); await(streamLost,"idle/streaming EOF updates session connection state");
            check(!session.isConnected(),"dead transport no longer reports connected");
        } finally { session.close(); for(Server server:servers) { server.close(); } }
    }
    static class StubChat implements ChatPeer {
        public boolean isAutoApprove(){return false;} public boolean isTurnInProgress(){return true;}
        public void onSessionRestarted(){} public void onSessionDisconnected(){} public void onWaitingForUser(boolean waiting){}
        public void postInfo(String text){} public void focus(){} public org.eclipse.swt.widgets.Shell approvalShell(){return null;}
        public ApprovalPrompt promptApproval(String title,String text){return null;}
        public JSONObject promptUserInput(JSONObject params){return new JSONObject();}
    }
    private static void messageSnapshots() {
        final List<String> attachments=new ArrayList<>(List.of("/tmp/image.png"));
        final JSONArray wire=new JSONArray("[{\"type\":\"text\",\"text\":\"task\\noriginal ADT context\"}]");
        final OutgoingSubmission sent=new OutgoingSubmission(new QueuedMessage("task","original ADT context",attachments),wire,Set.of("old-id"));
        attachments.clear(); sent.disconnected();
        check(sent.state()==OutgoingSubmission.State.UNKNOWN,"crash preserves uncertain submission");
        check(sent.message.images().size()==1 && "original ADT context".equals(sent.message.ideContext()),"immutable attachment and context snapshot");
        final ThreadItem old=ThreadItem.fromJson(new JSONObject("{\"id\":\"old-id\",\"type\":\"userMessage\",\"content\":[{\"type\":\"text\",\"text\":\"task\\noriginal ADT context\"}]}"));
        check(!sent.matches(old),"older identical message is not confirmation");
        final JSONObject recent=new JSONObject(old.raw().toString()); recent.put("id","new-id");
        check(sent.matches(ThreadItem.fromJson(recent)),"history provides positive acceptance evidence");
        final OutgoingSubmission restored=OutgoingSubmission.fromJson(sent.toJson());
        check(restored.state()==OutgoingSubmission.State.UNKNOWN && restored.message.images().size()==1,"restart preserves uncertain message and attachments");
        sent.accepted(); sent.failed(true); check(sent.state()==OutgoingSubmission.State.ACCEPTED,"late error cannot reverse confirmed acceptance");
        restored.failed(false); check(OutgoingSubmission.fromJson(restored.toJson()).state()==OutgoingSubmission.State.FAILED,"known rejection remains safely editable after restart");
    }
}
