package org.codexide;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.console.IConsole;
import org.eclipse.ui.console.IConsoleView;
import org.eclipse.ui.console.TextConsole;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

/**
 * The console "Send Exception to Codex" context entry ({@code <dynamic>} element
 * in plugin.xml), built in code so it can carry the chat-bubble icon
 * ({@link ConversationTabIcons#bubbleDescriptor()}) and, above all, so it only
 * shows up when the console actually contains a Java exception trace: the item
 * is contributed only when {@link StackTraceExtractor} finds a stack trace in
 * the current selection or, failing that, in the whole console document. The
 * push item invokes {@link AnalyzeExceptionHandler}.
 */
public final class ConsoleCodexMenu extends CompoundContributionItem implements IWorkbenchContribution {

    /** Command id of the "Send Exception to Codex" action (see plugin.xml). */
    private static final String COMMAND_ID = "org.codexide.analyzeException";

    private IServiceLocator serviceLocator;

    public ConsoleCodexMenu() {
        super();
    }

    public ConsoleCodexMenu(final String id) {
        super(id);
    }

    @Override
    public void initialize(final IServiceLocator locator) {
        serviceLocator = locator;
    }

    @Override
    protected IContributionItem[] getContributionItems() {
        if (!consoleHasException()) {
            return new IContributionItem[0];
        }
        final IServiceLocator locator = serviceLocator != null ? serviceLocator : PlatformUI.getWorkbench();
        final CommandContributionItemParameter parameter = new CommandContributionItemParameter(
                locator, null, COMMAND_ID, CommandContributionItem.STYLE_PUSH);
        parameter.label = "Send Exception to Codex";
        parameter.icon = ConversationTabIcons.bubbleDescriptor();
        return new IContributionItem[] { new CommandContributionItem(parameter) };
    }

    /**
     * True when the active console holds an exception trace: the selected text
     * first (so a hand-picked trace counts), then the full console document.
     */
    private static boolean consoleHasException() {
        final IWorkbenchPart part = activeConsolePart();
        if (part == null) {
            return false;
        }
        final ISelection selection = selectionOf(part);
        if (selection instanceof ITextSelection) {
            final String selected = ((ITextSelection) selection).getText();
            if (selected != null && !selected.trim().isEmpty()
                    && StackTraceExtractor.lastStackTrace(selected) != null) {
                return true;
            }
        }
        return StackTraceExtractor.lastStackTrace(consoleText(part)) != null;
    }

    /** Active workbench part, when it is a console view; null otherwise. */
    private static IWorkbenchPart activeConsolePart() {
        if (!PlatformUI.isWorkbenchRunning()) {
            return null;
        }
        final IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        final IWorkbenchPage page = window == null ? null : window.getActivePage();
        final IWorkbenchPart part = page == null ? null : page.getActivePart();
        return part instanceof IConsoleView ? part : null;
    }

    private static ISelection selectionOf(final IWorkbenchPart part) {
        final ISelectionProvider provider = part.getSite() == null
                ? null : part.getSite().getSelectionProvider();
        return provider == null ? null : provider.getSelection();
    }

    /** Full text of the console shown by {@code part}, or null. */
    private static String consoleText(final IWorkbenchPart part) {
        if (part instanceof IConsoleView) {
            final IConsole console = ((IConsoleView) part).getConsole();
            if (console instanceof TextConsole) {
                return ((TextConsole) console).getDocument().get();
            }
        }
        return null;
    }
}
