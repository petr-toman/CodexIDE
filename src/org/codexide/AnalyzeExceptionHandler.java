package org.codexide;

import java.util.List;

import org.codexide.codex.model.ThreadStartParams;
import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleView;
import org.eclipse.ui.console.TextConsole;
import org.eclipse.ui.handlers.HandlerUtil;

/**
 * "Analyze the exception with Codex" (console context menu). Takes the selected
 * console text : or, without a selection, the last stack trace printed on the
 * console : and opens a new conversation asking Codex to find the root cause
 * and fix the source of the exception. When a source file mentioned by the
 * trace is found in the workspace, its project becomes the working directory
 * of the conversation.
 */
public final class AnalyzeExceptionHandler extends AbstractHandler {

    @Override
    public Object execute(final ExecutionEvent event) throws ExecutionException {
        final Shell shell = HandlerUtil.getActiveShell(event);

        String trace = null;
        final ISelection selection = HandlerUtil.getCurrentSelection(event);
        if (selection instanceof ITextSelection) {
            final String selected = ((ITextSelection) selection).getText();
            if (selected != null && !selected.trim().isEmpty()) {
                trace = selected.trim();
            }
        }
        if (trace == null) {
            trace = StackTraceExtractor.lastStackTrace(consoleText(HandlerUtil.getActivePart(event)));
        }
        if (trace == null || trace.isEmpty()) {
            MessageDialog.openInformation(shell, "Codex",
                    "No exception trace found in the console.\n"
                            + "Select the trace (\"Exception\" and the \"at \" lines) then try again.");
            return null;
        }

        final IFile source = findSourceFile(trace);
        final ThreadStartParams params =
                new ThreadStartParams().sandbox(ThreadStartParams.SANDBOX_WORKSPACE_WRITE);
        final IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        if (root.getLocation() != null) {
            params.cwd(root.getLocation().toOSString());
        } else if (source != null && source.getProject().getLocation() != null) {
            params.cwd(source.getProject().getLocation().toOSString());
        }

        final StringBuilder prompt = new StringBuilder();
        prompt.append("An exception occurred while running the program. ")
                .append("Analyze the trace below, identify the root cause, ")
                .append("explain it briefly, then fix the source code causing the problem.\n");
        if (source != null && source.getLocation() != null) {
            prompt.append("\nLikely source file involved: ")
                    .append(source.getLocation().toOSString()).append('\n');
        }
        prompt.append("\nException trace:\n```\n").append(trace).append("\n```");
        prompt.append("\n\n").append(EclipseIDEContext.describe());

        ConversationViews.openNewWithPrompt("Exception analysis", params, prompt.toString(), null);
        return null;
    }

    /** Full text of the console under the cursor, or null. */
    private static String consoleText(final IWorkbenchPart part) {
        if (part instanceof IConsoleView) {
            final IConsole console = ((IConsoleView) part).getConsole();
            if (console instanceof TextConsole) {
                return ((TextConsole) console).getDocument().get();
            }
        }
        return null;
    }

    /**
     * First workspace source file matching a frame of the trace (deepest frame
     * first): looks for {@code <package path>/<File>.java} anywhere in the open
     * projects.
     */
    private static IFile findSourceFile(final String trace) {
        final List<String> candidates = StackTraceExtractor.sourceCandidates(trace);
        if (candidates.isEmpty()) {
            return null;
        }
        final IFile[] found = new IFile[1];
        try {
            for (final String candidate : candidates) {
                final String suffix = "/" + candidate;
                for (final IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
                    if (!project.isOpen() || found[0] != null) {
                        continue;
                    }
                    project.accept(proxy -> {
                        if (found[0] != null) {
                            return false;
                        }
                        if (proxy.getType() == IResource.FILE
                                && proxy.getName().equals(candidate.substring(candidate.lastIndexOf('/') + 1))) {
                            final IResource resource = proxy.requestResource();
                            if (resource instanceof IFile
                                    && resource.getFullPath().toString().endsWith(suffix)) {
                                found[0] = (IFile) resource;
                                return false;
                            }
                        }
                        return true;
                    }, IResource.NONE);
                }
                if (found[0] != null) {
                    return found[0];
                }
            }
        } catch (final CoreException ex) {
            CodexPlugin.log(IStatus.WARNING, "Unable to search for the source file", ex);
        }
        return found[0];
    }
}
