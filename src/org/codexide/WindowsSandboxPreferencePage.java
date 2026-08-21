package org.codexide;

import java.util.Locale;

import org.codexide.codex.api.WindowsSandboxApi;
import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.WindowsSandboxSetupMode;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/**
 * "Codex &gt; Windows Sandbox" preference page: shows whether the Windows
 * sandbox helpers are installed ({@code windowsSandbox/readiness}) and offers
 * to install or update them ({@code windowsSandbox/setupStart}). Without the
 * sandbox, {@code workspace-write} conversations fail on Windows because the
 * App Server cannot confine commands.
 *
 * <p>Setup completion arrives asynchronously through the
 * {@code windowsSandbox/setupCompleted} notification; the page listens for it
 * while open and re-reads the readiness when it fires.
 */
public final class WindowsSandboxPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private Label statusLabel;
    private Button installButton;

    private boolean connected;
    /** Listener attached while the page is open; removed on dispose. */
    private CodexEventListener setupListener;

    public WindowsSandboxPreferencePage() {
        noDefaultAndApplyButton();
    }

    @Override
    public void init(final IWorkbench workbench) {
        // Nothing to prepare: the page talks directly to the app-server.
    }

    @Override
    protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(1, false));
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        final Label intro = new Label(area, SWT.WRAP);
        intro.setLayoutData(gridWide());
        intro.setText("The Windows sandbox confines the commands Codex runs in workspace-write"
                + " conversations. Without it, every command needs full access or fails.");

        statusLabel = new Label(area, SWT.WRAP);
        statusLabel.setLayoutData(gridWide());
        statusLabel.setText("Connecting to codex app-server…");

        installButton = new Button(area, SWT.PUSH);
        installButton.setText("Install / update the sandbox…");
        installButton.setToolTipText("Runs the sandbox setup (elevation may be requested by Windows)");
        installButton.setEnabled(false);
        installButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                startSetup();
            }
        });

        if (!isWindows()) {
            statusLabel.setText("The Windows sandbox only applies to Windows : nothing to configure here.");
            return area;
        }
        connect();
        return area;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static GridData gridWide() {
        final GridData data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        data.widthHint = 460;
        return data;
    }

    // ------------------------------------------------------------------
    // Data loading
    // ------------------------------------------------------------------

    private void connect() {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (statusLabel == null || statusLabel.isDisposed()) {
                return;
            }
            if (error != null) {
                connected = false;
                setStatus("Connection error: " + error.getMessage());
                return;
            }
            connected = true;
            attachSetupListener();
            reloadReadiness();
        });
    }

    /** Refreshes the readiness when a setup started here or elsewhere completes. */
    private void attachSetupListener() {
        if (setupListener != null) {
            return;
        }
        setupListener = new CodexEventListener() {
            @Override
            public void onWindowsSandboxSetupCompleted(final WindowsSandboxSetupMode mode,
                                                       final boolean success, final String error) {
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        if (!success) {
                            setStatus("Sandbox setup failed" + (error == null ? "." : ": " + error));
                        }
                        reloadReadiness();
                    }
                });
            }
        };
        CodexPlugin.getDefault().session().client().addListener(setupListener);
    }

    private void reloadReadiness() {
        if (!connected) {
            return;
        }
        setStatus("Checking the sandbox status…");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                String status = null;
                String error = null;
                try {
                    status = session.client().windowsSandbox().readiness();
                } catch (final Exception ex) {
                    error = ex.getMessage();
                }
                final String finalStatus = status;
                final String finalError = error;
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        showReadiness(finalStatus, finalError);
                    }
                });
            }
        });
    }

    /** UI thread only. */
    private void showReadiness(final String status, final String error) {
        if (status == null) {
            setStatus("Unable to read the sandbox status" + (error == null ? "." : ": " + error));
            installButton.setEnabled(true);
            return;
        }
        if (WindowsSandboxApi.READY.equals(status)) {
            setStatus("✔ The Windows sandbox is installed and ready.");
            installButton.setText("Reinstall the sandbox…");
            installButton.setEnabled(true);
        } else if (WindowsSandboxApi.UPDATE_REQUIRED.equals(status)) {
            setStatus("⚠ The Windows sandbox is installed but outdated : an update is required.");
            installButton.setText("Update the sandbox…");
            installButton.setEnabled(true);
        } else {
            setStatus("✖ The Windows sandbox is not configured : workspace-write conversations"
                    + " cannot confine commands.");
            installButton.setText("Install the sandbox…");
            installButton.setEnabled(true);
        }
    }

    /** UI thread only: launches the elevated setup and waits for the completion notification. */
    private void startSetup() {
        installButton.setEnabled(false);
        setStatus("Starting the sandbox setup… (Windows may ask for elevation)");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final boolean started = session.client().windowsSandbox().setupStart("elevated");
                    if (started) {
                        setStatus("Sandbox setup running… the status refreshes when it completes.");
                    } else {
                        setStatus("Sandbox setup did not start (already running or not needed).");
                        asyncExec(new Runnable() {
                            @Override
                            public void run() {
                                reloadReadiness();
                            }
                        });
                    }
                } catch (final Exception ex) {
                    setStatus("Unable to start the sandbox setup: " + ex.getMessage());
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            installButton.setEnabled(true);
                        }
                    });
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // UI helpers
    // ------------------------------------------------------------------

    private void setStatus(final String text) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                statusLabel.setText(text);
                statusLabel.getParent().layout(true, true);
            }
        });
    }

    private void asyncExec(final Runnable runnable) {
        final Label target = statusLabel;
        if (target == null || target.isDisposed()) {
            return;
        }
        target.getDisplay().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (!target.isDisposed()) {
                    runnable.run();
                }
            }
        });
    }

    @Override
    public void dispose() {
        if (setupListener != null) {
            final CodexUiSession session = CodexPlugin.getDefault() == null
                    ? null : CodexPlugin.getDefault().session();
            if (session != null && session.client() != null) {
                session.client().removeListener(setupListener);
            }
            setupListener = null;
        }
        super.dispose();
    }
}
