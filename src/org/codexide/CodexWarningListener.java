package org.codexide;

import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.TurnError;
import org.codexide.json.JSONObject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.jface.action.IStatusLineManager;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * Session-wide bridge that surfaces App Server warnings and errors to the workbench:
 * {@code configWarning} (broken or partially applied config), {@code warning}
 * (runtime warnings) and {@code error} (server-side turn errors) are logged to the
 * platform log (Error Log view) and shown as a transient message on the active
 * part's status line.
 *
 * <p>
 * This complements the in-conversation warning bubbles rendered by the chat
 * surface: it makes warnings visible even when no Codex conversation is open, and
 * config warnings (which are not scoped to any thread) get a single, workbench-level
 * home instead of being repeated in every open conversation.
 */
final class CodexWarningListener implements CodexEventListener {

    private final Display display;

    CodexWarningListener(final Display display) {
        this.display = display;
    }

    @Override
    public void onConfigWarning(final JSONObject params) {
        final String summary = params.optString("summary", null);
        if (summary == null) {
            return;
        }
        final StringBuilder message = new StringBuilder("Codex config warning: ").append(summary);
        final String path = params.optString("path", null);
        if (path != null && !path.isEmpty()) {
            message.append(" (").append(path).append(')');
        }
        final String details = params.optString("details", null);
        report(IStatus.WARNING, message.toString(), details);
    }

    @Override
    public void onWarning(final JSONObject params) {
        final String message = params.optString("message", null);
        if (message != null && !message.isEmpty()) {
            report(IStatus.WARNING, "Codex warning: " + message, null);
        }
    }

    @Override
    public void onDeprecationNotice(final JSONObject params) {
        final String summary = params.optString("summary", null);
        if (summary != null && !summary.isEmpty()) {
            report(IStatus.WARNING, "Codex deprecation notice: " + summary,
                    org.codexide.codex.model.JsonSupport.optStringOrNull(params, "details"));
        }
    }

    @Override
    public void onGuardianWarning(final String threadId, final String message, final JSONObject params) {
        if (message != null && !message.isEmpty()) {
            report(IStatus.WARNING, "Codex guardian warning: " + message, null);
        }
    }

    @Override
    public void onError(final String threadId, final TurnError error, final boolean willRetry, final JSONObject params) {
        final String message = error == null || error.message() == null ? "(no message)" : error.message();
        final StringBuilder summary = new StringBuilder("Codex error: ").append(message);
        if (willRetry) {
            summary.append(" (retrying)");
        }
        // A retried error is transient; log it as a warning so it does not read as fatal.
        report(willRetry ? IStatus.WARNING : IStatus.ERROR, summary.toString(),
                error == null ? null : error.additionalDetails());
    }

    /** Logs to the platform log and shows a one-line message on the active status line. */
    private void report(final int severity, final String message, final String details) {
        final String logMessage = details == null || details.isEmpty() ? message : message + "\n" + details;
        CodexPlugin.log(severity, logMessage, null);
        if (display == null || display.isDisposed()) {
            return;
        }
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                showOnStatusLine(message);
            }
        });
    }

    /** UI thread: shows {@code message} on the active view/editor status line, if reachable. */
    private static void showOnStatusLine(final String message) {
        if (!PlatformUI.isWorkbenchRunning()) {
            return;
        }
        final IWorkbench workbench = PlatformUI.getWorkbench();
        final IWorkbenchWindow window = workbench.getActiveWorkbenchWindow();
        if (window == null) {
            return;
        }
        final IWorkbenchPage page = window.getActivePage();
        if (page == null) {
            return;
        }
        final IWorkbenchPart part = page.getActivePart();
        final IStatusLineManager statusLine = statusLineOf(part);
        if (statusLine != null) {
            statusLine.setMessage(message);
        }
    }

    /** The status line manager of {@code part} when it is a view or editor, else null. */
    private static IStatusLineManager statusLineOf(final IWorkbenchPart part) {
        if (part instanceof IViewPart) {
            return ((IViewPart) part).getViewSite().getActionBars().getStatusLineManager();
        }
        if (part instanceof IEditorPart) {
            return ((IEditorPart) part).getEditorSite().getActionBars().getStatusLineManager();
        }
        return null;
    }
}
