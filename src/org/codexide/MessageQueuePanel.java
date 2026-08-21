package org.codexide;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DragSource;
import org.eclipse.swt.dnd.DragSourceAdapter;
import org.eclipse.swt.dnd.DragSourceEvent;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetAdapter;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;

/**
 * The list of messages waiting to be sent, shown just above the composer and hidden while the queue
 * is empty. Messages are queued with Ctrl+Enter (or Ctrl+click on Send) and leave the queue one at
 * a time: {@link CodexChatComposite} polls the head every time a turn ends.
 *
 * <p>
 * The panel owns the queue itself and lets the user reorder it (▲/▼ buttons, Alt+Up/Alt+Down, or
 * drag and drop), edit an entry ({@link QueuedMessageDialog}) and remove entries. It also carries
 * the paused state: after a failed or interrupted turn the host pauses the queue so nothing else is
 * sent until the user presses "Resume".
 *
 * <p>
 * UI thread only. Visibility follows the same {@code GridData.exclude} idiom as the other transient
 * bars of the composer.
 */
final class MessageQueuePanel extends Composite {

    /**
     * Rows shown before the table starts scrolling. Kept small on purpose: the panel shares the
     * lower sash pane with the composer, and the table height is what squeezes the input field.
     */
    private static final int VISIBLE_ROWS = 3;

    /** Extra pixels added to the table height hint so the border does not clip the last row. */
    private static final int TABLE_PADDING = 6;

    /** Host callbacks; both run on the UI thread. */
    interface Listener {
        /** The queue content or the paused state changed (the host may want to drain it). */
        void queueChanged();
    }

    private final Listener listener;
    private final List<QueuedMessage> messages = new ArrayList<QueuedMessage>();

    private final Label headerLabel;
    private final Button resumeButton;
    private final Table table;
    private final TableColumn messageColumn;

    private final ToolItem removeItem;

    private boolean paused;
    private String pauseReason;
    /** Index being dragged; -1 while no drag is in progress. */
    private int dragIndex = -1;

