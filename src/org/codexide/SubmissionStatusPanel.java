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
    SubmissionStatusPanel(final Composite parent, final Runnable onCheck, final Runnable onEdit) {
        super(parent, SWT.NONE);
        setLayout(new GridLayout(3, false));
        status = new Label(this, SWT.WRAP);
        status.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        check = new Button(this, SWT.PUSH); check.setText("Check history");
        check.addListener(SWT.Selection, event -> onCheck.run());
        edit = new Button(this, SWT.PUSH); edit.setText("Edit as draft");
        edit.addListener(SWT.Selection, event -> onEdit.run());
    }
    void refresh(final OutgoingSubmission.State state, final boolean ready) {
        status.setText(switch (state) {
            case SENDING -> "Sending…";
            case ACCEPTED -> "Accepted by Codex";
            case FAILED -> "Not sent — edit the saved message and try again.";
            case UNKNOWN -> "Delivery unknown — check history before sending again.";
        });
        edit.setEnabled(state == OutgoingSubmission.State.FAILED || state == OutgoingSubmission.State.UNKNOWN);
        check.setEnabled(state == OutgoingSubmission.State.UNKNOWN && ready);
    }
}
