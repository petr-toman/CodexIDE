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
            performOk();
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

    @Override public boolean performOk() {
        getPreferenceStore().setValue(ConversationPreferences.EXECUTABLE, executable.getText().trim());
        getPreferenceStore().setValue(ConversationPreferences.REOPEN, reopen.getSelection());
        getPreferenceStore().setValue(ConversationPreferences.SHOW_OUTPUT, output.getSelection());
        CodexPlugin.flushPreferences();
        return true;
    }

    @Override protected void performDefaults() {
        executable.setText(""); reopen.setSelection(true); output.setSelection(false);
        super.performDefaults();
    }
}
