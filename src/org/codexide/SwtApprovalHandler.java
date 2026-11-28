package org.codexide;

import java.util.HashMap;
import java.util.Map;

import org.codexide.codex.event.ApprovalDecision;
import org.codexide.codex.event.ApprovalRequest;
import org.codexide.codex.event.CodexServerRequestHandler;
import org.codexide.codex.event.ElicitationOutcome;
import org.codexide.codex.event.ElicitationRequest;
import org.codexide.codex.event.PermissionsDecision;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Shell;

/**
 * Answers App Server approval requests for the whole UI session. Each request
 * is routed to the {@link ChatPeer} of its thread: if that chat has
 * auto-approve enabled the request is accepted immediately, otherwise the
 * request is shown inline in the conversation with Accept / Decline buttons
 * ({@link ChatPeer#promptApproval}); the handler runs on a worker thread, so
 * blocking while the user decides is safe. When no conversation surface is
 * open for the thread, a modal SWT dialog is used as a fallback.
 *
 * <p>Pending prompts are tracked by JSON-RPC request id so that a request
 * answered elsewhere (another surface, an interrupted turn…) removes its
 * now-pointless prompt when the {@code serverRequest/resolved} notification
 * arrives ({@link #dismissResolved}).
 */
public final class SwtApprovalHandler implements CodexServerRequestHandler {

    /** An approval dialog currently on screen, closeable by request id. */
    private static final class OpenDialog {
        final Shell shell;
        volatile boolean resolvedElsewhere;

        OpenDialog(final Shell shell) {
            this.shell = shell;
        }
    }

    private volatile boolean closed;
    private final Display display;
    private final CodexUiSession session;
    /**
     * Guarded by itself: request id (string form) -> action dismissing the pending
     * prompt (inline panel or dialog) because the request was answered elsewhere.
     * Actions are callable from any thread.
     */
    private final Map<String, Runnable> pendingDismissals = new HashMap<String, Runnable>();

    public SwtApprovalHandler(final Display display, final CodexUiSession session) {
        this.display = display;
        this.session = session;
    }

    /**
     * Dismisses the prompt of a request answered elsewhere (from the
     * {@code serverRequest/resolved} notification). Callable from any thread;
     * no-op when the request has no pending prompt here.
     */
    public void dismissResolved(final Object requestId) {
        if (requestId == null) {
            return;
        }
        final Runnable dismissal;
        synchronized (pendingDismissals) {
            dismissal = pendingDismissals.remove(String.valueOf(requestId));
        }
        if (dismissal != null) {
            dismissal.run();
        }
    }

    /** Cancel old prompts when their process disappears. Never carry decisions into a new process. */
    public void close() {
        final java.util.List<Runnable> dismissals;
        synchronized (pendingDismissals) {
            closed = true;
            dismissals = new java.util.ArrayList<>(pendingDismissals.values());
            pendingDismissals.clear();
        }
        for (final Runnable dismissal : dismissals) { dismissal.run(); }
    }

    /** Registers the dismissal action of a pending prompt under its request id. */
    private String registerPending(final Object requestId, final Runnable dismissal) {
        final String key = requestId == null ? null : String.valueOf(requestId);
        if (key != null) {
            synchronized (pendingDismissals) {
                if (closed) { dismissal.run(); }
                else { pendingDismissals.put(key, dismissal); }
            }
        }
        return key;
    }

    /** Removes a pending prompt entry, unless {@link #dismissResolved} already did. */
    private void unregisterPending(final String key, final Runnable dismissal) {
        if (key == null) {
            return;
        }
        synchronized (pendingDismissals) {
            if (pendingDismissals.get(key) == dismissal) {
                pendingDismissals.remove(key);
            }
        }
    }

    @Override
    public ApprovalDecision onCommandApproval(final ApprovalRequest request) {
        final StringBuilder message = new StringBuilder("Codex is requesting to run a command:\n\n");
        if (request.command() != null) {
            message.append(request.command()).append('\n');
        }
        if (request.cwd() != null) {
            message.append("\nDirectory: ").append(request.cwd());
        }
        if (request.reason() != null) {
            message.append("\nReason: ").append(request.reason());
        }
        return decide(request, "Approve the command?", message.toString(),
                "Command: " + (request.command() == null ? request.itemId() : request.command()));
    }

