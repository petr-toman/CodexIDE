package org.codexide;

import java.io.File;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.api.SkillApi;
import org.codexide.codex.model.Skill;
import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

/**
 * "Codex &gt; Skills" preference page: manages the skills the App Server discovers. The page lists
 * the user skills&mdash;each shown on two lines, the (bold) name then a truncated
 * description&mdash;with a <em>Refresh</em> button to re-scan them and an <em>Open skills
 * folder</em> button that opens the user skills directory in the OS file browser.
 *
 * <p>
 * Viewing/editing a skill is delegated to Eclipse's built-in markdown editor: double-clicking a
 * skill (or pressing <em>Open in editor</em>) opens its {@code SKILL.md} in the workbench editor
 * registered for Markdown via {@link IDE#openEditorOnFileStore}. Because that editor lives in the
 * workbench and this page is a modal dialog, opening a skill closes the Preferences dialog so the
 * editor becomes visible. After editing in Eclipse, use <em>Refresh</em> to make the app-server
 * re-scan the skills.
 */
public final class SkillsPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private static final Logger LOGGER = Logger.getLogger(SkillsPreferencePage.class.getName());

    /** Maximum number of characters of the description shown on the second line. */
    private static final int DESCRIPTION_MAX = 300;

    /** First-line label for one skill: its (bold) name plus a disabled marker. */
    private static String label(final Skill skill) {
        final StringBuilder text = new StringBuilder(skill.name() == null ? "(unnamed)" : skill.name());

        if (!skill.enabled()) {
            text.append("  (disabled)");
        }
        return text.toString();
    }

    /**
     * Second-line label: the description trimmed to {@link #DESCRIPTION_MAX} chars with an
     * ellipsis.
     */
    private static String descriptionLine(final Skill skill) {
        final String raw = skill.description();
        if (raw == null) {
            return "";
        }
        final String trimmed = raw.trim();
        if (trimmed.length() <= DESCRIPTION_MAX) {
            return trimmed;
        }
        return trimmed.substring(0, DESCRIPTION_MAX) + "...";
    }

    private Table skillList;
    private Font listBoldFont;
    private Button openEditorButton;
    private Button refreshButton;
    private Button openFolderButton;

    private Label statusLabel;

    private final java.util.List<Skill> rows = new ArrayList<Skill>();
    private boolean connected;

    public SkillsPreferencePage() {
        setDescription("Manage the skills available to Codex. Use a skill's checkbox to enable or " + "disable it; double-click a skill to open its SKILL.md in the markdown editor.");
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

        createList(area);

        statusLabel = new Label(area, SWT.WRAP);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusLabel.setText("Connecting to codex app-server");

        updateButtons();
        connect();
        return area;
    }

    private void createList(final Composite parent) {
        final Composite left = new Composite(parent, SWT.NONE);
        final GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        left.setLayout(layout);
        left.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        final Label title = new Label(left, SWT.NONE);
        title.setText("Skills");
        title.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        openEditorButton = new Button(left, SWT.PUSH);
        openEditorButton.setText("Open in editor");
        openEditorButton.setToolTipText("Open the selected skill's SKILL.md in the markdown editor");
        openEditorButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        openEditorButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                openSelectedSkillInEditor();
            }
        });

        skillList = new Table(left, SWT.BORDER | SWT.SINGLE | SWT.CHECK | SWT.V_SCROLL | SWT.FULL_SELECTION);
        final GridData listData = new GridData(SWT.FILL, SWT.FILL, true, true);
        listData.horizontalSpan = 2;
        listData.heightHint = 320;
        listData.widthHint = 480;
        skillList.setLayoutData(listData);
        final TableColumn column = new TableColumn(skillList, SWT.LEFT);
        // Keep the single column as wide as the table so both text lines get the full width.
        skillList.addListener(SWT.Resize, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                column.setWidth(skillList.getClientArea().width);
            }
        });

        listBoldFont = boldFont(skillList);

        // Owner-draw: each row shows the skill name in bold on the first line and the truncated
        // description on the second line. Reserve enough height for both lines first
        skillList.addListener(SWT.MeasureItem, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                event.height = event.gc.getFontMetrics().getHeight() * 2 + 6;
            }
        });
        // then paint the two lines ourselves.
        skillList.addListener(SWT.PaintItem, new Listener() {
            @Override
            public void handleEvent(final Event event) {
                final TableItem item = (TableItem) event.item;
                final Object data = item.getData();
                if (!(data instanceof Skill)) {
                    return;
                }
                final Skill skill = (Skill) data;
                final GC gc = event.gc;
                final int x = event.x + 2;
                final int lineHeight = gc.getFontMetrics().getHeight();
                final int y = event.y + 2;

                final Font previous = gc.getFont();
                if (listBoldFont != null) {
                    gc.setFont(listBoldFont);
                }
                gc.drawString(label(skill), x, y, true);
                gc.setFont(previous);

                gc.drawString(descriptionLine(skill), x, y + lineHeight, true);
            }
        });

        // Single click updates the buttons; toggling the row check enables/disables the skill;
        // double-click (or Enter) opens the markdown editor.
        skillList.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                if (event.detail == SWT.CHECK && event.item instanceof TableItem) {
                    toggleSkillEnabled((TableItem) event.item);
                    return;
                }
                updateButtons();
            }

            @Override
            public void widgetDefaultSelected(final SelectionEvent event) {
                openSelectedSkillInEditor();
            }
        });

        // Bottom button bar, below the list.
        final Composite buttons = new Composite(left, SWT.NONE);
        final GridLayout buttonLayout = new GridLayout(2, false);
        buttonLayout.marginWidth = 0;
        buttonLayout.marginHeight = 0;
        buttonLayout.horizontalSpacing = 2;
        buttons.setLayout(buttonLayout);
        final GridData buttonData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        buttonData.horizontalSpan = 2;
        buttons.setLayoutData(buttonData);

        refreshButton = new Button(buttons, SWT.PUSH);
        refreshButton.setText("Refresh");
        refreshButton.setToolTipText("Re-scan the skills from disk");
        refreshButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        refreshButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                final Skill row = selectedRow();
                reload(true, row == null ? null : row.name());
            }
        });

        openFolderButton = new Button(buttons, SWT.PUSH);
        openFolderButton.setText("Open skills folder");
        openFolderButton.setToolTipText("Open the user skills directory in the file browser");
        openFolderButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        openFolderButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                openUserSkillsFolder();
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
            reload(false, null);
        });
    }

    /**
     * Re-lists the skills. {@code force} bypasses the server cache; {@code selectName} re-selects a
     * skill afterwards.
     */
    private void reload(final boolean force, final String selectName) {
        if (!connected) {
            connect();
            return;
        }
        setStatus("Loading skills");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final java.util.List<Skill> loaded = session.client().skills().list(new ArrayList<String>(), force);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            populate(loaded, selectName);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to read the skills list", ex);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("Unable to read skills: " + ex.getMessage());
                        }
                    });
                }
            }
        });
    }

    /** UI thread: rebuilds the list widget and restores a selection. */
    private void populate(final java.util.List<Skill> loaded, final String selectName) {
        if (skillList == null || skillList.isDisposed()) {
            return;
        }
        rows.clear();
        rows.addAll(loaded);
        skillList.removeAll();
        int count = 0;
        for (final Skill row : rows) {
            if (row.scope() != null && row.scope().contains("user")) {
                final TableItem item = new TableItem(skillList, SWT.NONE);
                item.setData(row);
                item.setChecked(row.enabled());
                count++;
            }
        }
        int select = -1;
        if (selectName != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (selectName.equals(rows.get(i).name())) {
                    select = i;
                    break;
                }
            }
        }
        if (select >= 0) {
            skillList.select(select);
        }
        updateButtons();
        setStatus(count + " skills");
    }

    // ------------------------------------------------------------------
    // Selection / editor
    // ------------------------------------------------------------------

    private Skill selectedRow() {
        final int index = skillList == null ? -1 : skillList.getSelectionIndex();
        return index < 0 || index >= rows.size() ? null : rows.get(index);
    }

    /**
     * Resolves the selected skill's {@code SKILL.md} on disk (off-thread), then opens it in
     * Eclipse's markdown editor on the UI thread.
     */
    private void openSelectedSkillInEditor() {
        final Skill row = selectedRow();
        if (row == null) {
            return;
        }
        if (!connected) {
            setStatus("Not connected to the codex app-server.");
            return;
        }
        setStatus("Opening " + row.name());
        final String path = row.path();
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final String file = session.client().skills().resolveSkillFile(path);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            openInMarkdownEditor(file);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to resolve the skill file", ex);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            setStatus("Unable to open skill file: " + ex.getMessage());
                        }
                    });
                }
            }
        });
    }

    /**
     * UI thread: opens {@code file} in the workbench editor registered for Markdown and closes this
     * (modal) Preferences dialog so the editor becomes visible.
     */
    private void openInMarkdownEditor(final String file) {
        try {
            final IFileStore store = EFS.getStore(new File(file).toURI());
            final org.eclipse.ui.IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            final IWorkbenchPage page = window == null ? null : window.getActivePage();
            if (page == null) {
                setStatus("No active workbench window to open the editor.");
                return;
            }
            IDE.openEditorOnFileStore(page, store);
            final Shell shell = getShell();
            if (shell != null && !shell.isDisposed()) {
                shell.close();
            }
        } catch (final Exception ex) {
            LOGGER.log(Level.WARNING, "Unable to open the skill in the markdown editor", ex);
            setStatus("Unable to open the editor: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Enable / disable
    // ------------------------------------------------------------------

    /**
     * Enables/disables the skill backing {@code item} through {@code skills/config/write}
     * (off-thread). The row check already shows the desired state; on success the model is updated
     * so the "(disabled)" marker matches, and on failure the check is reverted.
     */
    private void toggleSkillEnabled(final TableItem item) {
        final Object data = item.getData();
        if (!(data instanceof Skill)) {
            return;
        }
        final Skill skill = (Skill) data;
        final boolean desired = item.getChecked();
        if (!connected) {
            item.setChecked(!desired);
            setStatus("Not connected to the codex app-server.");
            return;
        }
        final String path = skill.path();
        final String name = skill.name();
        setStatus((desired ? "Enabling " : "Disabling ") + (name == null ? "skill" : name) + "…");
        final CodexUiSession session = CodexPlugin.getDefault().session();
        session.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (path != null && !path.isEmpty()) {
                        session.client().skills().configWrite(path, desired);
                    } else {
                        session.client().skills().configWriteByName(name, desired);
                    }
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            applyEnabled(item, skill, desired);
                        }
                    });
                } catch (final Exception ex) {
                    LOGGER.log(Level.WARNING, "Unable to change the skill enabled state", ex);
                    asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            if (!item.isDisposed()) {
                                item.setChecked(!desired);
                            }
                            setStatus("Unable to update skill: " + ex.getMessage());
                        }
                    });
                }
            }
        });
    }

    /**
     * UI thread: reflects a successful toggle in the model so the bold marker matches the check.
     */
    private void applyEnabled(final TableItem item, final Skill previous, final boolean enabled) {
        if (item.isDisposed()) {
            return;
        }
        final Skill updated = previous.withEnabled(enabled);
        item.setData(updated);
        item.setChecked(enabled);
        final int index = rows.indexOf(previous);
        if (index >= 0) {
            rows.set(index, updated);
        }
        if (skillList != null && !skillList.isDisposed()) {
            skillList.redraw();
        }
        final String name = updated.name() == null ? "Skill" : updated.name();
        setStatus(name + (enabled ? " enabled" : " disabled"));
    }

    // ------------------------------------------------------------------
    // Open folder
    // ------------------------------------------------------------------

    /**
     * Opens the user skills directory in the OS file browser, creating it first when it does not
     * exist yet so the launch always lands on a real folder.
     */
    private void openUserSkillsFolder() {
        final File root = new File(SkillApi.defaultUserSkillsRoot());
        if (!root.isDirectory() && !root.mkdirs()) {
            setStatus("Unable to create the skills folder: " + root.getPath());
            return;
        }
        if (!Program.launch(root.getPath())) {
            setStatus("Unable to open the skills folder: " + root.getPath());
            return;
        }
    }

    // ------------------------------------------------------------------
    // UI helpers
    // ------------------------------------------------------------------

    private void updateButtons() {
        if (refreshButton != null && !refreshButton.isDisposed()) {
            refreshButton.setEnabled(connected);
        }
        if (openEditorButton != null && !openEditorButton.isDisposed()) {
            openEditorButton.setEnabled(connected && selectedRow() != null);
        }
        // The skills folder is a local path, so it can be opened without a server connection.
        if (openFolderButton != null && !openFolderButton.isDisposed()) {
            openFolderButton.setEnabled(true);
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
