package org.codexide;

import org.codexide.codex.model.ThreadStartParams;
import org.codexide.json.JSONObject;
import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

/**
 * All Codex actions of the resource context menu ("Codex" submenu in the Package/Project Explorer).
 * One parameterized command dispatches on the {@code action} parameter:
 *
 * <ul>
 * <li>{@code explainResource} : explain a class / summarize a package / describe a project,
 * depending on what is selected;</li>
 * <li>{@code architecture} : describe the architecture of the selected element's project;</li>
 * <li>{@code ask} : free question about the project (where is a feature implemented, where is a
 * method used, dependencies between classes);</li>
 * <li>{@code generate} : free generation request (classes, interfaces, tests, JavaDoc, README
 * sections, SQL, regex), allowed to create files;</li>
 * <li>{@code analyzeLog} : analyze the selected file as a log / stack trace / thread dump / heap
 * dump;</li>
 * <li>{@code gitCommitMessage}, {@code gitExplainDiff}, {@code gitReviewChanges},
 * {@code gitSummarizePr} : Git assistance (Codex runs {@code git} itself in the project).</li>
 * </ul>
 */
public final class ResourceCodexHandler extends AbstractHandler {

    @Override
    public Object execute(final ExecutionEvent event) throws ExecutionException {
        final String action = event.getParameter(EditorCodexHandler.ACTION_PARAM);
        final Shell shell = HandlerUtil.getActiveShell(event);
        final IResource resource = selectedResource(event);
        if (resource == null || action == null) {
            MessageDialog.openInformation(shell, "Codex", "Select a file, folder or project from the workspace.");
            return null;
        }
        final IProject project = resource.getProject();
        if (project == null || project.getLocation() == null) {
            MessageDialog.openInformation(shell, "Codex", "The selected element must belong to an open project.");
            return null;
        }

        String title;
        String prompt;
        boolean writes = false;

        switch (action) {
        case "explainResource":
            title = "Explanation : " + resource.getName();
            prompt = explainPrompt(resource);
            break;
        case "architecture":
            title = "Architecture : " + project.getName();
            prompt = "Describe the architecture of the \"" + project.getName() + "\" project: " + "main packages and modules and their responsibilities, dependencies between layers, "
                    + "entry points, technologies and frameworks used, main data flows. " + "End with a textual diagram of the architecture. Respond in English.";
            break;
        case "ask": {
            final String question = prompt(shell, "Ask a question about the project",
                    "Your question (e.g.: where is feature X implemented? " + "where is method Y used? " + "what are the dependencies between classes A and B?)");
            if (question == null) {
                return null;
            }
            title = "Question : " + project.getName();
            prompt = "Answer the following question in English by exploring the project. " + "Cite the relevant files and lines.\n\n" + "Question: " + question + "\n\n"
                    + "Element selected at the time of the question: " + resource.getFullPath();
            break;
        }
        case "generate": {
            final String request = prompt(shell, "Generate code with Codex",
                    "Describe what needs to be generated (Java class, interface, unit tests, JavaDoc, " + "README section, SQL query, regular expression)");
            if (request == null) {
                return null;
            }
            title = "Generation : " + project.getName();
            writes = true;
            prompt = "Generate the following for the \"" + project.getName() + "\" project:\n\n" + request + "\n\nIf the result is Java code (class, interface, tests, JavaDoc), create or "
                    + "modify the files directly in the right place (right package, test source folder " + "for tests) following the project's conventions. For a README section, "
                    + "modify the project's README. For a SQL query or a regular expression, " + "simply respond in the conversation with explanations. " + "Element selected: "
                    + resource.getFullPath();
            break;
        }
        case "analyzeLog":
            if (!(resource instanceof IFile)) {
                MessageDialog.openInformation(shell, "Codex", "Select a file to analyze.");
                return null;
            }
            title = "Log analysis : " + resource.getName();
            writes = true;
            prompt = "Analyze the file \"" + resource.getLocation().toOSString() + "\" " + "(execution log, exception trace, thread dump or heap dump). "
                    + "Identify errors, exceptions, deadlocks, memory leaks or " + "abnormal behavior, explain the root cause, and if the responsible source code "
                    + "is found in this project, propose or apply a fix. Respond in English.";
            break;
        case "gitCommitMessage":
            title = "Commit message : " + project.getName();
            prompt = "Examine this project's Git changes (`git status`, `git diff` and " + "`git diff --staged`) then propose a commit message: a summary of 72 characters "
                    + "maximum, an empty line, then a body explaining the why. Respond with the proposed " + "commit message in a code block, followed by a short justification in English.";
            break;
        case "gitExplainDiff":
            title = "Diff : " + project.getName();
            prompt = "Examine this project's `git diff` and `git diff --staged` and explain the changes " + "in English: apparent goal, changes per file, potential impacts and risks.";
            break;
        case "gitReviewChanges": {
            // Native Codex reviewer on the project's uncommitted changes.
            final ThreadStartParams reviewParams = new ThreadStartParams().sandbox(ThreadStartParams.SANDBOX_READ_ONLY);
            final String reviewWorkspace = EclipseIDEContext.workspacePath();
            reviewParams.cwd(reviewWorkspace != null ? reviewWorkspace : project.getLocation().toOSString());
            final JSONObject target = new JSONObject();
            target.put("type", "uncommittedChanges");
            ConversationViews.openNewWithReview("Review : " + project.getName(), reviewParams, target);
            return null;
        }
        case "gitSummarizePr": {
            final String reference = prompt(shell, "Summarize a pull request", "Number, URL or branch of the pull request:");
            if (reference == null) {
                return null;
            }
            title = "PR : " + reference;
            prompt = "Summarize the following pull request from this project's repository: " + reference + ".\n" + "Use `git` (e.g. `git log`, `git diff` between branches) and `gh` if available. "
                    + "Give in English: the goal, the main changes per file, the risks and " + "the points to check in review.";
            break;
        }
        default:
            MessageDialog.openInformation(shell, "Codex", "Unknown action: " + action);
            return null;
        }

        final ThreadStartParams params = new ThreadStartParams().sandbox(writes ? ThreadStartParams.SANDBOX_DANGER_FULL_ACCESS : ThreadStartParams.SANDBOX_READ_ONLY);
        final String workspace = EclipseIDEContext.workspacePath();
        params.cwd(workspace != null ? workspace : project.getLocation().toOSString());
        prompt = prompt + "\n\nSelected project: " + project.getName() + " (path: " + project.getLocation().toOSString() + ")\n\n" + EclipseIDEContext.describe();
        ConversationViews.openNewWithPrompt(title, params, prompt, null);
        return null;
    }

