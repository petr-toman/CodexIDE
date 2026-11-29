package org.codexide;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

final class McpDiagnosticsDialog extends Dialog {
    private final CodexUiSession session;
    private final String threadId;
    private Text details;
    private Button refreshButton;
    private Button copyButton;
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
        shell.setText("MCP Diagnostics");
    }

    @Override
    protected Point getInitialSize() { return new Point(620, 460); }

    @Override
    protected Control createDialogArea(final Composite parent) {
        final Composite area = (Composite) super.createDialogArea(parent);
        details = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.WRAP | SWT.BORDER);
        details.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        final Display display = details.getDisplay();
        final CodexUiSession.ConnectionListener listener = state -> {
            if (state != CodexUiSession.ConnectionState.CONNECTED) {
                onUi(display, () -> {
                    requestVersion++;
                    show("Codex disconnected. Refresh after reconnecting.", false);
                });
            }
        };
        session.addConnectionListener(listener);
        details.addDisposeListener(event -> session.removeConnectionListener(listener));
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(final Composite parent) {
        refreshButton = createButton(parent, IDialogConstants.CLIENT_ID, "Refresh", false);
        refreshButton.addListener(SWT.Selection, event -> refresh());
        copyButton = createButton(parent, IDialogConstants.CLIENT_ID + 1, "Copy report", false);
        copyButton.addListener(SWT.Selection, event -> copyReport());
        createButton(parent, IDialogConstants.OK_ID, "Close", true);
        refresh();
    }

    private void refresh() {
        final int version = ++requestVersion;
        final var client = session.client();
        if (!session.isConnected() || client == null) {
            show("Connect Codex to load MCP diagnostics.", false);
            return;
        }
        show(threadId == null ? "Loading app-level MCP status…" : "Loading conversation MCP status…", false);
        refreshButton.setEnabled(false);
        final Display display = details.getDisplay();
        session.executeMetadata(() -> {
            final String report;
            try {
                report = McpDiagnostics.report(cursor -> client.mcp().statusList("toolsAndAuthOnly", cursor, 50, threadId),
                        session.mcpStartupStatus(threadId));
            } catch (final RuntimeException ex) {
                onUi(display, () -> {
                    if (version == requestVersion) { show("Could not load MCP status. Check the Codex connection and MCP configuration.", false); }
                });
                return;
            }
            onUi(display, () -> {
                if (version != requestVersion) { return; }
                if (session.isConnected() && client == session.client()) {
                    show(report, true);
                } else {
                    show("Codex connection changed. Refresh to load current status.", false);
                }
            });
        });
    }

    private void show(final String text, final boolean canCopy) {
        details.setText(text);
        refreshButton.setEnabled(true);
        copyButton.setEnabled(canCopy);
    }

    private void copyReport() {
        final Clipboard clipboard = new Clipboard(details.getDisplay());
        try {
            clipboard.setContents(new Object[] { details.getText() }, new Transfer[] { TextTransfer.getInstance() });
        } finally {
            clipboard.dispose();
        }
    }

    private void onUi(final Display display, final Runnable action) {
        try {
            display.asyncExec(() -> { if (!details.isDisposed()) { action.run(); } });
        } catch (final SWTException ex) {
            if (ex.code != SWT.ERROR_DEVICE_DISPOSED) { throw ex; }
        }
    }
}
