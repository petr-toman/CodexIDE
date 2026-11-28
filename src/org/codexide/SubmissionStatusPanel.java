package org.codexide;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/** Compact delivery controls; acceptance means received, not that the task finished. */
final class SubmissionStatusPanel extends Composite {
    final Label status;
    final Button edit, check;
    private org.eclipse.swt.graphics.Color muted, error;
    private org.eclipse.swt.graphics.Font small;
    SubmissionStatusPanel(final Composite parent, final Runnable onCheck, final Runnable onEdit) {
        super(parent, SWT.NONE);
        setBackground(parent.getBackground());
        final GridLayout layout = new GridLayout(3, false);
        layout.marginWidth = 10; layout.marginHeight = 1;
        setLayout(layout);
        status = new Label(this, SWT.WRAP);
        status.setBackground(parent.getBackground());
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        check = new Button(this, SWT.PUSH); check.setText("Check history");
        check.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        check.addListener(SWT.Selection, event -> onCheck.run());
        edit = new Button(this, SWT.PUSH); edit.setText("Edit as draft");
        edit.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        edit.addListener(SWT.Selection, event -> onEdit.run());
    }
    /** Borrowed theme resources remain owned by the surrounding history panel. */
    void setQuietStyle(final org.eclipse.swt.graphics.Color muted, final org.eclipse.swt.graphics.Color error,
            final org.eclipse.swt.graphics.Font small) {
        this.muted = muted; this.error = error; this.small = small;
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        status.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
    }
    void refresh(final OutgoingSubmission.State state, final boolean ready) {
        status.setText(switch (state) {
            case SENDING -> "Sending…";
            case ACCEPTED -> "Accepted by Codex";
            case FAILED -> "Not sent — edit the saved message and try again.";
            case UNKNOWN -> "Delivery unknown — check history before sending again.";
        });
        if (small != null) {
            final boolean quiet = state == OutgoingSubmission.State.ACCEPTED || state == OutgoingSubmission.State.SENDING;
            status.setAlignment(quiet ? SWT.RIGHT : SWT.LEFT);
            status.setFont(quiet ? small : getFont());
            status.setForeground(quiet ? muted : error);
        }
        edit.setEnabled(state == OutgoingSubmission.State.FAILED || state == OutgoingSubmission.State.UNKNOWN);
        check.setEnabled(state == OutgoingSubmission.State.UNKNOWN && ready);
        // Keep recovery available where it matters, without two disabled buttons on every
        // successfully delivered message. No delivery state or retry behavior changes.
        check.setVisible(state == OutgoingSubmission.State.UNKNOWN);
        ((GridData) check.getLayoutData()).exclude = !check.getVisible();
        edit.setVisible(edit.getEnabled());
        ((GridData) edit.getLayoutData()).exclude = !edit.getVisible();
        layout(true, true);
    }
}