    MessageQueuePanel(final Composite parent, final Listener listener) {
        super(parent, SWT.NONE);
        this.listener = listener;

        // One compact header row (label + resume + flat action toolbar), then the table across the
        // full width: a button column would set the panel height and swallow the composer.
        final GridLayout layout = new GridLayout(3, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 2;
        setLayout(layout);
        final GridData panelData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        panelData.exclude = true;
        setLayoutData(panelData);
        setVisible(false);

        headerLabel = new Label(this, SWT.NONE);
        headerLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        resumeButton = new Button(this, SWT.PUSH);
        resumeButton.setText("▶ Resume");
        resumeButton.setToolTipText("Resumes sending the queued messages");
        final GridData resumeData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        resumeData.exclude = true;
        resumeButton.setLayoutData(resumeData);
        resumeButton.setVisible(false);
        resumeButton.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                setPaused(false, null);
            }
        });

        final ToolBar actions = new ToolBar(this, SWT.FLAT);
        actions.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));

        removeItem = toolItem(actions, "✖", "Remove from the queue");
        removeItem.setForeground(new Color(255, 0, 0));
        removeItem.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                removeSelected();
            }
        });

        table = new Table(this, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL);
        final GridData tableData = new GridData(SWT.FILL, SWT.TOP, true, false);
        tableData.horizontalSpan = 3;
        tableData.heightHint = table.getItemHeight() + TABLE_PADDING;
        table.setLayoutData(tableData);
        messageColumn = new TableColumn(table, SWT.LEFT);
        messageColumn.setWidth(400);
        table.addControlListener(new ControlAdapter() {
            @Override
            public void controlResized(final ControlEvent event) {
                final int width = table.getClientArea().width;
                if (width > 50) {
                    messageColumn.setWidth(width);
                }
            }
        });
        table.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                updateButtons();
            }
        });

        table.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(final KeyEvent event) {
                if (event.keyCode == SWT.ARROW_UP && (event.stateMask & SWT.ALT) != 0) {
                    move(-1);
                    event.doit = false;
                } else if (event.keyCode == SWT.ARROW_DOWN && (event.stateMask & SWT.ALT) != 0) {
                    move(1);
                    event.doit = false;
                } else if (event.keyCode == SWT.DEL) {
                    removeSelected();
                    event.doit = false;
                }
            }
        });
        installDragAndDrop();

        refresh();
    }

    private static ToolItem toolItem(final ToolBar parent, final String text, final String tooltip) {
        final ToolItem item = new ToolItem(parent, SWT.PUSH);
        item.setText(text);
        item.setToolTipText(tooltip);
        return item;
    }

    // ------------------------------------------------------------------
    // Queue content
    // ------------------------------------------------------------------

    void add(final QueuedMessage message) {
        if (message == null) {
            return;
        }
        messages.add(message);
        refresh();
        notifyListener();
    }

    /** Removes and returns the head of the queue, or null when it is empty. */
    QueuedMessage poll() {
        if (messages.isEmpty()) {
            return null;
        }
        final QueuedMessage head = messages.remove(0);
        refresh();
        return head;
    }

    boolean isEmpty() {
        return messages.isEmpty();
    }

    int size() {
        return messages.size();
    }

    void clear() {
        if (messages.isEmpty()) {
            return;
        }
        messages.clear();
        refresh();
        notifyListener();
    }

    boolean isPaused() {
        return paused;
    }

    /**
     * Pauses (or resumes) the queue. While paused nothing is dequeued; {@code reason} is shown in
     * the header. Resuming notifies the host so it can send the next message straight away.
     */
    void setPaused(final boolean value, final String reason) {
        if (paused == value) {
            return;
        }
        paused = value;
        pauseReason = value ? reason : null;
        refresh();
        notifyListener();
    }

    // ------------------------------------------------------------------
    // Editing actions
    // ------------------------------------------------------------------

    private void move(final int delta) {
        final int index = table.getSelectionIndex();
        final int target = index + delta;
        if (index < 0 || target < 0 || target >= messages.size()) {
            return;
        }
        messages.add(target, messages.remove(index));
        refresh();
        table.setSelection(target);
        updateButtons();
    }

    private void removeSelected() {
        final int index = table.getSelectionIndex();
        if (index < 0) {
            return;
        }
        messages.remove(index);
        refresh();
        if (!messages.isEmpty()) {
            table.setSelection(Math.min(index, messages.size() - 1));
        }
        updateButtons();
        notifyListener();
    }

    // ------------------------------------------------------------------
    // Drag and drop reordering
    // ------------------------------------------------------------------

    /**
     * Intra-table reordering. Source and target are the same widget, so the dragged row is kept in
     * {@link #dragIndex} and the {@link TextTransfer} payload is only a carrier (writing a custom
     * {@code Transfer} would buy nothing here).
     */
    private void installDragAndDrop() {
        final DragSource dragSource = new DragSource(table, DND.DROP_MOVE);
        dragSource.setTransfer(new Transfer[] { TextTransfer.getInstance() });
        dragSource.addDragListener(new DragSourceAdapter() {
            @Override
            public void dragStart(final DragSourceEvent event) {
                dragIndex = table.getSelectionIndex();
                event.doit = dragIndex >= 0;
            }

            @Override
            public void dragSetData(final DragSourceEvent event) {
                event.data = String.valueOf(dragIndex);
            }

            @Override
            public void dragFinished(final DragSourceEvent event) {
                dragIndex = -1;
            }
        });

        final DropTarget dropTarget = new DropTarget(table, DND.DROP_MOVE);
        dropTarget.setTransfer(new Transfer[] { TextTransfer.getInstance() });
        dropTarget.addDropListener(new DropTargetAdapter() {
            @Override
            public void dragOver(final DropTargetEvent event) {
                event.feedback = DND.FEEDBACK_SCROLL | (dropsAfter(event) ? DND.FEEDBACK_INSERT_AFTER : DND.FEEDBACK_INSERT_BEFORE);
            }

            @Override
            public void drop(final DropTargetEvent event) {
                if (dragIndex < 0 || dragIndex >= messages.size()) {
                    return;
                }
                final int insertAt = dropIndex(event);
                if (insertAt < 0 || insertAt == dragIndex) {
                    return;
                }
                final QueuedMessage moved = messages.remove(dragIndex);
                // Removing the source row shifts everything after it one slot down.
                final int selection = insertAt > dragIndex ? insertAt - 1 : insertAt;
                messages.add(selection, moved);
                refresh();
                table.setSelection(selection);
                updateButtons();
            }
        });
    }

    /** True when the cursor sits in the lower half of the hovered row. */
    private boolean dropsAfter(final DropTargetEvent event) {
        if (!(event.item instanceof TableItem)) {
            return true;
        }
        final Point point = table.toControl(event.x, event.y);
        final Rectangle bounds = ((TableItem) event.item).getBounds();
        return point.y > bounds.y + bounds.height / 2;
    }

    /**
     * Insertion index for the current cursor position; {@code messages.size()} past the last row.
     */
    private int dropIndex(final DropTargetEvent event) {
        if (!(event.item instanceof TableItem)) {
            return messages.size();
        }
        final int hovered = table.indexOf((TableItem) event.item);
        if (hovered < 0) {
            return messages.size();
        }
        return dropsAfter(event) ? hovered + 1 : hovered;
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    /** Rewrites the table and shows or hides the whole panel depending on the queue content. */
    private void refresh() {
        if (isDisposed()) {
            return;
        }
        table.setRedraw(false);
        table.removeAll();
        for (final QueuedMessage message : messages) {
            final TableItem item = new TableItem(table, SWT.NONE);
            item.setText(message.previewLabel());
        }
        table.setRedraw(true);

        final boolean any = !messages.isEmpty();
        if (!any) {
            // An empty queue has nothing to hold back: never keep a stale paused state that would
            // silently swallow the next queued message.
            paused = false;
            pauseReason = null;
        }
        // Short header: it shares its row with the toolbar, so a long sentence just gets clipped.
        // The full wording lives in the tooltip.
        // No emoji in the header: the hourglass and pause glyphs fall back to a box in the default
        // Eclipse UI font on Windows.
        if (paused) {
            headerLabel.setText("Queue paused (" + messages.size() + ")");
            headerLabel.setToolTipText(messages.size() + " message(s) kept" + (pauseReason == null ? "" : " — " + pauseReason) + ". Use \"Resume\" to start sending again.");
        } else {
            headerLabel.setText("Queued messages (" + messages.size() + ")");
            headerLabel.setToolTipText("Sent one after the other, each as soon as the previous turn ends.");
        }
        setControlVisible(resumeButton, paused && any);
        updateButtons();

        // The table grows with the queue up to VISIBLE_ROWS, then scrolls: a fixed height would
        // steal room from the composer for a single queued message.
        final GridData tableData = (GridData) table.getLayoutData();
        final int rows = Math.max(1, Math.min(messages.size(), VISIBLE_ROWS));
        tableData.heightHint = rows * table.getItemHeight() + TABLE_PADDING;

        final GridData data = (GridData) getLayoutData();
        if (data.exclude == any) {
            data.exclude = !any;
            setVisible(any);
        }
        layout(true, true);
        getParent().layout(true, true);
    }

    private void updateButtons() {
        final int index = table.getSelectionIndex();
        removeItem.setEnabled(index >= 0);
    }

    /** Same include/exclude idiom as the other optional widgets of the composer. */
    private static void setControlVisible(final Control control, final boolean visible) {
        final GridData data = (GridData) control.getLayoutData();
        if (data.exclude != visible && control.getVisible() == visible) {
            return;
        }
        data.exclude = !visible;
        control.setVisible(visible);
    }

    private void notifyListener() {
        if (listener != null) {
            listener.queueChanged();
        }
    }
}
