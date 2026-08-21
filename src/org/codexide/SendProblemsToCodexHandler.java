package org.codexide;

import java.util.ArrayList;
import java.util.List;

import org.codexide.codex.model.ThreadStartParams;
import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

/**
 * "Send to Codex" on the Problems view context menu. Takes the marker(s)
 * selected in the Problems view (errors, warnings or any other problem line),
 * gathers their severity, location and message, and opens a new conversation in
 * "Chat" mode (read-only sandbox) whose first user message asks Codex to
 * analyze those problems and propose a fix. The
 * project of the first located marker seeds the conversation working directory
 * when the whole workspace has no local location.
 */
public final class SendProblemsToCodexHandler extends AbstractHandler {

    @Override
    public Object execute(final ExecutionEvent event) throws ExecutionException {
        final Shell shell = HandlerUtil.getActiveShell(event);
        final List<IMarker> markers = selectedMarkers(event);
        if (markers.isEmpty()) {
            MessageDialog.openInformation(shell, "Codex",
                    "Select one or more problems in the Problems view.");
            return null;
        }

        final IProject project = firstProject(markers);
        // Read-only sandbox so the new conversation opens in "Chat" mode: the first
        // turn analyzes the problems without touching the workspace; the user can
        // switch to "Code" from the selector to let Codex apply the fix.
        final ThreadStartParams params = new ThreadStartParams()
                .sandbox(ThreadStartParams.SANDBOX_READ_ONLY);
        final String workspace = EclipseIDEContext.workspacePath();
        if (workspace != null) {
            params.cwd(workspace);
        } else if (project != null && project.getLocation() != null) {
            params.cwd(project.getLocation().toOSString());
        }

        final String prompt = buildPrompt(markers);
        final String title = markers.size() == 1
                ? "Problem : " + shortLocation(markers.get(0))
                : markers.size() + " problems : Codex";
        ConversationViews.openNewWithPrompt(title, params, prompt, null);
        return null;
    }

    /** Markers backing the current structured selection (Problems view rows). */
    private static List<IMarker> selectedMarkers(final ExecutionEvent event) {
        final List<IMarker> markers = new ArrayList<IMarker>();
        final ISelection selection = HandlerUtil.getCurrentSelection(event);
        if (!(selection instanceof IStructuredSelection)) {
            return markers;
        }
        for (final Object element : ((IStructuredSelection) selection).toList()) {
            final IMarker marker = Adapters.adapt(element, IMarker.class);
            if (marker != null && marker.exists() && !markers.contains(marker)) {
                markers.add(marker);
            }
        }
        return markers;
    }

    /** Project of the first marker attached to a resource, or null. */
    private static IProject firstProject(final List<IMarker> markers) {
        for (final IMarker marker : markers) {
            final IResource resource = marker.getResource();
            if (resource != null && resource.getProject() != null) {
                return resource.getProject();
            }
        }
        return null;
    }

    private static String buildPrompt(final List<IMarker> markers) {
        final StringBuilder prompt = new StringBuilder();
        if (markers.size() == 1) {
            prompt.append("The following problem is reported in the Eclipse Problems view. ")
                    .append("Analyze it, explain the root cause briefly, then propose the fix ")
                    .append("for the source code causing it.\n\n");
        } else {
            prompt.append("The following ").append(markers.size())
                    .append(" problems are reported in the Eclipse Problems view. ")
                    .append("Analyze each one, explain the root cause briefly, then propose the ")
                    .append("fix for the source code causing them.\n\n");
        }
        prompt.append("Problems:\n");
        for (final IMarker marker : markers) {
            appendMarker(prompt, marker);
        }
        prompt.append('\n').append(EclipseIDEContext.describe());
        return prompt.toString();
    }

    /** One bullet describing a marker: severity, file, line and message. */
    private static void appendMarker(final StringBuilder prompt, final IMarker marker) {
        prompt.append("- [").append(severityLabel(marker)).append("] ");
        final IResource resource = marker.getResource();
        if (resource != null && resource.getType() != IResource.ROOT) {
            prompt.append(resource.getFullPath().toString());
            final int line = marker.getAttribute(IMarker.LINE_NUMBER, -1);
            if (line > 0) {
                prompt.append(':').append(line);
            }
            if (resource.getLocation() != null) {
                prompt.append(" (path: ").append(resource.getLocation().toOSString()).append(')');
            }
            prompt.append(" : ");
        }
        prompt.append(message(marker));
        final String type = markerTypeLabel(marker);
        if (type != null) {
            prompt.append(" [").append(type).append(']');
        }
        prompt.append('\n');
    }

    private static String message(final IMarker marker) {
        final String message = marker.getAttribute(IMarker.MESSAGE, "");
        return message.isEmpty() ? "(no description)" : message;
    }

    private static String severityLabel(final IMarker marker) {
        switch (marker.getAttribute(IMarker.SEVERITY, IMarker.SEVERITY_WARNING)) {
        case IMarker.SEVERITY_ERROR:
            return "Error";
        case IMarker.SEVERITY_INFO:
            return "Info";
        default:
            return "Warning";
        }
    }

    /** Human-oriented origin of the marker (Java, Codex), or null when unknown. */
    private static String markerTypeLabel(final IMarker marker) {
        try {
            final String type = marker.getType();
            if (type == null) {
                return null;
            }
            if (type.equals(CodexPlugin.MARKER_TYPE)) {
                return "Codex";
            }
            if (type.startsWith("org.eclipse.jdt")) {
                return "Java";
            }
            return type;
        } catch (final org.eclipse.core.runtime.CoreException ex) {
            return null;
        }
    }

    /** "File.java:12" for a titled tab, falling back to the message. */
    private static String shortLocation(final IMarker marker) {
        final IResource resource = marker.getResource();
        if (resource != null && resource.getType() != IResource.ROOT) {
            final int line = marker.getAttribute(IMarker.LINE_NUMBER, -1);
            return line > 0 ? resource.getName() + ":" + line : resource.getName();
        }
        return "Codex";
    }
}
