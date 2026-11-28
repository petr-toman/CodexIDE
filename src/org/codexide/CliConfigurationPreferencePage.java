package org.codexide;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/** Offline-capable editor of the CLI's real user config, independent of language and MCP. */
public final class CliConfigurationPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {
    static final String REFERENCE_URL = "https://developers.openai.com/codex/config-reference/";
    private final Path path;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        final Thread thread = new Thread(task, "codexide-config-file"); thread.setDaemon(true); return thread;
    });
    private StyledText editor;
    private Display display;
    private Label status;
    private Button save, reload, check;
    private CodexConfigFile.Document document;
    private boolean loading;
    private boolean disposed;

    public CliConfigurationPreferencePage() { this(CodexConfigFile.defaultPath()); }
    CliConfigurationPreferencePage(final Path path) {
        this.path = path;
        setDescription("Edit the user-level Codex CLI configuration directly. MCP connections remain managed by Codex.");
        noDefaultAndApplyButton();
    }
    @Override public void init(final IWorkbench workbench) { }

    @Override protected Control createContents(final Composite parent) {
        display = parent.getDisplay();
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(1, false));
        final Label location = new Label(area, SWT.WRAP);
        location.setText("User config: " + path);
        location.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        final Link reference = new Link(area, SWT.NONE);
        reference.setText("<a>Codex configuration parameter reference</a>");
        reference.setToolTipText(REFERENCE_URL);
        reference.addListener(SWT.Selection, event -> Program.launch(REFERENCE_URL));
        editor = new StyledText(area, SWT.MULTI | SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
        editor.setFont(JFaceResources.getTextFont());
        final GridData editorData = new GridData(SWT.FILL, SWT.FILL, true, true);
        editorData.widthHint = 620; editorData.heightHint = 280;
        editor.setLayoutData(editorData);
        editor.setEnabled(false);
        editor.setToolTipText("Raw config.toml. Comments, unknown settings and key order are preserved.");
        editor.addModifyListener(event -> {
            if (loading) { return; }
            setErrorMessage(null);
            status.setText(isDirty() ? "Unsaved changes" : "No changes");
            updateButtons();
        });
        final Composite buttons = new Composite(area, SWT.NONE);
        final GridLayout buttonLayout = new GridLayout(3, false);
        buttonLayout.marginWidth = 0; buttonLayout.marginHeight = 0;
        buttons.setLayout(buttonLayout);
        save = new Button(buttons, SWT.PUSH); save.setText("Save");
        save.addListener(SWT.Selection, event -> saveChanges());
        reload = new Button(buttons, SWT.PUSH); reload.setText("Reload from disk");
        reload.addListener(SWT.Selection, event -> {
            if (!isDirty() || MessageDialog.openQuestion(getShell(), "Reload config.toml", "Discard your unsaved edits and reload the file from disk?")) { load(); }
        });
        check = new Button(buttons, SWT.PUSH); check.setText("Check TOML syntax");
        check.addListener(SWT.Selection, event -> checkSyntax());
        status = new Label(area, SWT.WRAP);
        status.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        final Label help = new Label(area, SWT.WRAP);
        help.setText("Save changes the shared CLI file, including MCP settings. Existing files get a .codexide.bak backup.\n"
                + "Syntax checking validates TOML 1.0, not Codex option names or server connectivity.\n"
                + "Reconnect from Connection and Appearance after saving to apply startup changes. This page never interrupts a task.\n"
                + "CODEX_HOME is respected. Project settings and conversation choices can override these user defaults.");
        help.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        load();
        return area;
    }

    private boolean isDirty() { return document != null && editor != null && !editor.isDisposed() && !document.text().equals(editor.getText()); }
    private void updateButtons() {
        save.setEnabled(!loading && isDirty());
        check.setEnabled(!loading && document != null);
        reload.setEnabled(!loading);
    }
    private void onUi(final Runnable action) {
        if (display == null || display.isDisposed()) { return; }
        display.asyncExec(() -> { if (!disposed && !editor.isDisposed()) { action.run(); } });
    }
    private void load() {
        loading = true; editor.setEnabled(false); setErrorMessage(null);
        status.setText("Reading config.toml…"); updateButtons();
        worker.execute(() -> {
            try {
                final CodexConfigFile.Document loaded = CodexConfigFile.load(path);
                onUi(() -> {
                    document = loaded; editor.setText(loaded.text()); loading = false; editor.setEnabled(true);
                    status.setText(loaded.existed() ? "Loaded from disk" : "No config.toml yet. Enter settings and save to create it.");
                    updateButtons();
                });
            } catch (final Exception ex) {
                onUi(() -> { loading = false; setErrorMessage("Unable to read config.toml: " + ex.getMessage()); status.setText("File not loaded"); updateButtons(); });
            }
        });
    }
    private void checkSyntax() {
        final String text = editor.getText();
        check.setEnabled(false); status.setText("Checking TOML syntax…");
        worker.execute(() -> {
            final List<CodexConfigFile.Problem> problems = CodexConfigFile.validate(text);
            onUi(() -> {
                updateButtons();
                if (!editor.getText().equals(text)) { return; }
                if (problems.isEmpty()) {
                    setErrorMessage(null); status.setText("TOML syntax is valid. Codex options and MCP connectivity were not checked.");
                } else { showProblem(problems.get(0)); }
            });
        });
    }
    private void showProblem(final CodexConfigFile.Problem problem) {
        setErrorMessage("TOML line " + problem.line() + ", column " + problem.column() + ": " + problem.message());
        status.setText("Syntax error; the file has not been changed.");
        final int line = Math.max(0, Math.min(problem.line() - 1, editor.getLineCount() - 1));
        final int offset = editor.getOffsetAtLine(line) + Math.min(Math.max(0, problem.column() - 1), editor.getLine(line).length());
        editor.setSelection(offset); editor.showSelection(); editor.setFocus();
    }

    private boolean saveChanges() {
        if (!isDirty()) { return true; }
        final CodexConfigFile.Document loaded = document;
        final String text = editor.getText();
        final CodexConfigFile.Document[] saved = new CodexConfigFile.Document[1];
        try {
            // The standard Eclipse progress dialog runs disk/parser work off SWT and pumps its
            // event loop. It also lets Apply and Close wait for a real result instead of losing
            // an asynchronous save error after the preferences dialog has disappeared.
            new ProgressMonitorDialog(getShell()).run(true, false, monitor -> {
                monitor.beginTask("Saving Codex CLI config.toml", 1);
                try { saved[0] = CodexConfigFile.save(loaded, text); }
                catch (final Exception ex) { throw new InvocationTargetException(ex); }
                finally { monitor.done(); }
            });
            document = saved[0]; setErrorMessage(null);
            status.setText("Saved. Reconnect Codex to apply startup changes."); updateButtons();
            return true;
        } catch (final InvocationTargetException ex) {
            if (ex.getCause() instanceof CodexConfigFile.SyntaxException syntax) { showProblem(syntax.problem); }
            else { setErrorMessage("Unable to save config.toml: " + ex.getCause().getMessage()); status.setText("Not saved. Your edits are still here."); }
            return false;
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt(); status.setText("Save interrupted; reload the file to check its state."); return false;
        }
    }

    @Override public boolean performOk() { return editor == null || loading || saveChanges(); }
    @Override public void dispose() { disposed = true; worker.shutdownNow(); super.dispose(); }
}
