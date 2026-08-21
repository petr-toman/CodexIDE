package org.codexide;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.model.JsonSupport;
import org.codexide.json.JSONObject;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/**
 * "Codex &gt; Experimental Features" preference page: lists the app-server's experimental feature
 * flags ({@code experimentalFeature/list}) grouped by lifecycle stage — one tab per stage — and
 * toggles them through {@code experimentalFeature/enablement/set}. Each row shows the (bold)
 * display name on the first line and the description on the second; the checkbox reflects whether
 * the feature is currently enabled.
 *
 * <p>
 * Enablement is process-wide and applies to the running codex app-server session; features whose
 * defaults changed are re-read on the next connection.
 */
public final class ExperimentalFeaturesPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private static final Logger LOGGER = Logger.getLogger(ExperimentalFeaturesPreferencePage.class.getName());

    /** Maximum number of characters of the description shown on the second line. */
    private static final int DESCRIPTION_MAX = 300;

    private static final int LIST_LIMIT = 200;

    /** Stages that get their own tab, in display order. The retired {@code removed} stage is hidden. */
    private static final String[] STAGES = {"stable", "beta", "underDevelopment", "deprecated"};

    /** Human-readable tab titles, aligned index-for-index with {@link #STAGES}. */
    private static final String[] STAGE_TITLES = {"Stable", "Beta", "Under development", "Deprecated"};

    /**
     * Display name for one feature: its stable config key turned into a readable label — underscores
     * become spaces and the first letter is capitalised (e.g. {@code code_mode} -&gt; "Code mode").
     */
    private static String displayName(final JSONObject feature) {
        final String name = JsonSupport.optStringOrNull(feature, "name");
        if (name == null) {
            return "(unnamed)";
        }
        final String spaced = name.replace('_', ' ').trim();
        if (spaced.isEmpty()) {
            return name;
        }
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    /** First-line label for one feature: its (bold) display name plus the default marker. */
    private static String label(final JSONObject feature) {
        final StringBuilder text = new StringBuilder(displayName(feature));
        if (feature.optBoolean("defaultEnabled", false)) {
            text.append("  (default on)");
        }
        return text.toString();
    }

    /** Second-line label: the description (or announcement) trimmed with an ellipsis. */
    private static String descriptionLine(final JSONObject feature) {
        String raw = JsonSupport.optStringOrNull(feature, "description");
        if (raw == null) {
            raw = JsonSupport.optStringOrNull(feature, "announcement");
        }
        if (raw == null) {
            // Non-beta features carry no copy; show the stable config key instead.
            final String name = JsonSupport.optStringOrNull(feature, "name");
            return name == null ? "" : name;
        }
        final String trimmed = raw.trim().replace('\n', ' ');
        if (trimmed.length() <= DESCRIPTION_MAX) {
            return trimmed;
        }
        return trimmed.substring(0, DESCRIPTION_MAX) + "...";
    }

    /** One table per stage, keyed by the stage id, in the order of {@link #STAGES}. */
    private final Map<String, Table> tablesByStage = new LinkedHashMap<String, Table>();
    private Font listBoldFont;
    private Button refreshButton;
    private Button restartButton;
    private Label statusLabel;

    private boolean connected;

    public ExperimentalFeaturesPreferencePage() {
        setDescription("Experimental Codex features, grouped by lifecycle stage. Toggling a "
                + "feature's checkbox is saved and applied the next time the codex app-server starts.");
    }

    @Override
    public void init(final IWorkbench workbench) {
        // Nothing to prepare: the page talks directly to the app-server.
    }

    // ------------------------------------------------------------------
    // UI
    // ------------------------------------------------------------------

    @Override
    protected Control createContents(final Composite parent) {
        final Composite area = new Composite(parent, SWT.NONE);
        area.setLayout(new GridLayout(1, false));
        area.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        listBoldFont = boldFont(area);

        final TabFolder tabFolder = new TabFolder(area, SWT.TOP);
        final GridData tabData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tabData.heightHint = 320;
        tabData.widthHint = 480;
        tabFolder.setLayoutData(tabData);
        for (int i = 0; i < STAGES.length; i++) {
            createFeatureTab(tabFolder, STAGES[i], STAGE_TITLES[i]);
        }

        createButtonBar(area);

        statusLabel = new Label(area, SWT.WRAP);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Connecting to codex app-server");

        updateButtons();
        connect();
        return area;
    }

    /** Adds a tab holding a checkbox table for one stage. */
    private void createFeatureTab(final TabFolder folder, final String stage, final String title) {
        final TabItem tab = new TabItem(folder, SWT.NONE);
        tab.setText(title);

        final Composite page = new Composite(folder, SWT.NONE);
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        page.setLayout(layout);

        final Table table = new Table(page, SWT.BORDER | SWT.SINGLE | SWT.CHECK | SWT.V_SCROLL | SWT.FULL_SELECTION);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        final TableColumn column = new TableColumn(table, SWT.LEFT);
        // Keep the single column as wide as the table so both text lines get the full width.
        table.addListener(SWT.Resize, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                column.setWidth(table.getClientArea().width);
            }
        });

        // Owner-draw: each row shows the feature name in bold on the first line and the truncated
        // description on the second line. Reserve enough height for both lines first
        table.addListener(SWT.MeasureItem, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                event.height = event.gc.getFontMetrics().getHeight() * 2 + 6;
            }
        });
        // then paint the two lines ourselves.
        table.addListener(SWT.PaintItem, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                final TableItem item = (TableItem) event.item;
                final Object data = item.getData();
                if (!(data instanceof JSONObject)) {
                    return;
                }
                final JSONObject feature = (JSONObject) data;
                final GC gc = event.gc;
                final int x = event.x + 2;
                final int lineHeight = gc.getFontMetrics().getHeight();
                final int y = event.y + 2;

                final Font previous = gc.getFont();
                if (listBoldFont != null) {
                    gc.setFont(listBoldFont);
                }
                gc.drawString(label(feature), x, y, true);
                gc.setFont(previous);

                gc.drawString(descriptionLine(feature), x, y + lineHeight, true);
            }
        });

        // Toggling the row check enables/disables the feature.
        table.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (event.detail == SWT.CHECK && event.item instanceof TableItem) {
                    toggleFeatureEnabled((TableItem) event.item);
                }
            }
        });

        tab.setControl(page);
        tablesByStage.put(stage, table);
    }

    /** Bottom button bar with the "Restart codex" and "Refresh" actions. */
    private void createButtonBar(final Composite parent) {
        final Composite buttons = new Composite(parent, SWT.NONE);
        final GridLayout buttonLayout = new GridLayout(2, false);
        buttonLayout.marginWidth = 0;
        buttonLayout.marginHeight = 0;
        buttons.setLayout(buttonLayout);
        buttons.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        restartButton = new Button(buttons, SWT.PUSH);
        restartButton.setText("Restart codex");
        restartButton.setToolTipText("Restart the codex app-server so the saved feature choices take effect");
        restartButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        restartButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                restartCodex();
            }
        });

        refreshButton = new Button(buttons, SWT.PUSH);
        refreshButton.setText("Refresh");
        refreshButton.setToolTipText("Re-read the feature flags from the app-server");
        refreshButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        refreshButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                reload();
            }
        });
    }

    /**
     * Restarts the codex app-server (through {@link CodexPlugin#restartSession}) so the saved
     * feature overrides, applied as {@code -c features.*} at spawn, take effect. Warns first when a
     * conversation is mid-turn, since the restart interrupts it. The button bar is disabled for the
     * duration and the feature list is re-read on success.
     */
    private void restartCodex() {
        if (CodexPlugin.getDefault().session().anyTurnInProgress()
                && !MessageDialog.openConfirm(getShell(), "Restart codex",
                        "A conversation is currently running. Restarting codex will interrupt it. "
                                + "Continue?")) {
            return;
        }
        setStatus("Restarting codex…");
        setButtonsEnabled(false);
        CodexPlugin.getDefault().restartSession(new Consumer<Exception>() {
            @Override
            public void accept(final Exception error) {
                if (statusLabel == null || statusLabel.isDisposed()) {
                    return;
                }
                if (error != null) {
                    connected = false;
                    updateButtons();
                    setStatus("Restart failed: " + error.getMessage());
                    return;
                }
                connected = true;
                updateButtons();
                setStatus("codex restarted.");
                reload();
            }
        });
    }

    private static Font boldFont(final Control control) {
        try {
            final FontData[] data = control.getFont().getFontData();
            for (final FontData fd : data) {
                fd.setStyle(fd.getStyle() | SWT.BOLD);
            }
            return new Font(control.getDisplay(), data);
        } catch (final RuntimeException ex) {
            return null;
        }
    }

    @Override
    public void dispose() {
        if (listBoldFont != null && !listBoldFont.isDisposed()) {
            listBoldFont.dispose();
        }
        super.dispose();
    }

    // ------------------------------------------------------------------
    // Connection / listing
    // ------------------------------------------------------------------

    private void connect() {
        CodexPlugin.getDefault().whenConnected(error -> {
            if (statusLabel == null || statusLabel.isDisposed()) {
                return;
            }
            if (error != null) {
                connected = false;
                updateButtons();
                setStatus("Connection error: " + error.getMessage());
                return;
            }
            connected = true;
            updateButtons();
            reload();
        });
    }

    /** Re-lists the feature flags. */
    private void reload() {
        if (!connected) {
            connect();
            return;
        }
        setStatus("Loading features");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final java.util.List<JSONObject> loaded =
                            session.client().models().experimentalFeatureList(LIST_LIMIT).data();
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            populate(loaded);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to read the experimental feature list", ex);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("Unable to read features: " + ex.getMessage());
                        }
                    });
                }
            }
        });
    }

    /** UI thread: rebuilds each tab's table, dispatching every feature to its stage's table. */
    private void populate(final java.util.List<JSONObject> loaded) {
        // A saved override wins over the config-derived "enabled" the list reports, so a toggle
        // survives Refresh even before the process that would apply it (at spawn) has restarted.
        final Map<String, Boolean> overrides = CodexPlugin.getDefault().experimentalFeatureOverrides();
        for (final Table table : tablesByStage.values()) {
            if (!table.isDisposed()) {
                table.removeAll();
            }
        }
        for (final JSONObject row : loaded) {
            if (row == null) {
                continue;
            }
            final Table table = tablesByStage.get(JsonSupport.optStringOrNull(row, "stage"));
            if (table == null || table.isDisposed()) {
                // Unknown or retired ("removed") stage: not surfaced.
                continue;
            }
            final TableItem item = new TableItem(table, SWT.NONE);
            item.setData(row);
            final String name = JsonSupport.optStringOrNull(row, "name");
            final Boolean override = name == null ? null : overrides.get(name);
            item.setChecked(override != null ? override.booleanValue() : row.optBoolean("enabled", false));
        }
        updateButtons();
        setStatus("");
    }

    // ------------------------------------------------------------------
    // Enable / disable
    // ------------------------------------------------------------------

    /**
     * Records the desired enablement for the feature backing {@code item}. The choice is persisted
     * immediately (applied as a config override on the next codex spawn) and, when connected, a
     * best-effort runtime {@code experimentalFeature/enablement/set} is attempted off-thread. The
     * row check is left showing the desired state either way — the durable override backs it, so a
     * later Refresh no longer reverts it even if the running process ignores the runtime toggle.
     */
    private void toggleFeatureEnabled(final TableItem item) {
        final Object data = item.getData();
        if (!(data instanceof JSONObject)) {
            return;
        }
        final JSONObject feature = (JSONObject) data;
        final String name = JsonSupport.optStringOrNull(feature, "name");
        final boolean desired = item.getChecked();
        if (name == null) {
            item.setChecked(!desired);
            return;
        }
        // Durable part: persist the override so the next codex spawn applies it. Everything below
        // is only a best-effort attempt at taking effect in the already-running process.
        CodexPlugin.getDefault().setExperimentalFeatureOverride(name, desired);
        feature.put("enabled", desired);
        if (!connected) {
            setStatus(name + (desired ? " enabled" : " disabled") + " — applied when codex restarts.");
            return;
        }
        setStatus((desired ? "Enabling " : "Disabling ") + name + "…");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final JSONObject enablement = new JSONObject();
                    enablement.put(name, desired);
                    final JSONObject params = new JSONObject();
                    params.put("enablement", enablement);
                    session.client().models().experimentalFeatureEnablementSet(params);
                } catch (final Exception ex) {
                    // The runtime toggle is best-effort (some features only read the flag at
                    // startup); the persisted override still applies on the next codex start.
                    LOGGER.log(Level.WARNING, "Runtime feature toggle was not applied live", ex);
                }
                asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        setStatus(name + (desired ? " enabled" : " disabled")
                                + " — applied when codex restarts.");
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // UI helpers
    // ------------------------------------------------------------------

    private void updateButtons() {
        setButtonsEnabled(connected);
    }

    private void setButtonsEnabled(final boolean enabled) {
        if (refreshButton != null && !refreshButton.isDisposed()) {
            refreshButton.setEnabled(enabled);
        }
        if (restartButton != null && !restartButton.isDisposed()) {
            restartButton.setEnabled(enabled);
        }
    }

    private void setStatus(final String text) {
        if (statusLabel != null && !statusLabel.isDisposed()) {
            statusLabel.setText(text == null ? "" : text);
            statusLabel.getParent().layout(true, true);
        }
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
}
