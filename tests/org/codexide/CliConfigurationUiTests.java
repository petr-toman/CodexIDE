package org.codexide;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/** Open and operate the actual preferences page without any plugin/session/account singleton. */
public final class CliConfigurationUiTests {
    private static Object field(final Object target, final String name) throws Exception {
        final Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(target);
    }
    private static void setField(final Object target, final String name, final Object value) throws Exception {
        final Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); f.set(target, value);
    }
    private static void pump(final Display display, final BooleanSupplier done) throws Exception {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!done.getAsBoolean() && System.nanoTime() < deadline) { if (!display.readAndDispatch()) { Thread.sleep(5); } }
        RegressionTests.require(done.getAsBoolean(), "preference operation completes");
    }
    private static Link findLink(final Composite parent) {
        for (final Control child : parent.getChildren()) {
            if (child instanceof Link link) { return link; }
            if (child instanceof Composite nested) { final Link link = findLink(nested); if (link != null) { return link; } }
        }
        return null;
    }
    public static void main(final String[] args) throws Exception {
        final Path dir = Files.createTempDirectory("codexide config UI ");
        final Path path = dir.resolve("config.toml");
        final String original = "# Local test only\nmodel = \"test-model\"\nunknown_future_key = true\n";
        Files.writeString(path, original);
        final Display display = new Display(); final Shell shell = new Shell(display);
        shell.setSize(900, 750); shell.setLayout(new FillLayout());
        final CliConfigurationPreferencePage page = new CliConfigurationPreferencePage(path);
        try {
            page.init(null); page.createControl(shell); shell.open();
            final StyledText editor = (StyledText) field(page, "editor");
            final Button check = (Button) field(page, "check"), reload = (Button) field(page, "reload");
            pump(display, () -> editor.getEnabled() && editor.getText().equals(original));
            RegressionTests.require(CodexPlugin.getDefault() == null, "raw config page works without starting or connecting Codex");
            RegressionTests.require(findLink((Composite) page.getControl()).getToolTipText().equals(CliConfigurationPreferencePage.REFERENCE_URL), "official parameter reference is directly linked");
            unchangedFormDoesNotWrite(shell);
            preview(display, shell);
            editor.setText("model = \"unclosed");
            check.notifyListeners(SWT.Selection, new Event());
            pump(display, () -> check.getEnabled() && page.getErrorMessage() != null);
            RegressionTests.require(page.getErrorMessage().contains("line 1"), "syntax check reports location");
            RegressionTests.require(!page.performOk() && Files.readString(path).equals(original), "Apply and Close refuses invalid text without writing it");
            final String changed = original.replace("test-model", "changed-model");
            editor.setText(changed);
            check.notifyListeners(SWT.Selection, new Event());
            pump(display, () -> check.getEnabled() && page.getErrorMessage() == null);
            RegressionTests.require(page.performOk() && Files.readString(path).equals(changed), "Apply and Close saves the raw text");
            RegressionTests.require(Files.readString(path.resolveSibling("config.toml.codexide.bak")).equals(original), "UI save keeps the original backup");
            Files.writeString(path, "other_client = true\n");
            // Reload an unchanged buffer: no discard confirmation is needed.
            reload.notifyListeners(SWT.Selection, new Event());
            pump(display, () -> editor.getText().equals("other_client = true\n"));
            editor.setText("ours = true\n"); Files.writeString(path, "newer_external = true\n");
            RegressionTests.require(!page.performOk() && Files.readString(path).equals("newer_external = true\n"), "external config changes are never silently overwritten");
            RegressionTests.require(editor.getText().equals("ours = true\n"), "failed save keeps the editable draft");
            page.dispose(); shell.dispose();

            final Shell absentShell = new Shell(display); absentShell.setLayout(new FillLayout());
            final CliConfigurationPreferencePage absent = new CliConfigurationPreferencePage(dir.resolve("missing/config.toml"));
            try {
                absent.createControl(absentShell);
                final StyledText blank = (StyledText) field(absent, "editor");
                pump(display, blank::getEnabled);
                RegressionTests.require(blank.getText().isEmpty(), "missing config opens an empty editor");
                blank.setText("[mcp_servers.php]\ncommand = 'docker'\nargs = ['run', '--rm', '-i', 'example']\n");
                RegressionTests.require(absent.performOk(), "generic Docker MCP configuration saves without a SAP dependency");
            } finally { absent.dispose(); absentShell.dispose(); }
            System.out.println("PASS: offline preferences, reference link, syntax errors, Apply/save, reload, conflict recovery and generic Docker config");
        } finally {
            page.dispose(); if (!shell.isDisposed()) { shell.dispose(); } display.dispose();
            try (var files = Files.walk(dir)) { for (final Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) { Files.delete(file); } }
        }
    }

    private static void unchangedFormDoesNotWrite(final Shell shell) throws Exception {
        final Composite controls = new Composite(shell, SWT.NONE);
        final CodexConfigPreferencePage oldForm = new CodexConfigPreferencePage();
        try {
            for (final String name : new String[] { "modelCombo", "sandboxCombo", "approvalCombo", "effortCombo" }) {
                final Combo combo = new Combo(controls, SWT.NONE); combo.setItems("test"); combo.select(0);
                setField(oldForm, name, combo);
            }
            setField(oldForm, "instructionsText", new Text(controls, SWT.NONE));
            setField(oldForm, "effortValues", new String[] { "medium" });
            setField(oldForm, "connected", true);
            final var snapshot = CodexConfigPreferencePage.class.getDeclaredMethod("formValues"); snapshot.setAccessible(true);
            setField(oldForm, "loadedValues", snapshot.invoke(oldForm));
            RegressionTests.require(oldForm.performOk(), "an unchanged form must not write stale values over the raw editor (no CLI/plugin is running)");
        } finally { oldForm.dispose(); controls.dispose(); }
    }

    private static void preview(final Display display, final Shell shell) {
        final String path = System.getenv("CODEXIDE_CONFIG_PREVIEW");
        if (path == null || path.isBlank()) { return; }
        shell.layout(true, true); while (display.readAndDispatch()) { }
        final var image = new org.eclipse.swt.graphics.Image(display, shell.getClientArea().width, shell.getClientArea().height);
        final var gc = new org.eclipse.swt.graphics.GC(shell);
        try {
            gc.copyArea(image, 0, 0);
            final var loader = new org.eclipse.swt.graphics.ImageLoader();
            loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData() }; loader.save(path, SWT.IMAGE_PNG);
        } finally { gc.dispose(); image.dispose(); }
    }
}
