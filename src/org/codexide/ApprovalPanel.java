package org.codexide;

import java.util.concurrent.CountDownLatch;

import org.codexide.codex.event.ApprovalDecision;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/**
 * Inline panel shown within the chat history when the agent requests an approval (command
 * execution, file change, additional permissions). Renders the request text with
 * Accept / Decline / Interrupt buttons and blocks the calling worker thread via a
 * {@link CountDownLatch} until the user decides. Disposing the panel while pending (surface
 * closed) or resolving the request elsewhere ({@link #resolveElsewhere()}) unblocks the
 * waiter with a decline.
 */
final class ApprovalPanel extends Composite {

    private final CountDownLatch latch = new CountDownLatch(1);
    private volatile ApprovalDecision decision = ApprovalDecision.decline();
    private volatile boolean resolvedElsewhere;

    ApprovalPanel(final Composite parent, final String title, final String message) {
        super(parent, SWT.BORDER);
        setLayout(new GridLayout(1, false));
        setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        setBackground(parent.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));

        final FontData[] baseFontData = getFont().getFontData();
        final FontData[] boldFontData = new FontData[baseFontData.length];
        for (int i = 0; i < baseFontData.length; i++) {
            boldFontData[i] = new FontData(baseFontData[i].getName(), baseFontData[i].getHeight(), SWT.BOLD);
        }
        final Font titleFont = new Font(getDisplay(), boldFontData);
        addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                titleFont.dispose();
                // Surface closed while pending: unblock the waiter (declined).
                latch.countDown();
            }
        });

        final Label titleLabel = new Label(this, SWT.WRAP);
        titleLabel.setText(title);
        titleLabel.setFont(titleFont);
        titleLabel.setBackground(getBackground());
        titleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        final Label text = new Label(this, SWT.WRAP);
        text.setText(message);
        text.setBackground(getBackground());
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        final Composite buttonRow = new Composite(this, SWT.NONE);
        buttonRow.setLayout(new GridLayout(3, true));
        buttonRow.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        buttonRow.setBackground(getBackground());

        final Button accept = new Button(buttonRow, SWT.PUSH);
        accept.setText("Accept");
        accept.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        accept.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                decide(ApprovalDecision.accept());
            }
        });

        final Button decline = new Button(buttonRow, SWT.PUSH);
        decline.setText("Decline");
        decline.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        decline.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                decide(ApprovalDecision.decline());
            }
        });

        final Button interrupt = new Button(buttonRow, SWT.PUSH);
        interrupt.setText("Interrupt");
        interrupt.setToolTipText("Decline and interrupt the running turn");
        interrupt.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        interrupt.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                decide(ApprovalDecision.cancel());
            }
        });
    }

    /** UI thread only: records the decision and unblocks the waiting worker thread. */
    private void decide(final ApprovalDecision chosen) {
        decision = chosen;
        latch.countDown();
    }

    /**
     * Marks the request as answered on another surface and unblocks the waiter (declined).
     * Callable from any thread.
     */
    void resolveElsewhere() {
        resolvedElsewhere = true;
        latch.countDown();
    }

    /** Whether the request was answered elsewhere while this panel was pending. */
    boolean isResolvedElsewhere() {
        return resolvedElsewhere;
    }

    /**
     * Blocks the calling thread until the user decides, the panel is disposed, or the request
     * is resolved elsewhere. Returns the decision (decline unless a button chose otherwise).
     */
    ApprovalDecision waitForDecision() {
        try {
            latch.await();
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return decision;
    }
}
