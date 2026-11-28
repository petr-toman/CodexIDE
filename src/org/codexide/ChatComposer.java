package org.codexide;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.*;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

/** Bordered composer with local attachment chips, file drop and a bounded growing input. */
final class ChatComposer extends Composite {
    final Text input;
    final Composite footer;
    final Composite permissions;
    private final Composite chips;
    private List<String> paths = List.of();
    private ToolItem modelSelector;
    private String modelLabel = "";

    ChatComposer(final Composite parent, final Consumer<List<String>> onDrop, final Runnable resized) {
        super(parent, SWT.BORDER);
        final GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 8; layout.marginHeight = 7; layout.verticalSpacing = 6;
        setLayout(layout);
        chips = new Composite(this, SWT.NONE);
        final RowLayout chipLayout = new RowLayout(SWT.HORIZONTAL);
        chipLayout.marginLeft = 0; chipLayout.marginRight = 0;
        chipLayout.marginTop = 0; chipLayout.marginBottom = 0; chipLayout.spacing = 5;
        chipLayout.wrap = true;
        chips.setLayout(chipLayout);
        final GridData chipData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        chipData.exclude = true; chips.setLayoutData(chipData); chips.setVisible(false);

        input = new Text(this, SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        input.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        input.setMessage("Ask Codex…  Enter to send · Shift+Enter for a new line");
        updateInputHeight();
        input.addModifyListener(event -> { updateInputHeight(); resized.run(); });
        installDrop(this, onDrop); installDrop(input, onDrop);

        footer = new Composite(this, SWT.NONE);
        footer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final GridLayout footerLayout = new GridLayout(4, false);
        footerLayout.marginWidth = 0; footerLayout.marginHeight = 0;
        footer.setLayout(footerLayout);
        footer.addListener(SWT.Resize, event -> fitModelLabel());
        permissions = new Composite(this, SWT.NONE);
        permissions.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        final GridLayout permissionLayout = new GridLayout(1, false);
        permissionLayout.marginWidth = 0; permissionLayout.marginHeight = 0;
        permissions.setLayout(permissionLayout);
        input.addListener(SWT.Resize, event -> { if (updateInputHeight()) { resized.run(); } });
    }

    void setModelLabel(final ToolItem selector, final String label) {
        modelSelector = selector; modelLabel = label;
        selector.setToolTipText("Model and reasoning effort: " + label);
        fitModelLabel();
    }

    void refreshFooter() { fitModelLabel(); }

    /** Keep Send accessible in narrow docked views; the tooltip retains the complete model. */
    private void fitModelLabel() {
        if (modelSelector == null || modelSelector.isDisposed()) { return; }
        final ToolBar bar = modelSelector.getParent();
        final GridLayout layout = (GridLayout) footer.getLayout();
        int available = footer.getClientArea().width - layout.horizontalSpacing * 3;
        for (final Control child : footer.getChildren()) {
            if (child != bar) { available -= child.computeSize(SWT.DEFAULT, SWT.DEFAULT).x; }
        }
        String shown = modelLabel;
        modelSelector.setText(shown);
        if (available > 0) {
            while (shown.length() > 4 && bar.computeSize(SWT.DEFAULT, SWT.DEFAULT).x > available) {
                shown = shown.substring(0, shown.length() - (shown.endsWith("…") ? 2 : 1)) + "…";
                modelSelector.setText(shown);
            }
        }
        footer.layout(true, true);
    }

    private boolean updateInputHeight() {
        final GridData data = (GridData) input.getLayoutData();
        int lines = input.getLineCount();
        final int width = input.getClientArea().width - 8;
        if (width > 0 && input.getCharCount() > 0) {
            lines = 0;
            final GC gc = new GC(input);
            try {
                final String preview = input.getText(0, Math.min(8191, input.getCharCount()-1));
                for (final String line : preview.split("\n", -1)) {
                    lines += Math.max(1, (gc.textExtent(line, SWT.DRAW_TAB).x + width - 1) / width);
                    if (lines >= 8) { break; }
                }
            } finally { gc.dispose(); }
        }
        final int height = Math.max(3, Math.min(8, lines)) * input.getLineHeight() + 8;
        if (data.heightHint == height) { return false; }
        data.heightHint = height;
        data.minimumHeight = input.getLineHeight() * 2;
        layout(true, true);
        return true;
    }

    void setAttachments(final List<String> values, final Consumer<String> remove) {
        if (paths.equals(values)) { return; }
        paths = List.copyOf(values);
        for (final Control child : chips.getChildren()) { child.dispose(); }
        for (final String path : paths) {
            final Button chip = new Button(chips, SWT.PUSH);
            final String name = new File(path).getName();
            chip.setText((name.length() > 32 ? name.substring(0, 29) + "…" : name).replace("&", "&&") + "  ×");
            chip.setToolTipText(path + "\nRemove attachment. Non-image files are shared as local references.");
            chip.getAccessible().addAccessibleListener(new org.eclipse.swt.accessibility.AccessibleAdapter() {
                @Override public void getName(final org.eclipse.swt.accessibility.AccessibleEvent event) {
                    event.result = "Remove attachment " + name;
                }
            });
            chip.addListener(SWT.Selection, event -> remove.accept(path));
        }
        ((GridData) chips.getLayoutData()).exclude = paths.isEmpty();
        chips.setVisible(!paths.isEmpty());
        layout(true, true);
    }

    private void installDrop(final Control control, final Consumer<List<String>> onDrop) {
        final DropTarget target = new DropTarget(control, DND.DROP_COPY | DND.DROP_DEFAULT);
        target.setTransfer(FileTransfer.getInstance());
        target.addDropListener(new DropTargetAdapter() {
            @Override public void dragEnter(final DropTargetEvent event) {
                event.detail = input.isEnabled() && (event.operations & DND.DROP_COPY) != 0 ? DND.DROP_COPY : DND.DROP_NONE;
            }
            @Override public void drop(final DropTargetEvent event) {
                if (input.isEnabled() && event.data instanceof String[]) {
                    onDrop.accept(ComposerAttachments.readableFiles(List.of((String[]) event.data)));
                } else { event.detail = DND.DROP_NONE; }
            }
        });
        control.addDisposeListener(event -> { if (!target.isDisposed()) { target.dispose(); } });
    }

    /** Theme-aware paperclip rasterized at each requested display scale. Owner disposes it. */
    static Image paperclip(final Display display) {
        final RGB color = display.getSystemColor(SWT.COLOR_LINK_FOREGROUND).getRGB();
        return new Image(display, (ImageDataProvider) zoom -> {
            final double scale = zoom / 100.0;
            final int size = Math.max(1, (int) Math.round(20 * scale));
            final ImageData data = new ImageData(size, size, 24, new PaletteData(0xff0000, 0xff00, 0xff));
            final double[] points = { 7,12, 12,7, 14,7, 15,9, 14,11, 8,17, 5,17, 3,15, 3,12, 11,4, 14,3, 17,5, 18,8, 17,11, 10,18 };
            final int pixel = data.palette.getPixel(color);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    final double px = (x + 0.5) / scale, py = (y + 0.5) / scale;
                    double distance = Double.MAX_VALUE;
                    for (int i = 0; i < points.length - 2; i += 2) {
                        final double dx = points[i+2] - points[i], dy = points[i+3] - points[i+1];
                        final double t = Math.max(0, Math.min(1, ((px-points[i])*dx + (py-points[i+1])*dy) / (dx*dx + dy*dy)));
                        distance = Math.min(distance, Math.hypot(px-points[i]-t*dx, py-points[i+1]-t*dy));
                    }
                    data.setPixel(x, y, pixel);
                    data.setAlpha(x, y, (int) Math.round(255 * Math.max(0, Math.min(1, (1.2-distance) * scale))));
                }
            }
            return data;
        });
    }
}
