package org.codexide;

import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/** Local settings remain editable even when the app-server cannot start. */
public final class ConnectionPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {
    private Text executable;
    private Button reopen;
    private Button output;
    private Button customProxy;
    private Text proxyUrl;
    private Text noProxy;

    @Override public void init(final IWorkbench workbench) {
        setPreferenceStore(CodexPlugin.getDefault().getPreferenceStore());
        setDescription("Codex CLI connection and workspace preferences");
    }

    @Override protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(3, false));
        new Label(area, SWT.NONE).setText("Codex executable");
        executable = new Text(area, SWT.BORDER);
        executable.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        executable.setText(getPreferenceStore().getString(ConversationPreferences.EXECUTABLE));
        executable.setMessage("Automatic (PATH / Homebrew / login shell)");
        final Button browse = new Button(area, SWT.PUSH);
        browse.setText("Browse…");
        browse.addListener(SWT.Selection, event -> {
            final String path = new FileDialog(getShell(), SWT.OPEN).open();
            if (path != null) { executable.setText(path); }
        });
        final Label help = new Label(area, SWT.WRAP);
        help.setText("Leave empty for automatic discovery. You can also use -Dcodex.executable=/absolute/path in eclipse.ini.\nChanges take effect after restarting the connection or Eclipse.");
        help.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 3, 1));
        final org.eclipse.swt.widgets.Group proxyGroup = new org.eclipse.swt.widgets.Group(area, SWT.NONE);
        proxyGroup.setText("Network proxy");
        proxyGroup.setLayout(new GridLayout(2, false));
        proxyGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false, 3, 1));
        customProxy = new Button(proxyGroup, SWT.CHECK);
        customProxy.setText("Use custom proxy (otherwise inherit environment)");
        customProxy.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        customProxy.setSelection(getPreferenceStore().getBoolean(ConversationPreferences.CUSTOM_PROXY));
        new Label(proxyGroup, SWT.NONE).setText("HTTP / HTTPS proxy URL");
        proxyUrl = new Text(proxyGroup, SWT.BORDER);
        proxyUrl.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        proxyUrl.setMessage("http://proxy.example.com:8080");
        proxyUrl.setText(getPreferenceStore().getString(ConversationPreferences.PROXY_URL));
        new Label(proxyGroup, SWT.NONE).setText("No proxy (bypass list)");
        noProxy = new Text(proxyGroup, SWT.BORDER);
        noProxy.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        noProxy.setText(getPreferenceStore().getString(ConversationPreferences.NO_PROXY));
        final Label proxyHelp = new Label(proxyGroup, SWT.WRAP);
        proxyHelp.setText("Applies to the Codex app-server process on reconnect. Keep local MCP endpoints in the bypass list. Child processes may inherit these settings. No system or Eclipse network settings are changed.");
        final GridData proxyHelpData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        proxyHelpData.widthHint = 420;
        proxyHelp.setLayoutData(proxyHelpData);
        customProxy.addListener(SWT.Selection, event -> validateProxy());
        proxyUrl.addModifyListener(event -> validateProxy());
        noProxy.addModifyListener(event -> validateProxy());
        validateProxy();
        reopen = new Button(area, SWT.CHECK);
        reopen.setText("Keep Codex available when Eclipse starts");
        reopen.setSelection(getPreferenceStore().getBoolean(ConversationPreferences.REOPEN));
        reopen.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        output = new Button(area, SWT.CHECK);
        output.setText("Show command output in conversations");
        output.setSelection(getPreferenceStore().getBoolean(ConversationPreferences.SHOW_OUTPUT));
        output.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        final Button restart = new Button(area, SWT.PUSH);
        restart.setText("Save and reconnect");
        restart.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 3, 1));
        restart.addListener(SWT.Selection, event -> {
            if (!performOk()) { return; }
            restart.setEnabled(false);
            CodexPlugin.getDefault().restartSession(error -> {
                if (restart.isDisposed()) { return; }
                restart.setEnabled(true);
                setErrorMessage(error == null ? null : error.getMessage());
                if (error == null) { setMessage("Connected to Codex."); }
            });
        });
        return area;
    }

    private boolean validateProxy() {
        final boolean enabled = customProxy.getSelection();
        proxyUrl.setEnabled(enabled);
        noProxy.setEnabled(enabled);
        try {
            if (enabled) {
                org.codexide.codex.ProxyEnvironment.validate(proxyUrl.getText(), noProxy.getText());
            }
            setErrorMessage(null);
            setValid(true);
            return true;
        } catch (final IllegalArgumentException ex) {
            setErrorMessage(ex.getMessage());
            setValid(false);
            return false;
        }
    }

    @Override public boolean performOk() {
        if (!validateProxy()) { return false; }
        getPreferenceStore().setValue(ConversationPreferences.CUSTOM_PROXY, customProxy.getSelection());
        getPreferenceStore().setValue(ConversationPreferences.PROXY_URL, proxyUrl.getText().trim());
        getPreferenceStore().setValue(ConversationPreferences.NO_PROXY, noProxy.getText().trim());
        getPreferenceStore().setValue(ConversationPreferences.EXECUTABLE, executable.getText().trim());
        getPreferenceStore().setValue(ConversationPreferences.REOPEN, reopen.getSelection());
        getPreferenceStore().setValue(ConversationPreferences.SHOW_OUTPUT, output.getSelection());
        CodexPlugin.flushPreferences();
        return true;
    }

    @Override protected void performDefaults() {
        executable.setText(""); reopen.setSelection(true); output.setSelection(false);
        customProxy.setSelection(false);
        proxyUrl.setText("");
        noProxy.setText(org.codexide.codex.ProxyEnvironment.DEFAULT_BYPASS);
        validateProxy();
        super.performDefaults();
    }
}