    @Override
    public ApprovalDecision onFileChangeApproval(final ApprovalRequest request) {
        final StringBuilder message = new StringBuilder("Codex is requesting to modify files.\n");
        if (request.itemId() != null) {
            message.append("\nItem: ").append(request.itemId());
        }
        if (request.reason() != null) {
            message.append("\nReason: ").append(request.reason());
        }
        return decide(request, "Approve the changes?", message.toString(),
                "File change (" + request.itemId() + ")");
    }

    @Override
    public PermissionsDecision onPermissionsApproval(final ApprovalRequest request) {
        final JSONObject requested = request.permissions();
        final StringBuilder message = new StringBuilder("Codex is requesting additional permissions:\n\n");
        message.append(describePermissions(requested));
        if (request.cwd() != null) {
            message.append("\nDirectory: ").append(request.cwd());
        }
        if (request.reason() != null) {
            message.append("\nReason: ").append(request.reason());
        }
        final ApprovalDecision decision = decide(request, "Grant the permissions?",
                message.toString(), "Additional permissions (" + request.itemId() + ")");
        return decision.isAccepted() ? PermissionsDecision.grantForTurn(requested) : PermissionsDecision.deny();
    }

    @Override
    public ElicitationOutcome onMcpElicitation(final ElicitationRequest request) {
        final ChatPeer chat = session.chatFor(request.threadId());
        if (request.isFormMode()) {
            final ElicitationOutcome[] outcome = { ElicitationOutcome.cancel() };
            if (display.isDisposed()) { return outcome[0]; }
            if (chat != null) { chat.onWaitingForUser(true); }
            try {
                display.syncExec(() -> {
                    final Shell parent = dialogParent(chat);
                    if (closed || parent == null) { return; }
                    final McpFormDialog dialog = new McpFormDialog(parent, request);
                    dialog.create();
                    final Shell shell = dialog.getShell();
                    final var dismissed = new java.util.concurrent.atomic.AtomicBoolean();
                    final Runnable dismiss = () -> {
                        dismissed.set(true);
                        if (!display.isDisposed()) { display.asyncExec(() -> { if (!shell.isDisposed()) { shell.dispose(); } }); }
                    };
                    final String key = registerPending(request.requestId(), dismiss);
                    try {
                        if (!closed && dialog.open() == org.eclipse.jface.window.Window.OK && !closed && !dismissed.get()) {
                            outcome[0] = ElicitationOutcome.accept(dialog.result());
                        }
                    } finally {
                        unregisterPending(key, dismiss);
                        if (!shell.isDisposed()) { shell.dispose(); }
                    }
                });
            } finally {
                if (chat != null) { chat.onWaitingForUser(false); }
            }
            return outcome[0];
        }
        if (!request.isUrlMode()) { return ElicitationOutcome.decline(); }
        final String url = request.url();
        final StringBuilder message = new StringBuilder("MCP server \"")
                .append(request.serverName()).append("\" is requesting input.\n");
        if (request.message() != null) {
            message.append('\n').append(request.message()).append('\n');
        }
        message.append("\nURL: ").append(url)
                .append("\n\nYes: open in browser : No: decline : Cancel: interrupt");
        final ElicitationOutcome[] outcome = { ElicitationOutcome.decline() };
        if (display.isDisposed()) {
            return outcome[0];
        }
        display.syncExec(new Runnable() {
            @Override
            public void run() {
                final Shell parent = dialogParent(chat);
                if (closed || parent == null) {
                    return;
                }
                final MessageBox box = new MessageBox(parent,
                        SWT.ICON_QUESTION | SWT.YES | SWT.NO | SWT.CANCEL);
                box.setText("Open the elicitation URL?");
                box.setMessage(message.toString());
                final int answer = box.open();
                if (answer == SWT.YES) {
                    if (url != null && (url.startsWith("https://") || url.startsWith("http://")) && Program.launch(url)) {
                        outcome[0] = ElicitationOutcome.accept();
                    }
                } else if (answer == SWT.CANCEL) {
                    outcome[0] = ElicitationOutcome.cancel();
                } else {
                    outcome[0] = ElicitationOutcome.decline();
                }
            }
        });
        return outcome[0];
    }

