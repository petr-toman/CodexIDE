package org.codexide;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

/**
 * The editor "Codex" context submenu ({@code <dynamic>} element in plugin.xml),
 * built in code so its cascade item can carry the chat-bubble icon
 * ({@link ConversationTabIcons#bubbleDescriptor()}) and so the entries can be
 * regenerated every time the menu is shown.
 *
 * <p>
 * The submenu keeps three fixed entries&mdash;the two marker-producing analyses
 * ({@link CodeAnalysisReporter}, Problems view) and the native Git review&mdash;
 * followed by one entry per {@link CustomPrompt} of the "Codex &gt; Custom
 * prompts" preference table ({@link CustomPromptStore}). Every entry invokes the
 * parameterized editor command; custom prompts pass the action
 * {@code prompt:<name>}, dispatched by {@link EditorCodexHandler}.
 *
 * <p>
 * Prompts flagged {@linkplain CustomPrompt#topLevel() top-level} are pulled out
 * of the submenu and contributed directly to the editor context menu, each
 * carrying the chat-bubble icon so they read as Codex actions.
 */
public final class EditorCodexMenu extends CompoundContributionItem implements IWorkbenchContribution {

    /** Command id of the parameterized editor action (see plugin.xml). */
    private static final String COMMAND_ID = "org.codexide.editorAction";

    /** Prefix marking an action parameter as a custom prompt name. */
    public static final String ACTION_PREFIX = "prompt:";

    private IServiceLocator serviceLocator;

    public EditorCodexMenu() {
        super();
    }

    public EditorCodexMenu(final String id) {
        super(id);
    }

    @Override
    public void initialize(final IServiceLocator locator) {
        serviceLocator = locator;
    }

    @Override
    protected IContributionItem[] getContributionItems() {
        final IServiceLocator locator = serviceLocator != null ? serviceLocator : PlatformUI.getWorkbench();
        final MenuManager menu = new MenuManager("Codex",
                ConversationTabIcons.bubbleDescriptor(), "org.codexide.editorMenu");

        menu.add(command(locator, "Code Analysis by Codex", "analyze", null));
        menu.add(command(locator, "Find Possible NullPointerExceptions", "findNpe", null));
        menu.add(command(locator, "Code Changes Review (Git)", "review", null));
        menu.add(new Separator("customPrompts"));

        final List<IContributionItem> items = new ArrayList<IContributionItem>();
        items.add(menu);
        for (final CustomPrompt prompt : CustomPromptStore.load()) {
            final String name = prompt.name().trim();
            if (name.isEmpty()) {
                continue;
            }
            if (prompt.topLevel()) {
                // Directly in the context menu, with the Codex icon.
                items.add(command(locator, name, ACTION_PREFIX + name, ConversationTabIcons.bubbleDescriptor()));
            } else {
                menu.add(command(locator, name, ACTION_PREFIX + name, null));
            }
        }
        return items.toArray(new IContributionItem[items.size()]);
    }

    /**
     * One push entry invoking the editor command with the given action parameter,
     * optionally carrying {@code icon}.
     */
    private static CommandContributionItem command(final IServiceLocator locator, final String label,
            final String action, final ImageDescriptor icon) {
        final CommandContributionItemParameter parameter = new CommandContributionItemParameter(
                locator, null, COMMAND_ID, CommandContributionItem.STYLE_PUSH);
        parameter.label = label;
        parameter.icon = icon;
        final Map<String, String> arguments = new HashMap<String, String>();
        arguments.put(EditorCodexHandler.ACTION_PARAM, action);
        parameter.parameters = arguments;
        return new CommandContributionItem(parameter);
    }
}
