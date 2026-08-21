package org.codexide;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

/**
 * The Problems view "Send to Codex" context entry ({@code <dynamic>} element in
 * plugin.xml), built in code so it can carry the chat-bubble icon
 * ({@link ConversationTabIcons#bubbleDescriptor()}), which is rendered on the
 * fly rather than loaded from a bundled image file. Its visibility (only when
 * markers are selected) is driven by the {@code <visibleWhen>} in plugin.xml;
 * the push item invokes {@link SendProblemsToCodexHandler}.
 */
public final class ProblemsCodexMenu extends CompoundContributionItem implements IWorkbenchContribution {

    /** Command id of the "Send to Codex" action (see plugin.xml). */
    private static final String COMMAND_ID = "org.codexide.sendProblemsToCodex";

    private IServiceLocator serviceLocator;

    public ProblemsCodexMenu() {
        super();
    }

    public ProblemsCodexMenu(final String id) {
        super(id);
    }

    @Override
    public void initialize(final IServiceLocator locator) {
        serviceLocator = locator;
    }

    @Override
    protected IContributionItem[] getContributionItems() {
        final IServiceLocator locator = serviceLocator != null ? serviceLocator : PlatformUI.getWorkbench();
        final CommandContributionItemParameter parameter = new CommandContributionItemParameter(
                locator, null, COMMAND_ID, CommandContributionItem.STYLE_PUSH);
        parameter.label = "Send to Codex";
        parameter.icon = ConversationTabIcons.bubbleDescriptor();
        return new IContributionItem[] { new CommandContributionItem(parameter) };
    }
}
