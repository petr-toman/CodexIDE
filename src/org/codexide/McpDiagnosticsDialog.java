package org.codexide;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.codexide.codex.CodexHarnessClient;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/** Reads MCP metadata and can explicitly test SAP's read-only destination-listing tool. */
final class McpDiagnosticsDialog extends Dialog {
    private static final String SAP_PROBE = "abap_lists_destinations";
    private static final int PAGE_LIMIT = 20;

    private record Server(String name, String environment, String status, String auth,
            List<String> tools, boolean discoveryError) {
        static Server fromJson(final JSONObject json) {
            final JSONObject tools = json.optJSONObject("tools");
            return new Server(json.optString("name", ""), json.optString("environmentId", null),
                    label(json.optString("runtimeStatus", ""), "notStarted", "starting", "connected",
                            "authenticationRequired", "failed", "cancelled", "disabled"),
                    label(json.optString("authStatus", ""), "unsupported", "notLoggedIn", "bearerToken", "oAuth"),
                    tools == null ? List.of() : tools.keySet().stream().sorted().toList(),
                    json.optString("toolsError", null) != null);
        }

        private static String label(final String value, final String... known) {
            return List.of(known).contains(value) ? value : "unknown";
        }
    }

    private final CodexUiSession session;
    private final String threadId;
    private final List<Server> servers = new ArrayList<>();
    private Combo selection;
    private Text details;
    private Label status;
    private Button test;
    private Button refresh;
    private boolean busy;
    private int requestVersion;

    McpDiagnosticsDialog(final Shell parent, final CodexUiSession session, final String threadId) {
        super(parent);
        this.session = session;
        this.threadId = threadId;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(final Shell shell) {
        super.configureShell(shell);
        shell.setText("Codex MCP Diagnostics");
    }

    @Override
    protected Point getInitialSize() { return new Point(660, 480); }

    @Override
    protected Control createDialogArea(final Composite parent) {
        final Composite top = (Composite) super.createDialogArea(parent);
        final Composite area = new Composite(top, SWT.NONE);
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        area.setLayout(new GridLayout(2, false));
        selection = new Combo(area, SWT.READ_ONLY);
        selection.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        selection.addListener(SWT.Selection, event -> showSelected());
        refresh = new Button(area, SWT.PUSH);
        refresh.setText("Refresh");
        refresh.addListener(SWT.Selection, event -> refresh());
        details = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
        details.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));
        test = new Button(area, SWT.PUSH);
        test.setText("Test SAP connection");
        test.setToolTipText("Calls the selected server's read-only ABAP destination list. Results are not displayed.");
        test.addListener(SWT.Selection, event -> testSap());
        status = new Label(area, SWT.WRAP);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final var display = status.getDisplay();
        final CodexUiSession.ConnectionListener listener = state -> {
            if (state == CodexUiSession.ConnectionState.CONNECTED || display.isDisposed()) { return; }
            display.asyncExec(() -> {
                if (status.isDisposed()) { return; }
                requestVersion++;
                finish("Connection changed. Refresh when Codex is connected.");
            });
        };
        session.addConnectionListener(listener);
        status.addDisposeListener(event -> session.removeConnectionListener(listener));
        refresh();
        return top;
    }

    @Override
    protected void createButtonsForButtonBar(final Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, "Close", true);
    }

    private void refresh() {
        final CodexHarnessClient client = session.client();
        if (client == null || !session.isConnected()) {
            status.setText("Connect Codex before loading MCP servers.");
            showSelected();
            return;
        }
        final var display = selection.getDisplay();
        final int version = ++requestVersion;
        busy = true;
        status.setText("Loading MCP servers…");
        showSelected();
        session.executeMetadata(() -> {
            final long start = System.nanoTime();
            final List<Server> result = new ArrayList<>();
            try {
                String cursor = null;
                for (int page = 0; page < PAGE_LIMIT; page++) {
                    final JSONObject response = client.mcp().statusList("toolsAndAuthOnly", cursor, 50, threadId);
                    final JSONArray data = response.optJSONArray("data");
                    if (data != null) {
                        for (int i = 0; i < data.size(); i++) {
                            final JSONObject json = data.optJSONObject(i);
                            if (json != null) { result.add(Server.fromJson(json)); }
                        }
                    }
                    cursor = response.optString("nextCursor", null);
                    if (cursor == null || cursor.isEmpty()) { break; }
                }
                final boolean more = cursor != null && !cursor.isEmpty();
                display.asyncExec(() -> {
                    if (selection.isDisposed() || version != requestVersion) { return; }
                    busy = false;
                    if (client != session.client()) { status.setText("Connection changed. Refresh the list."); showSelected(); return; }
                    servers.clear();
                    servers.addAll(result);
                    selection.setItems(servers.stream().map(Server::name).toArray(String[]::new));
                    if (!servers.isEmpty()) { selection.select(0); }
                    status.setText(result.size() + " servers · " + elapsed(start) + " ms" + (more ? " · results limited" : ""));
                    showSelected();
                });
            } catch (final RuntimeException ex) {
                display.asyncExec(() -> finish(version, "MCP discovery failed. Check the CLI connection and server configuration."));
            }
        });
    }

    private void showSelected() {
        final int index = selection.getSelectionIndex();
        final Server server = index < 0 ? null : servers.get(index);
        details.setText(server == null ? "" : "Status: " + server.status() + "\nAuthorization: " + server.auth()
                + (server.discoveryError() ? "\nTool discovery reported an error." : "")
                + "\n\nAvailable tools\n" + String.join("\n", server.tools()));
        refresh.setEnabled(!busy);
        test.setEnabled(!busy && session.isConnected() && threadId != null && server != null && server.tools().contains(SAP_PROBE));
    }

    private void testSap() {
        final Server server = servers.get(selection.getSelectionIndex());
        final CodexHarnessClient client = session.client();
        final var display = selection.getDisplay();
        if (client == null || !session.isConnected()) { finish("Connect Codex before testing SAP MCP."); return; }
        final int version = ++requestVersion;
        busy = true;
        status.setText("Testing SAP MCP…");
        showSelected();
        session.executeMetadata(() -> {
            final long start = System.nanoTime();
            try {
                final JSONObject response = client.mcp().toolCall(new JSONObject().put("threadId", threadId)
                        .put("server", server.name()).put("tool", SAP_PROBE).put("arguments", new JSONObject())
                        .putOpt("environmentId", server.environment()));
                final boolean ok = !response.optBoolean("isError", false);
                display.asyncExec(() -> finish(version, (ok ? "SAP MCP read succeeded" : "SAP MCP returned an error")
                        + " · " + elapsed(start) + " ms"));
            } catch (final RuntimeException ex) {
                display.asyncExec(() -> finish(version, "SAP MCP read failed. Check authorization and server status."));
            }
        });
    }

    private void finish(final int version, final String message) {
        if (version == requestVersion) { finish(message); }
    }

    private void finish(final String message) {
        if (selection.isDisposed()) { return; }
        busy = false;
        status.setText(message);
        showSelected();
    }

    private static long elapsed(final long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }
}
