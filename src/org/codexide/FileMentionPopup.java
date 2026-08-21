package org.codexide;

import java.util.ArrayList;
import java.util.List;

import org.codexide.codex.model.FileMatch;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

/**
 * Completion popup for {@code @file} mentions in the chat input: a borderless
 * on-top shell showing the best {@code fuzzyFileSearch} matches under the input
 * caret. The input keeps the keyboard focus; the host forwards Up/Down/Enter/Esc
 * ({@link #moveSelection}, {@link #selectedMatch}, {@link #hide}) and a click on
 * a row chooses it. UI thread only.
 */
final class FileMentionPopup {

    /** Called on the UI thread when a match is chosen (click or Enter). */
    interface Listener {
        void fileChosen(FileMatch match);
    }

    private static final int MAX_ROWS = 8;

    private final Text input;
    private final Listener listener;
    private Shell shell;
    private Table table;
    private final List<FileMatch> shown = new ArrayList<FileMatch>();

    FileMentionPopup(final Text input, final Listener listener) {
        this.input = input;
        this.listener = listener;
    }

    /** Shows (or refreshes) the popup under the input caret; hides when empty. */
    void show(final List<FileMatch> matches) {
        if (input.isDisposed()) {
            return;
        }
        if (matches == null || matches.isEmpty()) {
            hide();
            return;
        }
        ensureShell();
        shown.clear();
        table.setRedraw(false);
        table.removeAll();
        for (final FileMatch match : matches) {
            if (shown.size() >= MAX_ROWS) {
                break;
            }
            if (match == null || match.fileName() == null) {
                continue;
            }
            shown.add(match);
            final TableItem item = new TableItem(table, SWT.NONE);
            final String path = match.path() == null ? "" : match.path();
            item.setText(path.isEmpty() || path.equals(match.fileName())
                    ? match.fileName()
                    : match.fileName() + "  :  " + path);
            item.setData(match);
        }
        table.setRedraw(true);
        if (shown.isEmpty()) {
            hide();
            return;
        }
        table.setSelection(0);

        final Point caret = input.getCaretLocation();
        final Point anchor = input.toDisplay(caret.x, caret.y + input.getLineHeight() + 2);
        final int height = table.getItemHeight() * shown.size() + 8;
        shell.setBounds(anchor.x, anchor.y, 460, height);
        // setVisible (not open) so the input keeps the keyboard focus.
        shell.setVisible(true);
    }

    void hide() {
        if (shell != null && !shell.isDisposed()) {
            shell.setVisible(false);
        }
        shown.clear();
    }

    /** Hides unless the popup itself holds the focus (i.e. it was just clicked). */
    void hideUnlessFocused() {
        if (shell == null || shell.isDisposed() || input.isDisposed()) {
            return;
        }
        final Control focus = input.getDisplay().getFocusControl();
        if (focus != table) {
            hide();
        }
    }

    boolean isVisible() {
        return shell != null && !shell.isDisposed() && shell.isVisible() && !shown.isEmpty();
    }

    /** Moves the highlighted row by {@code delta}, clamped to the list. */
    void moveSelection(final int delta) {
        if (!isVisible()) {
            return;
        }
        final int count = table.getItemCount();
        if (count == 0) {
            return;
        }
        int index = table.getSelectionIndex() + delta;
        index = Math.max(0, Math.min(count - 1, index));
        table.setSelection(index);
    }

    /** The highlighted match, or null when the popup is hidden or empty. */
    FileMatch selectedMatch() {
        if (!isVisible()) {
            return null;
        }
        final int index = table.getSelectionIndex();
        if (index < 0 || index >= table.getItemCount()) {
            return null;
        }
        final Object data = table.getItem(index).getData();
        return data instanceof FileMatch ? (FileMatch) data : null;
    }

    void dispose() {
        if (shell != null && !shell.isDisposed()) {
            shell.dispose();
        }
        shell = null;
        table = null;
        shown.clear();
    }

    private void ensureShell() {
        if (shell != null && !shell.isDisposed()) {
            return;
        }
        shell = new Shell(input.getShell(), SWT.NO_TRIM | SWT.ON_TOP | SWT.TOOL);
        shell.setLayout(new FillLayout());
        table = new Table(shell, SWT.SINGLE | SWT.FULL_SELECTION);
        table.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(final SelectionEvent event) {
                // A click chooses the row right away (keyboard moves never fire this).
                listener.fileChosen(selectedMatch());
            }
        });
    }
}
