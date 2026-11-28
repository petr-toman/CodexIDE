package org.codexide;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.filesystem.URIUtil;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IURIEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.texteditor.ITextEditor;

/**
 * Snapshot of the IDE state serialized as a plain-text block appended to
 * Codex prompts: workspace path, active editor (file, project, cursor
 * position, selection) and the list of open editor tabs. All methods must be
 * called on the UI thread.
 */
public final class EclipseIDEContext {

    private EclipseIDEContext() {
    }

    /** OS path of the workspace root, or null when it has no local location. */
    public static String workspacePath() {
        final IPath location = ResourcesPlugin.getWorkspace().getRoot().getLocation();
        return location == null ? null : location.toOSString();
    }

    /** OS path of the active editor's project, or the workspace path when none is active. */
    public static String activeProjectOrWorkspacePath() {
        final IWorkbenchPage page = activePage();
        final IEditorPart editor = page == null ? null : page.getActiveEditor();
        final IFile file = editor == null ? null : fileOf(editor.getEditorInput());
        final IProject project = file == null ? null : file.getProject();
        if (project != null && project.getLocation() != null) {
            return project.getLocation().toOSString();
        }
        return workspacePath();
    }

    private static final Pattern LINE_SUFFIX = Pattern.compile(":(\\d+)$");

    /**
     * Attempts to open {@code target} in an Eclipse editor when it points at a
     * file belonging to the current workspace. Accepts absolute OS paths,
     * {@code file:} URIs and workspace-relative paths ({@code /Project/dir/file}).
     * A trailing {@code :line} suffix reveals that line in the editor. Must be
     * called on the UI thread.
     *
     * @return {@code true} when a matching workspace file was found and opened,
     *         {@code false} otherwise (caller should fall back to another handler).
     */
    public static boolean openWorkspaceFile(final String target) {
        if (target != null && target.regionMatches(true, 0, "adt:", 0, 4)) {
            final IWorkbenchPage page = activePage();
            if (page == null) { return false; }
            final String uri = adtObjectTarget(target);
            for (final IEditorReference reference : page.getEditorReferences()) {
                final IEditorPart editor = reference.getEditor(false);
                if (editor != null && uri != null && uri.equals(adtUri(editor.getEditorInput()))) {
                    page.activate(editor);
                    revealLine(editor, adtLineNumber(target));
                    return true;
                }
            }
            return false;
        }
        final IFile file = resolveWorkspaceFile(target);
        if (file == null || !file.exists()) {
            return false;
        }
        final IWorkbenchPage page = activePage();
        if (page == null) {
            return false;
        }
        try {
            final IEditorPart editor = IDE.openEditor(page, file, true);
            revealLine(editor, lineNumber(target));
            return true;
        } catch (final PartInitException ex) {
            return false;
        }
    }

    /**
     * Returns {@code target} without a trailing {@code :line} suffix, so an
     * external handler receives the bare file path. A Windows drive colon
     * ({@code C:\...}) is followed by a separator, never digits, and is preserved.
     */
    public static String stripLineNumber(final String target) {
        return target == null ? null : LINE_SUFFIX.matcher(target).replaceFirst("");
    }

    /** 1-based line number encoded as a trailing {@code :line} suffix, or -1. */
    private static int lineNumber(final String target) {
        if (target == null) {
            return -1;
        }
        final Matcher matcher = LINE_SUFFIX.matcher(target);
        if (!matcher.find()) { return -1; }
        try { return Integer.parseInt(matcher.group(1)); }
        catch (final NumberFormatException ex) { return -1; }
    }

