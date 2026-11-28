package org.codexide;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.e4.ui.model.application.ui.advanced.MAdvancedFactory;
import org.eclipse.e4.ui.model.application.ui.basic.*;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.ui.*;

/** Exercise the real placement helper against a hidden saved dock and real E4 model elements. */
public final class ViewPlacementTests {
    @SuppressWarnings("unchecked")
    static <T> T proxy(final Class<T> type, final java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
    }
    static Object objectMethod(final Object proxy, final java.lang.reflect.Method method, final Object[] args) {
        return switch (method.getName()) {
            case "toString" -> "test-" + proxy.getClass().getInterfaces()[0].getSimpleName();
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> null;
        };
    }
    public static void main(final String[] args) {
        final MPart part = MBasicFactory.INSTANCE.createPart();
        part.setElementId("org.codexide.conversationView:new");
        final MPartStack original = MBasicFactory.INSTANCE.createPartStack(); original.getChildren().add(part);
        final MPartStack hidden = MBasicFactory.INSTANCE.createPartStack();
        hidden.setElementId("org.codexide.viewStack"); hidden.setVisible(false); hidden.setToBeRendered(false);
        final MPart old = MBasicFactory.INSTANCE.createPart(); old.setElementId("org.codexide.conversationView:old");
        hidden.getChildren().add(old);
        final var perspective = MAdvancedFactory.INSTANCE.createPerspective();
        perspective.getChildren().add(original); perspective.getChildren().add(hidden);
        final MWindow window = MBasicFactory.INSTANCE.createWindow();
        final AtomicInteger activations = new AtomicInteger();
        final EModelService models = proxy(EModelService.class, (p,m,a) -> switch (m.getName()) {
            case "getTopLevelWindowFor" -> window;
            case "getActivePerspective" -> perspective;
            case "findElements" -> List.of(original, hidden);
            default -> objectMethod(p,m,a);
        });
        final EPartService parts = proxy(EPartService.class, (p,m,a) -> {
            if ("showPart".equals(m.getName())) {
                RegressionTests.require(a[0] == part && a[1] == EPartService.PartState.ACTIVATE, "reveal moved part through Eclipse activation service");
                activations.incrementAndGet(); return part;
            }
            return objectMethod(p,m,a);
        });
        final IViewSite site = proxy(IViewSite.class, (p,m,a) -> "getService".equals(m.getName())
                ? a[0] == MPart.class ? part : a[0] == EModelService.class ? models : a[0] == EPartService.class ? parts : null
                : objectMethod(p,m,a));
        final IViewPart view = proxy(IViewPart.class, (p,m,a) -> "getSite".equals(m.getName()) ? site : objectMethod(p,m,a));
        CodexViewPlacement.placeInCodexStack(view);
        RegressionTests.require(hidden.getChildren().contains(part) && hidden.getSelectedElement() == part, "new view placed in its saved stack");
        RegressionTests.require(hidden.isVisible() && hidden.isToBeRendered(), "hidden saved dock is revealed");
        RegressionTests.require(part.isVisible() && part.isToBeRendered() && activations.get() == 1, "moved conversation explicitly activated");
        final IWorkbenchPage page = proxy(IWorkbenchPage.class, ViewPlacementTests::objectMethod);
        final IWorkbenchWindow ready = proxy(IWorkbenchWindow.class, (p,m,a) -> "getActivePage".equals(m.getName()) ? page : objectMethod(p,m,a));
        final IWorkbenchWindow empty = proxy(IWorkbenchWindow.class, ViewPlacementTests::objectMethod);
        RegressionTests.require(ConversationViews.activePage(null, new IWorkbenchWindow[] { empty, ready }) == page, "inactive macOS window falls back to an existing page");
        RegressionTests.require(ConversationViews.activePage(ready, new IWorkbenchWindow[0]) == page, "active page retains priority");
        RegressionTests.require(ConversationViews.activePage(empty, new IWorkbenchWindow[0]) == null, "missing workbench page is detectable instead of silently opening nowhere");
        System.out.println("PASS: hidden saved Codex dock is revealed and the new conversation activated");
    }
}
