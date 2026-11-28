package org.codexide;

import java.util.List;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.e4.ui.model.application.ui.advanced.MPerspective;
import org.eclipse.e4.ui.model.application.ui.MUIElement;
import org.eclipse.e4.ui.model.application.ui.advanced.MPlaceholder;
import org.eclipse.e4.ui.model.application.ui.basic.MPart;
import org.eclipse.e4.ui.model.application.ui.basic.MPartStack;
import org.eclipse.e4.ui.model.application.ui.basic.MStackElement;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.e4.ui.workbench.modeling.EPartService.PartState;
import org.eclipse.ui.IViewPart;

/**
 * Places the Codex views (conversation tabs, history) in a shared part stack to the right of the
 * editor area. The {@code perspectiveExtensions} declared in plugin.xml only apply to freshly
 * created (or reset) perspectives, so in an already-materialized workspace the views keep opening
 * in the default bottom stack; this helper fixes the placement in the live E4 model instead.
 */
final class CodexViewPlacement {

    /** Element id of the part stack created to host the Codex views. */
    private static final String STACK_ID = "org.codexide.viewStack";
    /** Id of the shared editor area placeholder, present in every perspective. */
    private static final String EDITOR_AREA_ID = "org.eclipse.ui.editorss";
    /** Width given to the Codex stack when it is created (the editors keep the rest). */
    private static final float STACK_RATIO = 0.35f;

    private CodexViewPlacement() {
    }

    /**
     * Moves {@code view} into the stack hosting the other Codex views: the stack of an already
     * open conversation or history view when there is one, otherwise a stack created to the right
     * of the editor area. No-op when the view is already in place; never throws, a failed
     * placement only leaves the view where the workbench put it.
     */
    static void placeInCodexStack(final IViewPart view) {
        try {
            final MPart part = view.getSite().getService(MPart.class);
            final EModelService modelService = view.getSite().getService(EModelService.class);
            if (part == null || modelService == null) {
                return;
            }
            // Views are shared elements: what sits in the perspective's stack is the part's
            // placeholder, not the part itself.
            final MStackElement element = part.getCurSharedRef() != null ? part.getCurSharedRef() : part;
            final MWindow window = modelService.getTopLevelWindowFor(part);
            final MPerspective perspective = window == null ? null : modelService.getActivePerspective(window);
            if (perspective == null) {
                return;
            }
            MPartStack target = findCodexStack(modelService, perspective, element);
            if (target == null) {
                target = createStackRightOfEditors(modelService, perspective);
            }
            if (target == null) {
                return;
            }
            if (!target.getChildren().contains(element)) {
                target.getChildren().add(element);
            }
            part.setVisible(true);
            part.setToBeRendered(true);
            element.setVisible(true);
            element.setToBeRendered(true);
            // A closed/restored stack can still exist in the model with rendering or visibility
            // disabled. Moving a live placeholder into it does not make that hierarchy visible.
            // Revive only this part's branch in the active perspective, preserving user placement.
            for (MUIElement parent = target; parent != null && parent != perspective; parent = parent.getParent()) {
                parent.setVisible(true);
                parent.setToBeRendered(true);
            }
            target.setSelectedElement(element);
            // Let the workbench renderer materialize/activate the moved part after reparenting.
            final EPartService parts = view.getSite().getService(EPartService.class);
            if (parts != null) { parts.showPart(part, PartState.ACTIVATE); }
        } catch (final Exception ex) {
            CodexPlugin.log(IStatus.WARNING, "Unable to place the Codex view next to the editors", ex);
        }
    }

    /**
     * The stack already hosting a Codex view other than {@code element}, wherever the user put it.
     * Stacks showing an actual view win over stacks holding only unrendered placeholders (a Codex
     * view that was closed, or the placeholders declared by the perspective extension).
     */
    private static MPartStack findCodexStack(final EModelService modelService, final MPerspective perspective,
            final MStackElement element) {
        final List<MPartStack> stacks = modelService.findElements(perspective, null, MPartStack.class, null);
        MPartStack fallback = null;
        for (final MPartStack stack : stacks) {
            if (fallback == null && STACK_ID.equals(stack.getElementId())) {
                fallback = stack;
            }
            for (final MStackElement child : stack.getChildren()) {
                if (child == element || !isCodexElement(child)) {
                    continue;
                }
                if (child.isToBeRendered()) {
                    return stack;
                }
                if (fallback == null) {
                    fallback = stack;
                }
            }
        }
        return fallback;
    }

    private static boolean isCodexElement(final MStackElement element) {
        final String id = element.getElementId();
        return id != null
                && (id.startsWith(ConversationViews.VIEW_ID) || id.startsWith(ConversationHistoryView.ID));
    }

    /** A new stack to the right of the editor area, taking {@link #STACK_RATIO} of its width. */
    private static MPartStack createStackRightOfEditors(final EModelService modelService,
            final MPerspective perspective) {
        final List<MPlaceholder> editorAreas = modelService.findElements(perspective, EDITOR_AREA_ID,
                MPlaceholder.class, null);
        if (editorAreas.isEmpty()) {
            return null;
        }
        final MPartStack stack = modelService.createModelElement(MPartStack.class);
        stack.setElementId(STACK_ID);
        modelService.insert(stack, editorAreas.get(0), EModelService.RIGHT_OF, STACK_RATIO);
        return stack;
    }
}
