package org.codexide.codex.example;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.codexide.codex.CodexClientOptions;
import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.event.ApprovalDecision;
import org.codexide.codex.event.ApprovalRequest;
import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.event.CodexServerRequestHandler;
import org.codexide.codex.model.Capabilities;
import org.codexide.codex.model.ClientInfo;
import org.codexide.codex.model.CodexThread;
import org.codexide.codex.model.InitializeResult;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.model.Turn;
import org.codexide.codex.model.TurnError;
import org.codexide.json.JSONObject;

/**
 * End-to-end demonstration: spawn the Codex App Server, initialize, start a thread, run a turn,
 * stream events, and auto-approve commands.
 *
 * <p>
 * Requires the {@code codex} CLI on the PATH. Usage:
 * 
 * <pre>
 *   java org.codexide.codex.example.CodexDemo "Summarize this repository."
 * </pre>
 */
public final class CodexDemo {

    private CodexDemo() {
    }

    public static void main(final String[] args) throws Exception {
        final String prompt = args.length > 0 ? args[0] : "Summarize this repository.";
        final CountDownLatch turnDone = new CountDownLatch(1);

        final CodexClientOptions options = new CodexClientOptions();
        final String codexExecutable = System.getenv("CODEX_EXECUTABLE");
        if (codexExecutable != null && !codexExecutable.isEmpty()) {
            options.executable(codexExecutable);
        } else {
            options.executable("codex");
        }

        final CodexHarnessClient client = CodexHarnessClient.spawn(options, null);
        try {
            client.addListener(new DemoListener(turnDone));
            client.setServerRequestHandler(new AutoApprove());
            client.start();

            final InitializeResult init = client.initialize(new ClientInfo("codex_java_demo", "Codex Java Demo", "0.1.0"), new Capabilities());
            System.out.println("Initialized. userAgent=" + init.userAgent() + " platformOs=" + init.platformOs());

            final CodexThread thread = client.threads().start(new ThreadStartParams());
            System.out.println("Thread started: " + thread.id());

            final Turn turn = client.turns().start(thread.id(), prompt);
            System.out.println("Turn started: " + turn.id() + " status=" + turn.status());

            final boolean finished = turnDone.await(5, TimeUnit.MINUTES);
            if (!finished) {
                System.out.println("Timed out waiting for the turn to complete.");
            }
        } finally {
            client.close();
        }
    }

    private static final class DemoListener implements CodexEventListener {

        private final CountDownLatch turnDone;

        DemoListener(final CountDownLatch turnDone) {
            this.turnDone = turnDone;
        }

        @Override
        public void onAgentMessageDelta(final String itemId, final String delta, final JSONObject params) {
            if (delta != null) {
                System.out.print(delta);
            }
        }

        @Override
        public void onItemCompleted(final ThreadItem item) {
            if (item != null && item.isType("commandExecution")) {
                System.out.println("\n[command completed] status=" + item.status());
            }
        }

        @Override
        public void onTurnCompleted(final Turn turn) {
            System.out.println("\n[turn completed] status=" + (turn == null ? "?" : turn.status()));
            if (turn != null && turn.error() != null) {
                final TurnError error = turn.error();
                System.out.println("[turn error] message=" + error.message());
                if (error.codexErrorInfo() != null) {
                    System.out.println("[turn error] codexErrorInfo=" + error.codexErrorInfo());
                }
                if (error.additionalDetails() != null) {
                    System.out.println("[turn error] additionalDetails=" + error.additionalDetails());
                }
            }
            turnDone.countDown();
        }

        @Override
        public void onOtherNotification(final String method, final JSONObject params) {
            System.out.println("\n[notification] " + method + " " + params);
        }
    }

    private static final class AutoApprove implements CodexServerRequestHandler {

        @Override
        public ApprovalDecision onCommandApproval(final ApprovalRequest request) {
            System.out.println("[approve command] " + request.command());
            return ApprovalDecision.accept();
        }

        @Override
        public ApprovalDecision onFileChangeApproval(final ApprovalRequest request) {
            System.out.println("[approve file change] item=" + request.itemId());
            return ApprovalDecision.accept();
        }
    }
}
