package org.codexide;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * Modal dialog for setting a thread goal (objective + optional token budget).
 * Returns {@code SWT.OK} when the user clicks "Set", {@code SWT.CANCEL} otherwise.
 */
final class GoalDialog extends Dialog {

    private int result = SWT.CANCEL;
    private Text objectiveText;
    private Text budgetText;
    private String objectiveValue;
    private Long tokenBudgetValue;

    GoalDialog(final Shell parent) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        setText("Set thread goal");
    }

    int open() {
        final Shell parent = getParent();
        final Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        shell.setText(getText());
        shell.setLayout(new GridLayout(2, false));

        final Label objectiveLabel = new Label(shell, SWT.RIGHT | SWT.WRAP);
        objectiveLabel.setText("Objective");
        objectiveLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        objectiveText = new Text(shell, SWT.MULTI | SWT.WRAP | SWT.BORDER);
        objectiveText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        final GridData objectiveData = new GridData(SWT.FILL, SWT.FILL, true, true);
        objectiveData.widthHint = 400;
        objectiveData.heightHint = 80;
        objectiveText.setLayoutData(objectiveData);

        final Label budgetLabel = new Label(shell, SWT.RIGHT | SWT.WRAP);
        budgetLabel.setText("Token budget (optional)");
        budgetLabel.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        budgetText = new Text(shell, SWT.BORDER);
        budgetText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        final Composite buttonRow = new Composite(shell, SWT.NONE);
        buttonRow.setLayout(new GridLayout(2, true));
        final GridData buttonData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        buttonData.horizontalSpan = 2;
        buttonRow.setLayoutData(buttonData);

        final Button okButton = new Button(buttonRow, SWT.PUSH);
        okButton.setText("Set");
        okButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        okButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                objectiveValue = objectiveText.getText().trim();
                final String budgetStr = budgetText.getText().trim();
                if (budgetStr.isEmpty()) {
                    tokenBudgetValue = null;
                } else {
                    try {
                        tokenBudgetValue = Long.parseLong(budgetStr);
                    } catch (final NumberFormatException ex) {
                        tokenBudgetValue = null;
                    }
                }
                result = SWT.OK;
                shell.dispose();
            }
        });

        final Button cancelButton = new Button(buttonRow, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        cancelButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                result = SWT.CANCEL;
                shell.dispose();
            }
        });

        shell.pack();
        shell.open();
        final org.eclipse.swt.widgets.Display display = shell.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        return result;
    }

    String objective() {
        return objectiveValue;
    }

    Long tokenBudget() {
        return tokenBudgetValue;
    }
}