    /** Human-readable summary of a requested permission profile. */
    private static String describePermissions(final JSONObject permissions) {
        if (permissions == null || permissions.length() == 0) {
            return "(unspecified)\n";
        }
        final StringBuilder text = new StringBuilder();
        final JSONObject fileSystem = permissions.optJSONObject("fileSystem");
        if (fileSystem != null) {
            final JSONArray entries = fileSystem.optJSONArray("entries");
            if (entries != null) {
                final int count = entries.size();
                int i = 0;
                for (i = 0; i < count; i++) {
                    final JSONObject entry = entries.optJSONObject(i);
                    if (entry == null) {
                        continue;
                    }
                    text.append("- ").append(entry.optString("access", "?"))
                            .append(": ").append(describePath(entry.optJSONObject("path")))
                            .append('\n');
                }
            }
            appendLegacyPaths(text, fileSystem.optJSONArray("read"), "read");
            appendLegacyPaths(text, fileSystem.optJSONArray("write"), "write");
        }
        final JSONObject network = permissions.optJSONObject("network");
        if (network != null && network.optBoolean("enabled", false)) {
            text.append("- network access\n");
        }
        if (text.length() == 0) {
            text.append("(unspecified)\n");
        }
        return text.toString();
    }

    private static void appendLegacyPaths(final StringBuilder text, final JSONArray paths, final String access) {
        if (paths == null) {
            return;
        }
        final int count = paths.size();
        int i = 0;
        for (i = 0; i < count; i++) {
            text.append("- ").append(access).append(": ").append(paths.optString(i, "?")).append('\n');
        }
    }

    private static String describePath(final JSONObject path) {
        if (path == null) {
            return "?";
        }
        final String type = path.optString("type", null);
        if ("path".equals(type)) {
            return path.optString("path", "?");
        }
        if ("glob_pattern".equals(type)) {
            return path.optString("pattern", "?");
        }
        if ("special".equals(type)) {
            final JSONObject value = path.optJSONObject("value");
            return value == null ? "?" : value.optString("kind", "?");
        }
        return path.toString();
    }

    private ApprovalDecision decide(final ApprovalRequest request, final String title,
                                    final String message, final String summary) {
        final ChatPeer chat = session.chatFor(request.threadId());
        if (chat != null && !closed) { chat.onWaitingForUser(true); }
        try { return decidePrompt(request, title, message, summary); }
        finally { if (chat != null && !closed) { chat.onWaitingForUser(false); } }
    }

    private ApprovalDecision decidePrompt(final ApprovalRequest request, final String title,
                                    final String message, final String summary) {
        if (closed) { return ApprovalDecision.decline(); }
        final ChatPeer chat = session.chatFor(request.threadId());
        if (chat != null && chat.isAutoApprove(request.turnId())) {
            chat.postInfo("✔ Auto-approved: " + summary);
            return ApprovalDecision.accept();
        }
        if (display.isDisposed()) {
            return ApprovalDecision.decline();
        }
        if (chat != null) {
            final ChatPeer.ApprovalPrompt prompt = chat.promptApproval(title, message);
            if (prompt != null) {
                final Runnable dismissal = new Runnable() {
                    @Override
                    public void run() {
                        prompt.resolveElsewhere();
                    }
                };
                final String key = registerPending(request.requestId(), dismissal);
                final ApprovalDecision decision;
                try {
                    decision = prompt.await();
                } finally {
                    unregisterPending(key, dismissal);
                }
                if (prompt.isResolvedElsewhere()) {
                    chat.postInfo("ℹ Request already handled elsewhere: " + summary);
                    return ApprovalDecision.decline();
                }
                return decision;
            }
        }
        // Fallback: no conversation surface can show the request inline — modal dialog.
        final ApprovalDecision[] decision = { ApprovalDecision.decline() };
        final OpenDialog[] shown = { null };
        display.syncExec(new Runnable() {
            @Override
            public void run() {
                final Shell parent = dialogParent(chat);
                if (closed || parent == null) {
                    return;
                }
                shown[0] = openApprovalDialog(parent, request.requestId(), title, message, decision);
            }
        });
        if (shown[0] != null && shown[0].resolvedElsewhere) {
            if (chat != null) {
                chat.postInfo("ℹ Request already handled elsewhere: " + summary);
            }
            return ApprovalDecision.decline();
        }
        return decision[0];
    }

