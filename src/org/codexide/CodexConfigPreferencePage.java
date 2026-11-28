package org.codexide;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.json.JSONObject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/**
 * "Codex &gt; Configuration" preference page: reads the effective Codex config
 * ({@code config/read}) and lets the user override the model, sandbox mode,
 * approval policy, reasoning effort, and developer instructions via
 * {@code config/value/write}. The values are written when the user presses the
 * standard "Apply and Close" button ({@link #performOk()}); failures are shown
 * in an error dialog.
 */
public final class CodexConfigPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private static final Logger LOGGER = Logger.getLogger(CodexConfigPreferencePage.class.getName());

    private static final String[] SANDBOX_MODES = { "read-only", "workspace-write", "danger-full-access" };
    private static final String[] SANDBOX_LABELS = { "Read-only", "Workspace write", "Full access" };
    private static final int DEFAULT_SANDBOX_INDEX = 1; // workspace-write

    private static final String[] APPROVAL_VALUES = { "on-request", "never" };
    private static final String[] APPROVAL_LABELS = { "Ask on request", "Never ask" };
    private static final int DEFAULT_APPROVAL_INDEX = 0; // on-request

    private Combo sandboxCombo;
    private Combo approvalCombo;
    private Combo effortCombo;
    private Combo modelCombo;
    private Text instructionsText;
    private boolean connected;
    private String loadedValues;
    /** Wire values behind the effort combo items; rebuilt from the model catalog per model. */
    private String[] effortValues = new String[0];

    public CodexConfigPreferencePage() {
        noDefaultAndApplyButton();
    }

    @Override
    public void init(final IWorkbench workbench) {
        // Nothing to prepare.
    }

    @Override
    protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(2, false));
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Model
        Label label = new Label(area, SWT.NONE);
        label.setText("Model");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        modelCombo = new Combo(area, SWT.DROP_DOWN);
        final GridData modelData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        modelData.widthHint = 220;
        modelCombo.setLayoutData(modelData);
        modelCombo.setToolTipText("Model id (choose from the list or type a custom id, e.g. gpt-5, o4-mini)");
        // The efforts offered below depend on the chosen model (per the cached model/list).
        modelCombo.addModifyListener(new org.eclipse.swt.events.ModifyListener() {
            @Override
            public void modifyText(final org.eclipse.swt.events.ModifyEvent event) {
                updateEffortCombo(selectedEffortValue());
            }
        });
        // Reasoning effort
        label = new Label(area, SWT.NONE);
        label.setText("Reasoning effort");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        effortCombo = new Combo(area, SWT.READ_ONLY);
        effortCombo.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        effortCombo.setToolTipText("Reasoning effort; the choices follow the selected model");
        updateEffortCombo(null);
        // Sandbox mode
        label = new Label(area, SWT.NONE);
        label.setText("Sandbox mode");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        sandboxCombo = new Combo(area, SWT.READ_ONLY);
        sandboxCombo.setItems(SANDBOX_LABELS);
        sandboxCombo.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // Approval policy
        label = new Label(area, SWT.NONE);
        label.setText("Approval policy");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        approvalCombo = new Combo(area, SWT.READ_ONLY);
        approvalCombo.setItems(APPROVAL_LABELS);
        approvalCombo.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

      

        // Developer instructions
        label = new Label(area, SWT.NONE);
        label.setText("Instructions");
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.TOP, false, false));
        instructionsText = new Text(area, SWT.MULTI | SWT.BORDER | SWT.V_SCROLL);
        final GridData instructionsData = new GridData(SWT.FILL, SWT.FILL, true, true);
        instructionsData.heightHint = 80;
        instructionsText.setLayoutData(instructionsData);
        instructionsText.setToolTipText("Developer instructions prepended to every turn");

        // No Save button and no status line: the standard "Apply and Close" button
        // drives performOk(), and failures are surfaced through an error dialog.
        setControlsEnabled(false);
        connect();
        return area;
    }

    private void setControlsEnabled(final boolean enabled) {
        if (sandboxCombo != null && !sandboxCombo.isDisposed()) {
            sandboxCombo.setEnabled(enabled);
        }
        if (approvalCombo != null && !approvalCombo.isDisposed()) {
            approvalCombo.setEnabled(enabled);
        }
        if (effortCombo != null && !effortCombo.isDisposed()) {
            effortCombo.setEnabled(enabled);
        }
        if (modelCombo != null && !modelCombo.isDisposed()) {
            modelCombo.setEnabled(enabled);
        }
        if (instructionsText != null && !instructionsText.isDisposed()) {
            instructionsText.setEnabled(enabled);
        }
    }

    private void connect() {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (modelCombo == null || modelCombo.isDisposed()) {
                return;
            }
            if (error != null) {
                connected = false;
                showError("Unable to connect to the Codex app-server:\n" + error.getMessage());
                return;
            }
            connected = true;
            setControlsEnabled(true);
            loadConfig();
        });
    }

    private void loadConfig() {
        if (!connected) {
            connect();
            return;
        }
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject result = session.client().config().read();
                    final JSONObject config = result.optJSONObject("config");
                    if (config == null) {
                        showError("The Codex app-server returned no configuration.");
                        return;
                    }
                    final String model = configString(config, "model");
                    final String sandboxMode = configString(config, "sandbox_mode");
                    final String approvalPolicy = configString(config, "approval_policy");
                    final String reasoningEffort = configString(config, "model_reasoning_effort");
                    final String instructions = configString(config, "instructions");
                    final String[] models = loadModelIds();
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            populateModelCombo(models, model);
                            selectCombo(sandboxCombo, SANDBOX_MODES, sandboxMode, DEFAULT_SANDBOX_INDEX);
                            selectCombo(approvalCombo, APPROVAL_VALUES, approvalPolicy, DEFAULT_APPROVAL_INDEX);
                            updateEffortCombo(reasoningEffort.isEmpty() ? null : reasoningEffort);
                            instructionsText.setText(instructions);
                            loadedValues = formValues();
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to read Codex config", ex);
                    showError("Unable to read the Codex configuration:\n" + ex.getMessage());
                }
            }
        });
    }

    /**
     * Model ids from the session {@link ModelCatalog} (cached at plugin startup). Runs on the
     * session worker thread, so a missed startup load is retried here synchronously. Returns an
     * empty array (never null) if the list cannot be retrieved, so the model combo degrades to a
     * plain editable field.
     */
    private String[] loadModelIds() {
        final CodexUiSession session = CodexPlugin.getDefault().session();
        final ModelCatalog catalog = session.modelCatalog();
        if (!catalog.isLoaded()) {
            catalog.load(session.client());
        }
        final java.util.List<String> ids = new java.util.ArrayList<String>();
        for (final org.codexide.codex.model.Model entry : catalog.models()) {
            final String id = ModelCatalog.modelId(entry);
            if (id != null && !id.isEmpty() && !ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids.toArray(new String[ids.size()]);
    }

    /**
     * Populates the model combo with the discovered ids and sets its current
     * value. If {@code current} is not among the fetched ids (custom/hidden
     * model) it is kept as the free-text value so it is not lost on save.
     */
    private void populateModelCombo(final String[] models, final String current) {
        if (modelCombo == null || modelCombo.isDisposed()) {
            return;
        }
        modelCombo.setItems(models);
        modelCombo.setText(current == null ? "" : current);
    }

    /** Wire value of the currently selected effort, or null when none is selected. */
    private String selectedEffortValue() {
        final int index = effortCombo == null || effortCombo.isDisposed() ? -1 : effortCombo.getSelectionIndex();
        return index >= 0 && index < effortValues.length ? effortValues[index] : null;
    }

    /**
     * UI thread only: (re)fills the effort combo with the efforts supported by the model currently
     * typed in the model combo (every known effort when the model is unknown to the catalog), then
     * selects {@code desired}, falling back to the model's default effort, then "medium".
     */
    private void updateEffortCombo(final String desired) {
        if (effortCombo == null || effortCombo.isDisposed()) {
            return;
        }
        final ModelCatalog catalog = CodexPlugin.getDefault().session().modelCatalog();
        final String modelId = modelCombo == null || modelCombo.isDisposed() ? "" : modelCombo.getText().trim();
        final java.util.List<org.codexide.codex.model.ReasoningEffort> efforts =
                catalog.effortsFor(modelId.isEmpty() ? null : modelId);
        effortValues = new String[efforts.size()];
        final String[] labels = new String[efforts.size()];
        for (int i = 0; i < efforts.size(); i++) {
            final String wire = efforts.get(i).wire();
            effortValues[i] = wire;
            labels[i] = Character.toUpperCase(wire.charAt(0)) + wire.substring(1);
        }
        effortCombo.setItems(labels);
        int index = indexOfValue(desired);
        if (index < 0) {
            final org.codexide.codex.model.ReasoningEffort modelDefault = catalog.defaultEffortFor(modelId);
            index = modelDefault == null ? -1 : indexOfValue(modelDefault.wire());
        }
        if (index < 0) {
            index = indexOfValue("medium");
        }
        effortCombo.select(index < 0 ? 0 : index);
    }

    private int indexOfValue(final String value) {
        if (value == null) {
            return -1;
        }
        for (int i = 0; i < effortValues.length; i++) {
            if (value.equals(effortValues[i])) {
                return i;
            }
        }
        return -1;
    }

    private String formValues() {
        return modelCombo.getText() + '\0' + sandboxCombo.getSelectionIndex() + '\0'
                + approvalCombo.getSelectionIndex() + '\0' + selectedEffortValue() + '\0' + instructionsText.getText();
    }

    /**
     * Writes the edited values back to the app-server when the user presses
     * "Apply and Close". The writes run on the session worker; this UI-thread
     * call waits for them so it can keep the page open and show an error dialog
     * if the save fails. Returns {@code true} to let the dialog close.
     */
    @Override
    public boolean performOk() {
        if (!connected || loadedValues == null || loadedValues.equals(formValues())) {
            // Do not rewrite unchanged fields: the raw CLI editor or another client may have
            // edited config.toml while this preferences dialog was open.
            return true;
        }
        final String model = modelCombo.getText().trim();
        final int sandboxIndex = sandboxCombo.getSelectionIndex();
        final int approvalIndex = approvalCombo.getSelectionIndex();
        final String effort = selectedEffortValue();
        final String instructions = instructionsText.getText().trim();

        final CodexUiSession session = CodexPlugin.getDefault().session();
        final CountDownLatch latch = new CountDownLatch(1);
        final Exception[] failure = new Exception[1];
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final org.codexide.codex.api.ConfigApi configApi = session.client().config();
                    configApi.valueWrite("model", model.isEmpty() ? JSONObject.NULL : model);
                    if (sandboxIndex >= 0) {
                        configApi.valueWrite("sandbox_mode", SANDBOX_MODES[sandboxIndex]);
                    }
                    if (approvalIndex >= 0) {
                        configApi.valueWrite("approval_policy", APPROVAL_VALUES[approvalIndex]);
                    }
                    if (effort != null) {
                        configApi.valueWrite("model_reasoning_effort", effort);
                    }
                    configApi.valueWrite("instructions", instructions.isEmpty() ? JSONObject.NULL : instructions);
                } catch (final Exception ex) {
                    failure[0] = ex;
                } finally {
                    latch.countDown();
                }
            }
        });

        try {
            if (!latch.await(30, TimeUnit.SECONDS)) {
                MessageDialog.openError(getShell(), "Codex configuration",
                        "Timed out while saving the Codex configuration.");
                return false;
            }
        } catch (final InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        }

        if (failure[0] != null) {
            LOGGER.log(Level.WARNING, "Unable to write Codex config", failure[0]);
            CodexPlugin.log(IStatus.WARNING, "Config write failed", failure[0]);
            MessageDialog.openError(getShell(), "Codex configuration",
                    "Unable to save the Codex configuration:\n" + failure[0].getMessage());
            return false;
        }
        final org.eclipse.jface.preference.IPreferenceStore local = CodexPlugin.getDefault().getPreferenceStore();
        local.setValue(ConversationPreferences.MODEL, model);
        local.setValue(ConversationPreferences.EFFORT, effort == null ? "" : effort);
        if (sandboxIndex >= 0) { local.setValue(ConversationPreferences.MODE, sandboxIndex); }
        if (approvalIndex >= 0) { local.setValue(ConversationPreferences.APPROVAL, APPROVAL_VALUES[approvalIndex]); }
        CodexPlugin.flushPreferences();
        loadedValues = formValues();
        return true;
    }

    private static void selectCombo(final Combo combo, final String[] values, final String value,
            final int defaultIndex) {
        if (combo == null || combo.isDisposed()) {
            return;
        }
        if (value != null) {
            for (int i = 0; i < values.length; i++) {
                if (values[i].equals(value)) {
                    combo.select(i);
                    return;
                }
            }
        }
        // No value from the server (or an unknown one): fall back to a sensible default
        // so the combo is never left blank.
        combo.select(defaultIndex);
    }

    /**
     * Reads a string config value, returning {@code ""} for absent or JSON-null
     * values. Needed because {@code JSONObject.optString} stringifies JSON null
     * to the literal {@code "null"} instead of using the fallback.
     */
    private static String configString(final JSONObject config, final String key) {
        final String value = org.codexide.codex.model.JsonSupport.optStringOrNull(config, key);
        return value == null ? "" : value;
    }

    /** Shows a modal error dialog on the UI thread. Safe to call from any thread. */
    private void showError(final String message) {
        asyncExec(new Runnable() {
            @Override
            public void run() {
                MessageDialog.openError(getShell(), "Codex configuration", message);
            }
        });
    }

    /** Runs {@code runnable} on the UI thread, skipping it if the page is gone. */
    private void asyncExec(final Runnable runnable) {
        final Combo target = modelCombo;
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
}