    private static String explainPrompt(final IResource resource) {
        if (resource instanceof IFile) {
            return "Explain the file \"" + resource.getLocation().toOSString() + "\": " + "its role in the project, its public API, its internal workings and its relations "
                    + "with other classes (incoming and outgoing dependencies). Respond in English.";
        }
        if (resource instanceof IFolder) {
            return "Summarize the package/folder \"" + resource.getLocation().toOSString() + "\": " + "the role of each class, the relations between them, and this package's place in "
                    + "the project's architecture. Respond in English.";
        }
        return "Introduce the project \"" + resource.getName() + "\": purpose, structure, " + "main components and technologies. Respond in English.";
    }

    /** Modal input dialog; null when cancelled or empty. */
    private static String prompt(final Shell shell, final String title, final String label) {
        final InputDialog dialog = new InputDialog(shell, title, label, "", null);
        if (dialog.open() != Window.OK) {
            return null;
        }
        final String value = dialog.getValue() == null ? "" : dialog.getValue().trim();
        return value.isEmpty() ? null : value;
    }

    private static IResource selectedResource(final ExecutionEvent event) {
        final ISelection selection = HandlerUtil.getCurrentSelection(event);
        if (!(selection instanceof IStructuredSelection)) {
            return null;
        }
        final Object element = ((IStructuredSelection) selection).getFirstElement();
        return element == null ? null : Adapters.adapt(element, IResource.class);
    }
}