    /**
     * UI thread only: opens a modal Accept / Decline / Interrupt dialog, registers it under
     * {@code requestId} so {@link #dismissResolved} can close it, and blocks in a nested event
     * loop until it is closed. Closing the window declines.
     */
    private OpenDialog openApprovalDialog(final Shell parent, final Object requestId,
                                          final String title, final String message,
                                          final ApprovalDecision[] decision) {
        final Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText(title);
        shell.setLayout(new GridLayout(1, false));

        final Label text = new Label(shell, SWT.WRAP);
        text.setText(message);
        final GridData textData = new GridData(SWT.FILL, SWT.FILL, true, true);
        textData.widthHint = 480;
        text.setLayoutData(textData);

        final Composite buttons = new Composite(shell, SWT.NONE);
        buttons.setLayout(new GridLayout(3, true));
        buttons.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        final Button accept = new Button(buttons, SWT.PUSH);
        accept.setText("Accept");
        accept.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        final Button decline = new Button(buttons, SWT.PUSH);
        decline.setText("Decline");
        decline.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        final Button interrupt = new Button(buttons, SWT.PUSH);
        interrupt.setText("Interrupt");
        interrupt.setToolTipText("Decline and interrupt the running turn");
        interrupt.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));

        accept.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                decision[0] = ApprovalDecision.accept();
                shell.close();
            }
        });
        decline.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                decision[0] = ApprovalDecision.decline();
                shell.close();
            }
        });
        interrupt.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                decision[0] = ApprovalDecision.cancel();
                shell.close();
            }
        });
        shell.setDefaultButton(accept);

        final OpenDialog dialog = new OpenDialog(shell);
        final Runnable dismissal = new Runnable() {
            @Override
            public void run() {
                dialog.resolvedElsewhere = true;
                if (display.isDisposed()) {
                    return;
                }
                display.asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        if (!dialog.shell.isDisposed()) {
                            dialog.shell.close();
                        }
                    }
                });
            }
        };
        final String key = registerPending(requestId, dismissal);

        shell.pack();
        centerOver(parent, shell);
        shell.open();
        try {
            while (!shell.isDisposed()) {
                if (!display.readAndDispatch()) {
                    display.sleep();
                }
            }
        } finally {
            unregisterPending(key, dismissal);
        }
        return dialog;
    }

    /** UI thread only. */
    private static void centerOver(final Shell parent, final Shell shell) {
        final Rectangle parentBounds = parent.getBounds();
        final Point size = shell.getSize();
        shell.setLocation(parentBounds.x + Math.max(0, (parentBounds.width - size.x) / 2),
                parentBounds.y + Math.max(0, (parentBounds.height - size.y) / 2));
    }

    /** UI thread only. */
    private Shell dialogParent(final ChatPeer chat) {
        if (chat != null) {
            final Shell shell = chat.approvalShell();
            if (shell != null && !shell.isDisposed()) {
                return shell;
            }
        }
        final Shell active = display.getActiveShell();
        if (active != null) {
            return active;
        }
        final Shell[] shells = display.getShells();
        return shells.length > 0 ? shells[0] : null;
    }

    @Override
    public JSONObject onUserInputRequest(final JSONObject params) {
        final String threadId = params.optString("threadId", null);
        if (!closed && threadId != null) {
            final ChatPeer chat = session.chatFor(threadId);
            if (chat != null) {
                chat.onWaitingForUser(true);
                try { return chat.promptUserInput(params); }
                finally { chat.onWaitingForUser(false); }
            }
        }
        // Valid wire form for "no answers": ToolRequestUserInputResponse requires answers.
        final JSONObject response = new JSONObject();
        response.put("answers", new JSONObject());
        return response;
    }
}