    /** Selects and reveals {@code line} (1-based) in a text editor; no-op otherwise. */
    private static void revealLine(final IEditorPart editor, final int line) {
        if (line <= 0) { return; }
        final ITextEditor textEditor = editor.getAdapter(ITextEditor.class);
        if (textEditor == null || textEditor.getDocumentProvider() == null) {
            return;
        }
        final IDocument document =
                textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());
        if (document == null) {
            return;
        }
        try {
            textEditor.selectAndReveal(document.getLineOffset(line - 1), 0);
        } catch (final BadLocationException ex) {
            // Line out of range: leave the editor at its default position.
        }
    }

    /** Resolves {@code target} to a workspace {@link IFile}, or null when it is not one. */
    private static IFile resolveWorkspaceFile(final String target) {
        if (target == null || target.isEmpty()) {
            return null;
        }
        String raw = stripLineNumber(target.trim());
        if (raw.startsWith("file:")) {
            try {
                raw = new java.io.File(new java.net.URI(raw)).getAbsolutePath();
            } catch (final java.net.URISyntaxException | IllegalArgumentException ex) {
                return null;
            }
        }
        final IPath path = new Path(raw);
        // Absolute OS path: map it back to a workspace resource.
        if (path.isAbsolute() || raw.length() > 1 && raw.charAt(1) == ':') {
            final IFile[] found =
                    ResourcesPlugin.getWorkspace().getRoot().findFilesForLocationURI(URIUtil.toURI(path));
            for (final IFile candidate : found) {
                if (candidate.exists()) {
                    return candidate;
                }
            }
        }
        // Workspace-relative path (/Project/folder/file).
        if (raw.startsWith("/")) {
            final IFile file = ResourcesPlugin.getWorkspace().getRoot().getFile(path);
            if (file.exists()) {
                return file;
            }
        }
        return null;
    }

    /**
     * Textual "IDE context" block describing the workspace, the active editor
     * and the open tabs. Never null; degrades gracefully when no editor is
     * open or the workbench is unavailable.
     */
    public static String describe() {
        return describe(false);
    }

    static String describe(final boolean includeSource) {
        final StringBuilder out = new StringBuilder();
        out.append("IDE context (Eclipse):\n");
        final String workspace = workspacePath();
        if (workspace != null) {
            out.append("- Workspace: ").append(workspace).append('\n');
        }
        final IWorkbenchPage page = activePage();
        final IEditorPart activeEditor = page == null ? null : page.getActiveEditor();
        appendActiveEditor(out, activeEditor);
        appendOpenEditors(out, page, activeEditor);
        if (includeSource && activeEditor != null) { appendEditorSource(out, activeEditor); }
        return out.toString();
    }

    private static IWorkbenchPage activePage() {
        if (!PlatformUI.isWorkbenchRunning()) {
            return null;
        }
        final IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        return window == null ? null : window.getActivePage();
    }

    // ------------------------------------------------------------------
    // Active editor: file, project, cursor, selection
    // ------------------------------------------------------------------

    private static void appendActiveEditor(final StringBuilder out, final IEditorPart activeEditor) {
        if (activeEditor == null) {
            out.append("- Active editor: none\n");
            return;
        }
        final IFile file = fileOf(activeEditor.getEditorInput());
        if (file != null) {
            out.append("- Active file: ").append(file.getFullPath().toString());
            if (file.getLocation() != null) {
                out.append(" (path: ").append(file.getLocation().toOSString()).append(')');
            }
            out.append('\n');
            final IProject project = file.getProject();
            if (project != null) {
                out.append("- Project: ").append(project.getName());
                if (project.getLocation() != null) {
                    out.append(" (path: ").append(project.getLocation().toOSString()).append(')');
                }
                out.append('\n');
            }
        } else {
            out.append("- Active editor: ").append(activeEditor.getTitle()).append('\n');
            final IEditorInput editorInput = activeEditor.getEditorInput();
            final IProject project = editorInput.getAdapter(IProject.class);
            if (project != null) { out.append("- Project: ").append(project.getName()).append('\n'); }
            final String object = adtUri(editorInput);
            if (object != null) {
                final URI uri = URI.create(object);
                if (uri.getAuthority() != null) { out.append("- SAP destination: ").append(uri.getAuthority()).append('\n'); }
                out.append("- ADT object URI: ").append(object).append('\n');
            }
        }
        appendCursor(out, activeEditor);
    }

    static boolean isAdtEditor(final IEditorPart editor) {
        return editor.getSite().getId().startsWith("com.sap.adt.")
                || adtUri(editor.getEditorInput()) != null;
    }

    private static String adtUri(final IEditorInput input) {
        final URI uri = input instanceof IURIEditorInput uriInput ? uriInput.getURI() : input.getAdapter(URI.class);
        return uri == null ? null : adtObjectTarget(uri.toASCIIString());
    }

    private static String adtObjectTarget(final String value) {
        try {
            final URI uri = URI.create(stripLineNumber(value));
            if (!"adt".equalsIgnoreCase(uri.getScheme()) || uri.getAuthority() == null
                    || uri.getAuthority().contains("@") || uri.getRawQuery() != null) { return null; }
            final String target = uri.toASCIIString();
            return uri.getRawFragment() == null ? target : target.substring(0, target.indexOf('#'));
        } catch (final IllegalArgumentException ex) {
            return null;
        }
    }

    private static int adtLineNumber(final String target) {
        final int start = target.indexOf("#start=");
        if (start < 0) { return lineNumber(target); }
        final int end = target.indexOf(',', start);
        if (end < 0) { return -1; }
        try { return Integer.parseInt(target.substring(start + "#start=".length(), end)); }
        catch (final NumberFormatException ex) { return -1; }
    }

    static String adtNavigationTarget(final String value) {
        final String object = adtObjectTarget(value);
        if (object == null) { return null; }
        if (value.indexOf('#') > 0) { return value; }
        final int line = adtLineNumber(value);
        return line > 0 ? object + "#start=" + line + ",0" : object;
    }

    private static void appendEditorSource(final StringBuilder out, final IEditorPart activeEditor) {
        final ITextEditor editor = activeEditor.getAdapter(ITextEditor.class);
        if (editor == null || editor.getSelectionProvider() == null) { return; }
        final ISelection selection = editor.getSelectionProvider().getSelection();
        if (selection instanceof ITextSelection selected && selected.getLength() > 0) {
            appendExcerpt(out, "Current editor selection", selected.getText());
        } else if (editor.isDirty() && editor.getDocumentProvider() != null) {
            final IDocument document = editor.getDocumentProvider().getDocument(editor.getEditorInput());
            if (document != null) { appendExcerpt(out, "Unsaved editor buffer", document.get()); }
        }
    }

    private static void appendExcerpt(final StringBuilder out, final String label, final String source) {
        if (source == null) { return; }
        final int limit = 16 * 1024;
        out.append("\n").append(label).append(":\n").append(source, 0, Math.min(source.length(), limit));
        if (source.length() > limit) { out.append("\n[Editor excerpt truncated at 16,384 characters]"); }
        out.append('\n');
    }

    private static void appendCursor(final StringBuilder out, final IEditorPart activeEditor) {
        final ITextEditor textEditor = activeEditor.getAdapter(ITextEditor.class);
        if (textEditor == null || textEditor.getSelectionProvider() == null) {
            return;
        }
        final ISelection selection = textEditor.getSelectionProvider().getSelection();
        if (!(selection instanceof ITextSelection)) {
            return;
        }
        final ITextSelection textSelection = (ITextSelection) selection;
        final int line = textSelection.getStartLine() + 1;
        if (line <= 0) {
            return;
        }
        out.append("- Cursor: line ").append(line);
        final int column = columnOf(textEditor, textSelection);
        if (column > 0) {
            out.append(", column ").append(column);
        }
        out.append('\n');
        if (textSelection.getLength() > 0) {
            out.append("- Selection: lines ").append(line)
                    .append(" to ").append(textSelection.getEndLine() + 1).append('\n');
        }
    }

    /** 1-based column of the selection start, or -1 when unavailable. */
    private static int columnOf(final ITextEditor textEditor, final ITextSelection textSelection) {
        if (textEditor.getDocumentProvider() == null) {
            return -1;
        }
        final IDocument document =
                textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());
        if (document == null) {
            return -1;
        }
        try {
            return textSelection.getOffset() - document.getLineOffset(textSelection.getStartLine()) + 1;
        } catch (final BadLocationException ex) {
            return -1;
        }
    }

    // ------------------------------------------------------------------
    // Open editor tabs
    // ------------------------------------------------------------------

    private static void appendOpenEditors(final StringBuilder out, final IWorkbenchPage page,
            final IEditorPart activeEditor) {
        if (page == null) {
            return;
        }
        final IEditorReference[] references = page.getEditorReferences();
        if (references.length == 0) {
            return;
        }
        out.append("- Open editors:\n");
        final int count = references.length;
        for (int i = 0; i < count; i++) {
            final IEditorReference reference = references[i];
            out.append("    ").append(editorLabel(reference));
            if (activeEditor != null && reference.getEditor(false) == activeEditor) {
                out.append(" (active)");
            }
            out.append('\n');
        }
    }

    /** OS path of the editor's file when it belongs to the workspace, else its tab name. */
    private static String editorLabel(final IEditorReference reference) {
        try {
            final IFile file = fileOf(reference.getEditorInput());
            if (file != null && file.getLocation() != null) {
                return file.getLocation().toOSString();
            }
        } catch (final PartInitException ex) {
            // Fall back to the tab name below.
        }
        return reference.getName();
    }

    private static IFile fileOf(final IEditorInput input) {
        return input == null ? null : input.getAdapter(IFile.class);
    }
}
