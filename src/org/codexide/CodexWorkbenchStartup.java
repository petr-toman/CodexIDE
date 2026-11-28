package org.codexide;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.IViewReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/** Restore a usable chat only if the workbench has not already restored a Codex view. */
public final class CodexWorkbenchStartup implements IStartup {
    @Override public void earlyStartup() {
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
            final CodexPlugin plugin = CodexPlugin.getDefault();
            if (plugin == null || !plugin.getPreferenceStore().getBoolean(ConversationPreferences.REOPEN)) { return; }
            for (final IWorkbenchWindow window : PlatformUI.getWorkbench().getWorkbenchWindows()) {
                final IWorkbenchPage page = window.getActivePage();
                if (page == null) { continue; }
                boolean present = false;
                for (final IViewReference ref : page.getViewReferences()) {
                    if (ConversationView.ID.equals(ref.getId())) { present = true; break; }
                }
                if (present) { continue; }
                try {
                    // VIEW_VISIBLE does not steal focus from the active ABAP editor.
                    page.showView(ConversationView.ID, null, IWorkbenchPage.VIEW_VISIBLE);
                } catch (final Exception ex) {
                    CodexPlugin.log(IStatus.WARNING, "Unable to restore Codex view", ex);
                }
            }
        });
    }
}
