package org.codexide;

import java.lang.reflect.InvocationTargetException;

import org.eclipse.compare.ICompareContainer;
import org.eclipse.compare.ICompareNavigator;
import org.eclipse.compare.structuremergeviewer.ICompareInput;
import org.eclipse.compare.structuremergeviewer.ICompareInputChangeListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IActionBars;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.services.IServiceLocator;

/**
 * Embeds an Eclipse compare viewer in the Changes tab of a {@link CodexChatComposite}: each diff
 * update rebuilds a {@link TurnDiffCompareInput} inside the tab and selects the first change, so
 * the first modified file's side-by-side comparison is visible right away. While the turn has no
 * changes yet, a placeholder label is shown instead.
 */
public final class TurnDiffViewer implements CodexChatComposite.DiffViewer {

    /** View part hosting the tab; scopes the compare viewer's command handlers to that part. */
    private final IWorkbenchPart part;
    private Composite container;
    private StackLayout stack;
    private Label placeholder;
    private Control compareControl;
    /** Last diff rendered, so identical updates do not rebuild the viewer. */
    private String lastDiff;
    private boolean largeDiff;

    public TurnDiffViewer(final IWorkbenchPart part) {
        this.part = part;
    }

    @Override
    public Control createControl(final Composite parent) {
        container = new Composite(parent, SWT.NONE);
        stack = new StackLayout();
        container.setLayout(stack);
        placeholder = new Label(container, SWT.NONE);
        placeholder.setText("No changes yet.");
        stack.topControl = placeholder;
        return container;
    }

    @Override
    public void setDiff(final String unifiedDiff) {
        if (container == null || container.isDisposed()) {
            return;
        }
        final String diff = unifiedDiff == null || unifiedDiff.trim().isEmpty() ? null : unifiedDiff;
        if (!largeDiff && (diff == null ? lastDiff == null : diff.equals(lastDiff))) {
            return;
        }
        largeDiff = false;
        placeholder.setText("No changes yet.");
        lastDiff = diff;
        container.setRedraw(false);
        try {
            if (compareControl != null && !compareControl.isDisposed()) {
                compareControl.dispose();
            }
            compareControl = diff == null ? null : createCompareControl(diff);
            stack.topControl = compareControl != null ? compareControl : placeholder;
            container.layout(true, true);
        } finally {
            container.setRedraw(true);
        }
    }

    @Override
    public void showLargeDiff() {
        if (largeDiff || container == null || container.isDisposed()) { return; }
        setDiff(null);
        largeDiff = true;
        placeholder.setText("This diff is too large for the inline viewer. Open Git diff for the full changes.");
        container.layout();
    }

    /** Builds the compare editor area for {@code diff} and selects its first change. */
    private Control createCompareControl(final String diff) {
        try {
            final TurnDiffCompareInput input = new TurnDiffCompareInput(diff);
            input.setContainer(new PartCompareContainer(part));
            input.run(new NullProgressMonitor());
            final Control control = input.createContents(container);
            // Jump to the first change so the first modified file's comparison shows up
            // immediately instead of an empty content pane.
            input.getNavigator().selectChange(true);
            return control;
        } catch (final Exception ex) {
            CodexPlugin.log(IStatus.ERROR, "Unable to render the changes in the compare viewer", ex);
            return null;
        }
    }

    /**
     * Compare container exposing the hosting view's service locator. Without it, the merge viewer
     * registers its navigation command handlers (select next/previous change, copy...) shell-wide
     * via {@code ActiveShellExpression}, and two conversation views showing changes at the same
     * time end up with "IllegalStateException: Conflicting handlers" on the next handler lookup.
     * With the part's service locator the handlers are only active while the view is, so multiple
     * views coexist.
     * <p>
     * {@link #getWorkbenchPart()} must stay {@code null}: JDT's {@code JavaMergeViewer} uses the
     * container's part to build a {@code CompilationUnitEditorAdapter}, which casts the part's site
     * to {@code IEditorSite}. Hosted in a view that cast throws {@code ClassCastException}
     * mid-construction, and the half-built merge viewer then NPEs ({@code fAncestor} null) on every
     * deferred layout. With no part, {@code JavaMergeViewer} falls back to plain source viewers,
     * which keep Java syntax coloring, and handler scoping still works because
     * {@code CompareHandlerService} consults {@link #getServiceLocator()} first.
     */
    private static final class PartCompareContainer implements ICompareContainer {

        private final IWorkbenchPart part;

        PartCompareContainer(final IWorkbenchPart part) {
            this.part = part;
        }

        @Override
        public IWorkbenchPart getWorkbenchPart() {
            // See the class javadoc: JDT's JavaMergeViewer cannot host an editor adapter in a view.
            return null;
        }

        @Override
        public IServiceLocator getServiceLocator() {
            return part.getSite();
        }

        @Override
        public IActionBars getActionBars() {
            return null;
        }

        @Override
        public ICompareNavigator getNavigator() {
            return null;
        }

        @Override
        public void setStatusMessage(final String message) {
            // The Changes tab has no status line.
        }

        @Override
        public void registerContextMenu(final MenuManager menu, final ISelectionProvider selectionProvider) {
            // The embedded viewer keeps its built-in context menu.
        }

        @Override
        public void addCompareInputChangeListener(final ICompareInput input, final ICompareInputChangeListener listener) {
            input.addCompareInputChangeListener(listener);
        }

        @Override
        public void removeCompareInputChangeListener(final ICompareInput input, final ICompareInputChangeListener listener) {
            input.removeCompareInputChangeListener(listener);
        }

        @Override
        public void run(final boolean fork, final boolean cancelable, final IRunnableWithProgress runnable)
                throws InvocationTargetException, InterruptedException {
            PlatformUI.getWorkbench().getProgressService().run(fork, cancelable, runnable);
        }

        @Override
        public void runAsynchronously(final IRunnableWithProgress runnable) {
            part.getSite().getShell().getDisplay().asyncExec(() -> {
                try {
                    runnable.run(new NullProgressMonitor());
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.ERROR, "Compare viewer operation failed", ex);
                }
            });
        }
    }
}
