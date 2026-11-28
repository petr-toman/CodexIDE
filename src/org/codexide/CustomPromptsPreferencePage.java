package org.codexide;

import java.util.ArrayList;

import org.codexide.codex.model.ApprovalPolicy;
import org.codexide.codex.model.ThreadStartParams;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ModifyEvent;
import org.eclipse.swt.events.ModifyListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.List;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/**
 * "Codex &gt; Custom prompts" preference page: edits the {@link CustomPrompt}
 * table that builds the editor "Codex" context menu. The left side lists the
 * prompt labels, with <em>New Prompt</em> / <em>Remove</em> buttons above it;
 * selecting an entry shows, on the right, a text field for its name, a large
 * text area for the prompt itself, and the per-prompt overrides: the
 * "show directly in the context menu" and "auto execute" flags plus the mode
 * (sandbox), approval policy, model and reasoning effort to run the conversation with (each
 * defaulting to "use the default"). The table is saved to the plugin preference store on OK/Apply
 * ({@link CustomPromptStore}); "Restore Defaults" brings back the built-in
 * prompts.
 */
public final class CustomPromptsPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    /** Mode selector: label shown / stored value (index 0 = "use the default", null). */
    private static final String[] MODE_LABELS = {
        "Default", "Chat (read-only)", "Code (workspace write)", "Agent (Full Access)", "Plan" };
    private static final String[] MODE_VALUES = {
        null, ThreadStartParams.SANDBOX_READ_ONLY,
        ThreadStartParams.SANDBOX_WORKSPACE_WRITE, ThreadStartParams.SANDBOX_DANGER_FULL_ACCESS,
        CustomPrompt.MODE_PLAN };

    /** Approval selector: label shown / policy wire value stored (index 0 = "use the default", null). */
    private static final String[] APPROVAL_LABELS = {
        "Default", "Ask for approval", "Ask before untrusted actions", "Auto-approve everything" };
    private static final String[] APPROVAL_VALUES = {
        null, ApprovalPolicy.ON_REQUEST.wire(),
        ApprovalPolicy.UNLESS_TRUSTED.wire(), ApprovalPolicy.NEVER.wire() };

    /** Working copy of the table; written to the store by {@link #performOk()}. */
    private final java.util.List<CustomPrompt> prompts = new ArrayList<CustomPrompt>();

    private List promptList;
    private Button removeButton;
    private Text nameText;
    private Text promptText;
    private Button topLevelCheck;
    private Button autoExecuteCheck;
    private Combo modeCombo;
    private Combo approvalCombo;
    private Combo modelCombo;
    private Combo effortCombo;
    /** Wire values behind the effort combo items (index 0 = "use the default", null). */
    private String[] effortValues = { null };
    /** Guards against Modify events fired while the fields are being (re)populated. */
    private boolean updatingFields;

    public CustomPromptsPreferencePage() {
        setDescription("Prompts shown in the \"Codex\" context menu of the code editor. "
                + "Each prompt uses the current file (or selection) as context and can either "
                + "run immediately or remain editable in the new conversation.");
    }

    @Override
    public void init(final IWorkbench workbench) {
        // Nothing to prepare: the table lives in the plugin preference store.
    }

    @Override
    protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(2, false));
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        createListSide(area);
        createDetailSide(area);

        prompts.addAll(CustomPromptStore.load());
        refreshList(prompts.isEmpty() ? -1 : 0);
        return area;
    }

    /** Left side: New Prompt / Remove buttons above the label list. */
    private void createListSide(final Composite parent) {
        final Composite left = new Composite(parent, SWT.NONE);
        final GridLayout layout = new GridLayout(2, true);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        left.setLayout(layout);
        left.setLayoutData(new GridData(SWT.FILL, SWT.FILL, false, true));

        final Button newButton = new Button(left, SWT.PUSH);
        newButton.setText("New Prompt");
        newButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        newButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                addPrompt();
            }
        });

        removeButton = new Button(left, SWT.PUSH);
        removeButton.setText("Remove");
        removeButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        removeButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                removeSelectedPrompt();
            }
        });

        promptList = new List(left, SWT.BORDER | SWT.SINGLE | SWT.V_SCROLL);
        final GridData listData = new GridData(SWT.FILL, SWT.FILL, true, true);
        listData.horizontalSpan = 2;
        listData.widthHint = 200;
        listData.heightHint = 320;
        promptList.setLayoutData(listData);
        promptList.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                showSelectedPrompt();
            }
        });
    }

    /** Right side: name field + large prompt text area. */
    private void createDetailSide(final Composite parent) {
        final Composite right = new Composite(parent, SWT.NONE);
        final GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        right.setLayout(layout);
        right.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        final Label nameLabel = new Label(right, SWT.NONE);
        nameLabel.setText("Name");
        nameLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        nameText = new Text(right, SWT.BORDER | SWT.SINGLE);
        nameText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        nameText.addModifyListener(new ModifyListener() {
            @Override
            public void modifyText(final ModifyEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt == null) {
                    return;
                }
                prompt.name(nameText.getText());
                // Keep the list label in sync without rebuilding it (focus stays in the field).
                promptList.setItem(promptList.getSelectionIndex(), listLabel(prompt));
            }
        });

        final Label promptLabel = new Label(right, SWT.NONE);
        promptLabel.setText("Prompt");
        promptLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.TOP, false, false));
        promptText = new Text(right, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        final GridData promptData = new GridData(SWT.FILL, SWT.FILL, true, true);
        promptData.widthHint = 400;
        promptData.heightHint = 320;
        promptText.setLayoutData(promptData);
        promptText.addModifyListener(new ModifyListener() {
            @Override
            public void modifyText(final ModifyEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt != null) {
                    prompt.prompt(promptText.getText());
                }
            }
        });

        // Empty cell under the "Prompt" label so the checkbox lines up with the text field.
        new Label(right, SWT.NONE);
        topLevelCheck = new Button(right, SWT.CHECK);
        topLevelCheck.setText("Show directly in the context menu");
        topLevelCheck.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        topLevelCheck.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt != null) {
                    prompt.topLevel(topLevelCheck.getSelection());
                }
            }
        });

        new Label(right, SWT.NONE);
        autoExecuteCheck = new Button(right, SWT.CHECK);
        autoExecuteCheck.setText("Auto execute");
        autoExecuteCheck.setToolTipText("Immediately send the prompt when the conversation is created; "
                + "when disabled, leave it in the input field for review or editing.");
        autoExecuteCheck.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        autoExecuteCheck.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt != null) {
                    prompt.autoExecute(autoExecuteCheck.getSelection());
                }
            }
        });

        modeCombo = createChoiceRow(right, "Mode", MODE_LABELS,
                "How the conversation runs; \"Default\" keeps the workspace-write sandbox, "
                        + "\"Plan\" runs read-only and asks the agent to propose a plan.");
        modeCombo.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt != null) {
                    prompt.mode(MODE_VALUES[modeCombo.getSelectionIndex()]);
                }
            }
        });

        approvalCombo = createChoiceRow(right, "Approval", APPROVAL_LABELS,
                "When Codex asks for approval; \"Default\" keeps the server's approval policy.");
        approvalCombo.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt != null) {
                    prompt.approval(APPROVAL_VALUES[approvalCombo.getSelectionIndex()]);
                }
            }
        });

        final Label modelLabel = new Label(right, SWT.NONE);
        modelLabel.setText("Model");
        modelLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        modelCombo = new Combo(right, SWT.DROP_DOWN);
        modelCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        modelCombo.setToolTipText("Model id (leave empty for the default; choose from the list or type a custom id)");
        modelCombo.addModifyListener(new ModifyListener() {
            @Override
            public void modifyText(final ModifyEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                if (prompt != null) {
                    prompt.model(modelCombo.getText());
                    // The efforts offered depend on the model; keep the stored value if the new
                    // model still supports it, drop back to "Default" otherwise.
                    if (effortCombo != null && !effortCombo.isDisposed()) {
                        updateEffortItems(prompt.effort());
                        final int index = effortCombo.getSelectionIndex();
                        prompt.effort(index >= 0 && index < effortValues.length ? effortValues[index] : null);
                    }
                }
            }
        });

        final Label effortLabel = new Label(right, SWT.NONE);
        effortLabel.setText("Effort");
        effortLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        effortCombo = new Combo(right, SWT.READ_ONLY);
        effortCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        effortCombo.setToolTipText("Reasoning effort for this prompt; \"Default\" keeps the model's default effort. "
                + "The choices follow the selected model.");
        effortCombo.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (updatingFields) {
                    return;
                }
                final CustomPrompt prompt = selectedPrompt();
                final int index = effortCombo.getSelectionIndex();
                if (prompt != null && index >= 0 && index < effortValues.length) {
                    prompt.effort(effortValues[index]);
                }
            }
        });
        updateEffortItems(null);
        loadModelIds();
    }

    /** One "label + read-only drop-down" row (caption in the first column, combo in the second). */
    private static Combo createChoiceRow(final Composite parent, final String label, final String[] items,
            final String tooltip) {
        final Label caption = new Label(parent, SWT.NONE);
        caption.setText(label);
        caption.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        final Combo combo = new Combo(parent, SWT.READ_ONLY);
        combo.setItems(items);
        combo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        combo.setToolTipText(tooltip);
        return combo;
    }

    // ------------------------------------------------------------------
    // Model <-> widgets
    // ------------------------------------------------------------------

    private CustomPrompt selectedPrompt() {
        final int index = promptList == null ? -1 : promptList.getSelectionIndex();
        return index < 0 || index >= prompts.size() ? null : prompts.get(index);
    }

    private static String listLabel(final CustomPrompt prompt) {
        final String name = prompt.name().trim();
        return name.isEmpty() ? "(unnamed)" : name;
    }

    /** Rebuilds the list from the model and selects {@code index} (-1 for none). */
    private void refreshList(final int index) {
        promptList.removeAll();
        for (final CustomPrompt prompt : prompts) {
            promptList.add(listLabel(prompt));
        }
        if (index >= 0 && index < prompts.size()) {
            promptList.select(index);
        }
        showSelectedPrompt();
    }

    /** Fills the detail fields from the selection (empty and disabled when none). */
    private void showSelectedPrompt() {
        final CustomPrompt prompt = selectedPrompt();
        updatingFields = true;
        try {
            nameText.setText(prompt == null ? "" : prompt.name());
            promptText.setText(prompt == null ? "" : prompt.prompt());
            topLevelCheck.setSelection(prompt != null && prompt.topLevel());
            autoExecuteCheck.setSelection(prompt != null && prompt.autoExecute());
            modeCombo.select(indexOf(MODE_VALUES, prompt == null ? null : prompt.mode()));
            approvalCombo.select(indexOf(APPROVAL_VALUES, prompt == null ? null : prompt.approval()));
            modelCombo.setText(prompt == null || prompt.model() == null ? "" : prompt.model());
            updateEffortItems(prompt == null ? null : prompt.effort());
        } finally {
            updatingFields = false;
        }
        nameText.setEnabled(prompt != null);
        promptText.setEnabled(prompt != null);
        topLevelCheck.setEnabled(prompt != null);
        autoExecuteCheck.setEnabled(prompt != null);
        modeCombo.setEnabled(prompt != null);
        approvalCombo.setEnabled(prompt != null);
        modelCombo.setEnabled(prompt != null);
        effortCombo.setEnabled(prompt != null);
        removeButton.setEnabled(prompt != null);
    }

    /**
     * UI thread only: (re)fills the effort combo with "Default" plus the efforts supported by the
     * model currently in the model combo (every known effort when the model is unknown to the
     * catalog), then selects {@code effortValue} when still offered, "Default" otherwise.
     */
    private void updateEffortItems(final String effortValue) {
        if (effortCombo == null || effortCombo.isDisposed()) {
            return;
        }
        final ModelCatalog catalog = CodexPlugin.getDefault().session().modelCatalog();
        final String modelId = modelCombo.getText().trim();
        final java.util.List<org.codexide.codex.model.ReasoningEffort> efforts =
                catalog.effortsFor(modelId.isEmpty() ? null : modelId);
        effortValues = new String[efforts.size() + 1];
        final String[] labels = new String[efforts.size() + 1];
        labels[0] = "Default";
        for (int i = 0; i < efforts.size(); i++) {
            final String wire = efforts.get(i).wire();
            effortValues[i + 1] = wire;
            labels[i + 1] = Character.toUpperCase(wire.charAt(0)) + wire.substring(1);
        }
        effortCombo.setItems(labels);
        effortCombo.select(indexOf(effortValues, effortValue));
    }

    /** Index of {@code value} in {@code values} (0 when absent, so an unknown value shows "Default"). */
    private static int indexOf(final String[] values, final String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null ? value == null : values[i].equals(value)) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Fills the model drop-down from the session {@link ModelCatalog} (cached at plugin startup),
     * once the session is connected. Best-effort: the field stays editable, so a custom or hidden
     * model id typed by the user still works, and a failure just leaves the drop-down empty.
     */
    private void loadModelIds() {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (modelCombo == null || modelCombo.isDisposed() || error != null) {
                return;
            }
            final CodexUiSession session = CodexPlugin.getDefault().session();
            session.execute(new Runnable() {
                @Override
                public void run() {
                    final ModelCatalog catalog = session.modelCatalog();
                    if (!catalog.isLoaded()) {
                        // Startup load failed or has not landed: retry on this worker thread.
                        catalog.load(session.client());
                    }
                    final java.util.List<String> ids = new ArrayList<String>();
                    for (final org.codexide.codex.model.Model entry : catalog.models()) {
                        final String id = ModelCatalog.modelId(entry);
                        if (id != null && !id.isEmpty() && !ids.contains(id)) {
                            ids.add(id);
                        }
                    }
                    populateModelCombo(ids.toArray(new String[ids.size()]));
                }
            });
        });
    }

    /** Sets the drop-down items without losing the current (per-prompt) text. UI thread, safe if gone. */
    private void populateModelCombo(final String[] ids) {
        if (modelCombo == null || modelCombo.isDisposed()) {
            return;
        }
        modelCombo.getDisplay().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (modelCombo.isDisposed()) {
                    return;
                }
                final String current = modelCombo.getText();
                updatingFields = true;
                try {
                    modelCombo.setItems(ids);
                    modelCombo.setText(current);
                    // The catalog is loaded by now: narrow the effort list to the current model.
                    final CustomPrompt prompt = selectedPrompt();
                    updateEffortItems(prompt == null ? null : prompt.effort());
                } finally {
                    updatingFields = false;
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // Buttons
    // ------------------------------------------------------------------

    private void addPrompt() {
        prompts.add(new CustomPrompt("New prompt", ""));
        refreshList(prompts.size() - 1);
        nameText.setFocus();
        nameText.selectAll();
    }

    private void removeSelectedPrompt() {
        final int index = promptList.getSelectionIndex();
        if (index < 0 || index >= prompts.size()) {
            return;
        }
        prompts.remove(index);
        refreshList(Math.min(index, prompts.size() - 1));
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void performDefaults() {
        prompts.clear();
        prompts.addAll(CustomPromptStore.defaults());
        refreshList(prompts.isEmpty() ? -1 : 0);
        super.performDefaults();
    }

    @Override
    public boolean performOk() {
        CustomPromptStore.save(prompts);
        return true;
    }
}
