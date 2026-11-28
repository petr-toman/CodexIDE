package org.codexide;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/** Preview the exact IDE context the user is opting to include in a message. */
final class ContextPreviewDialog extends Dialog {
    private final String context;
    private final String action;

    private ContextPreviewDialog(final Shell shell, final String context, final String action) {
        super(shell);
        this.context = context;
        this.action = action;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    static boolean confirm(final Shell parent, final String context, final String action) {
        return new ContextPreviewDialog(parent, context, action).open() == Window.OK;
    }

    @Override
    protected void configureShell(final Shell shell) {
        super.configureShell(shell);
        shell.setText("Codex message preview");
    }

    @Override
    protected Point getInitialSize() {
        return new Point(700, 450);
    }

    @Override
    protected Control createDialogArea(final Composite parent) {
        final Composite area = (Composite) super.createDialogArea(parent);
        final Text preview = new Text(area, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
        preview.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        preview.setText(context);
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(final Composite parent) {
        createButton(parent, IDialogConstants.OK_ID, action, true);
        createButton(parent, IDialogConstants.CANCEL_ID, IDialogConstants.CANCEL_LABEL, false);
    }
}
