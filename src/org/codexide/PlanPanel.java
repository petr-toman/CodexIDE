package org.codexide;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.DisposeEvent;
import org.eclipse.swt.events.DisposeListener;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.MouseMoveListener;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

/**
 * Content of the "Plan" tab: the agent's plan as a table : a status icon (pending / running /
 * done), the step text, and the time spent on the step. The active step : the one reported
 * inProgress, or the first non-completed one when the agent skips that status : has its duration
 * tick every second, and completed steps keep their final duration, so the table doubles as a
 * timing history of the turn. An optional explanation line from the agent is shown above the table.
 *
 * <p>
 * In the official plan collaboration mode the plan is not reported through the plan tool but
 * streamed as a {@code plan} thread item: that markdown document is rendered above the table
 * ({@link #appendDocumentDelta}, {@link #setDocumentText}), and the table only appears once
 * {@code update_plan} steps arrive (typically while the plan is executed).
 *
 * <p>
 * UI thread only. {@link #update} feeds it {@code turn/plan/updated} payloads. The plan is
 * rewritten wholesale on every update, so stopwatches are keyed by step text and survive rewrites;
 * {@link #freeze} stops the clock of any still-running step when the turn ends.
 */
final class PlanPanel extends Composite {

    /** Per-step stopwatch, keyed by step text; survives plan rewrites within the conversation. */
    private static final class StepTiming {
        /** Start of the current run; meaningful only while {@link #running}. */
        long startMillis;
        /** Time accumulated over past runs of this step. */
        long frozenMillis;
        boolean running;

        long elapsed(final long now) {
            return frozenMillis + (running ? now - startMillis : 0L);
        }
    }

    /** Interval between re-renders of the streamed plan document (each re-parses it fully). */
    private static final int DOCUMENT_RENDER_THROTTLE_MS = 200;

    private final Label explanationLabel;
    /** Markdown viewer for the plan document streamed as a {@code plan} thread item. */
    private final StyledText documentText;
    /** Raw markdown backing {@link #documentText}; re-parsed wholesale on each render. */
    private final StringBuilder documentMarkdown = new StringBuilder();
    private final BubbleFonts fonts;
    private boolean documentRenderPending;
    private boolean documentTruncated;
    private final Table table;
    private final TableColumn statusColumn;
    private final TableColumn stepColumn;
    private final TableColumn durationColumn;
    private final Image pendingIcon;
    private final Image runningIcon;
    private final Image doneIcon;

    private final Map<String, StepTiming> timings = new HashMap<String, StepTiming>();
    private boolean tickScheduled;
    /** Steps of the current plan (all / not yet completed). */
    private int totalSteps;
    private int remainingSteps;

    PlanPanel(final Composite parent) {
        super(parent, SWT.NONE);
        setLayout(new GridLayout(1, false));

        explanationLabel = new Label(this, SWT.WRAP);
        final GridData explanationData = new GridData(SWT.FILL, SWT.TOP, true, false);
        explanationData.exclude = true;
        explanationLabel.setLayoutData(explanationData);
        explanationLabel.setVisible(false);

        // Same theme-following colors as the chat history; hidden until a document arrives.
        documentText = new StyledText(this, SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL | SWT.BORDER);
        documentText.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        documentText.setBackground(getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
        documentText.setForeground(getDisplay().getSystemColor(SWT.COLOR_LIST_FOREGROUND));
        documentText.setMargins(8, 8, 8, 8);
        final GridData documentData = new GridData(SWT.FILL, SWT.FILL, true, true);
        documentData.exclude = true;
        documentText.setLayoutData(documentData);
        documentText.setVisible(false);
        documentText.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseDown(final MouseEvent event) {
                if (event.button != 1) {
                    return;
                }
                final String url = linkAt(event.x, event.y);
                if (url == null || url.startsWith("@")) {
                    return;
                }
                // Same routing as ChatBubble: workspace files open in an editor, the rest
                // goes to the system handler.
                if (!EclipseIDEContext.openWorkspaceFile(url)) {
                    final boolean webUrl = url.startsWith("http://") || url.startsWith("https://");
                    Program.launch(webUrl ? url : EclipseIDEContext.stripLineNumber(url));
                }
            }
        });
        documentText.addMouseMoveListener(new MouseMoveListener() {
            @Override
            public void mouseMove(final MouseEvent event) {
                final boolean overLink = linkAt(event.x, event.y) != null;
                documentText.setCursor(overLink ? getDisplay().getSystemCursor(SWT.CURSOR_HAND) : null);
            }
        });
        fonts = new BubbleFonts(getDisplay(), getFont());
        addDisposeListener(new DisposeListener() {
            @Override
            public void widgetDisposed(final DisposeEvent event) {
                fonts.dispose();
            }
        });

        table = new Table(this, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        table.setData("org.eclipse.e4.ui.css.disabled", Boolean.TRUE);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table.setHeaderVisible(true);
        table.setLinesVisible(true);

        statusColumn = new TableColumn(table, SWT.CENTER);
        statusColumn.setText("Status");
        statusColumn.setWidth(60);
        stepColumn = new TableColumn(table, SWT.LEFT);
        stepColumn.setText("Step");
        stepColumn.setWidth(300);
        durationColumn = new TableColumn(table, SWT.RIGHT);
        durationColumn.setText("Duration");
        durationColumn.setWidth(80);

        // The step column takes whatever width the status and duration columns leave.
        table.addControlListener(new ControlAdapter() {
            @Override
            public void controlResized(final ControlEvent event) {
                final int width = table.getClientArea().width - statusColumn.getWidth() - durationColumn.getWidth();
                if (width > 100) {
                    stepColumn.setWidth(width);
                }
            }
        });

        // Shared cached icons, owned by the plugin: not disposed with this panel.
        pendingIcon = PlanStepIcons.pending(getDisplay());
        runningIcon = PlanStepIcons.running(getDisplay());
        doneIcon = PlanStepIcons.done(getDisplay());
    }

    /**
     * Renders a {@code turn/plan/updated} payload (optional {@code explanation} string plus a
     * {@code plan} array of {@code {step|text, status}} objects). Returns true when the panel now
     * shows something.
     */
    boolean update(final JSONObject params) {
        final long now = System.currentTimeMillis();

        final String explanation = params.optString("explanation", null);
        final boolean hasExplanation = explanation != null && !explanation.trim().isEmpty() && !explanation.trim().equals("null");
        explanationLabel.setText(hasExplanation ? explanation.trim() : "");
        final GridData explanationData = (GridData) explanationLabel.getLayoutData();
        if (explanationData.exclude == hasExplanation) {
            explanationData.exclude = !hasExplanation;
            explanationLabel.setVisible(hasExplanation);
            layout(true, true);
        }

        final JSONArray plan = params.optJSONArray("plan");
        table.setRedraw(false);
        table.removeAll();
        boolean anyRunning = false;
        totalSteps = 0;
        remainingSteps = 0;
        if (plan != null) {
            // The agent often flips steps straight from pending to completed without ever
            // reporting inProgress, so an explicit inProgress step is active, and failing that
            // the first non-completed step is: its stopwatch runs until the next update.
            boolean anyExplicitlyRunning = false;
            int firstPendingIndex = -1;
            for (int i = 0; i < plan.size(); i++) {
                final JSONObject step = plan.optJSONObject(i);
                if (step == null) {
                    continue;
                }
                final String status = step.optString("status", "");
                anyExplicitlyRunning |= isInProgress(status);
                if (firstPendingIndex < 0 && !"completed".equals(status)) {
                    firstPendingIndex = i;
                }
            }
            for (int i = 0; i < plan.size(); i++) {
                final JSONObject step = plan.optJSONObject(i);
                if (step == null) {
                    continue;
                }
                final String text = step.optString("step", step.optString("text", ""));
                final String status = step.optString("status", "");
                totalSteps++;
                if (!"completed".equals(status)) {
                    remainingSteps++;
                }
                final boolean active = anyExplicitlyRunning ? isInProgress(status) : i == firstPendingIndex;
                final StepTiming timing = timingFor(text);
                applyStatus(timing, active, now);
                anyRunning |= timing.running;
                final TableItem item = new TableItem(table, SWT.NONE);
                item.setData(timing);
                item.setImage(0, iconFor(status));
                item.setText(1, text);
                item.setText(2, durationText(timing, now));
            }
        }
        table.setRedraw(true);
        updateSectionVisibility();
        if (anyRunning) {
            scheduleTick();
        }
        return table.getItemCount() > 0 || hasExplanation;
    }

    // ------------------------------------------------------------------
    // Plan document (streamed as a "plan" thread item in collaboration plan mode)
    // ------------------------------------------------------------------

    /** Whether a plan document is currently shown. */
    boolean hasDocument() {
        return documentMarkdown.length() > 0;
    }

    /** Whether the panel shows anything at all (steps, explanation or document). */
    boolean hasContent() {
        return table.getItemCount() > 0 || explanationLabel.getVisible() || hasDocument();
    }

    /** Drops the previous plan document (a new plan item started). */
    void clearDocument() {
        if (documentMarkdown.length() == 0) {
            return;
        }
        documentMarkdown.setLength(0);
        documentTruncated = false;
        renderDocument(false);
    }

    /**
     * Appends streamed plan markdown; renders at most every {@value #DOCUMENT_RENDER_THROTTLE_MS}
     * ms.
     */
    void appendDocumentDelta(final String delta) {
        if (delta == null || delta.isEmpty()) {
            return;
        }
        if (documentTruncated) { return; }
        appendDocumentPreview(delta);
        scheduleDocumentRender();
    }

    /** Replaces the document with the final, authoritative plan text and renders it now. */
    void setDocumentText(final String markdown) {
        documentMarkdown.setLength(0);
        documentTruncated = false;
        if (markdown != null) { appendDocumentPreview(markdown); }
        documentRenderPending = false;
        renderDocument(false);
    }

    private void appendDocumentPreview(final String delta) {
        final int room = ChatBubble.MAX_PREVIEW_CHARS - documentMarkdown.length();
        documentMarkdown.append(delta, 0, Math.min(room, delta.length()));
        documentTruncated = delta.length() > room;
    }

    private void scheduleDocumentRender() {
        if (documentRenderPending) {
            return;
        }
        documentRenderPending = true;
        getDisplay().timerExec(DOCUMENT_RENDER_THROTTLE_MS, new Runnable() {
            @Override
            public void run() {
                if (!documentRenderPending) {
                    return;
                }
                documentRenderPending = false;
                if (!isDisposed()) {
                    renderDocument(true);
                }
            }
        });
    }

    /**
     * Re-renders the whole markdown into the styled viewer (streamed deltas can split a markdown
     * construct, so incremental styling is not possible). While streaming the viewer follows the
     * appended text; the final render leaves the scroll position at the top.
     */
    private void renderDocument(final boolean followTail) {
        final String markdown = documentMarkdown.toString();
        if (ChatBubble.needsPlainPreview(markdown)) {
            documentText.setText(markdown + (documentTruncated ? "\n[Plan preview truncated]" : ""));
            if (followTail) { documentText.setTopIndex(Math.max(0, documentText.getLineCount() - 1)); }
            updateSectionVisibility();
            return;
        }
        final MarkdownText parsed = MarkdownText.parse(markdown);
        documentText.setText(parsed.displayText());
        final List<MarkdownText.Run> runs = parsed.runs();
        if (!runs.isEmpty()) {
            final StyleRange[] ranges = new StyleRange[runs.size()];
            for (int i = 0; i < runs.size(); i++) {
                ranges[i] = toStyleRange(runs.get(i));
            }
            documentText.setStyleRanges(ranges);
        }
        if (followTail) {
            documentText.setTopIndex(Math.max(0, documentText.getLineCount() - 1));
        }
        updateSectionVisibility();
    }

    /** Same style mapping as ChatBubble, on the panel's own fonts and system colors. */
    private StyleRange toStyleRange(final MarkdownText.Run run) {
        final StyleRange range = new StyleRange();
        range.start = run.start();
        range.length = run.length();
        final int style = run.style();
        if ((style & MarkdownText.LINK) != 0) {
            range.underline = true;
            range.underlineStyle = SWT.UNDERLINE_LINK;
            range.data = run.url();
        }
        if ((style & MarkdownText.STRIKE) != 0) {
            range.strikeout = true;
        }
        if ((style & (MarkdownText.CODE | MarkdownText.CODE_BLOCK)) != 0) {
            range.font = fonts.code();
        } else if (run.headerLevel() > 0) {
            range.font = fonts.header(run.headerLevel());
        } else {
            final boolean bold = (style & MarkdownText.BOLD) != 0;
            final boolean italic = (style & MarkdownText.ITALIC) != 0;
            if (bold && italic) {
                range.font = fonts.boldItalic();
            } else if (bold) {
                range.font = fonts.bold();
            } else if (italic) {
                range.font = fonts.italic();
            }
        }
        return range;
    }

    /** URL of the link under the given widget coordinates, or null. */
    private String linkAt(final int x, final int y) {
        final int offset = documentText.getOffsetAtPoint(new Point(x, y));
        if (offset < 0 || offset >= documentText.getCharCount()) {
            return null;
        }
        final StyleRange range = documentText.getStyleRangeAtOffset(offset);
        if (range != null && range.data instanceof String) {
            return (String) range.data;
        }
        return null;
    }

    /**
     * The document is shown when present; the (empty) table keeps the empty-state look when nothing
     * at all has arrived, and yields its space to the document otherwise.
     */
    private void updateSectionVisibility() {
        final boolean hasDocument = documentMarkdown.length() > 0;
        final boolean showTable = table.getItemCount() > 0;
        boolean changed = setSectionVisible(documentText, hasDocument);
        changed |= setSectionVisible(table, showTable);
        if (changed) {
            layout(true, true);
        }
    }

    private static boolean setSectionVisible(final Control control, final boolean visible) {
        final GridData data = (GridData) control.getLayoutData();
        if (data.exclude != visible) {
            return false;
        }
        data.exclude = !visible;
        control.setVisible(visible);
        return true;
    }

    /** Stops the clock of any still-running step (the turn ended); the shown durations stay. */
    void freeze() {
        final long now = System.currentTimeMillis();
        for (final StepTiming timing : timings.values()) {
            if (timing.running) {
                timing.frozenMillis += now - timing.startMillis;
                timing.running = false;
            }
        }
        for (final TableItem item : table.getItems()) {
            final StepTiming timing = (StepTiming) item.getData();
            if (timing != null) {
                item.setText(2, durationText(timing, now));
            }
        }
    }

    /**
     * Number of steps of the current plan left to carry out: the not-yet-completed steps, or the
     * full plan size when the agent marked everything completed while planning. 0 without a plan.
     */
    int stepsToCarryOut() {
        return remainingSteps > 0 ? remainingSteps : totalSteps;
    }

    private StepTiming timingFor(final String text) {
        StepTiming timing = timings.get(text);
        if (timing == null) {
            timing = new StepTiming();
            timings.put(text, timing);
        }
        return timing;
    }

    private static boolean isInProgress(final String status) {
        return "inProgress".equals(status) || "in_progress".equals(status);
    }

    /** Starts or stops the step's stopwatch when it becomes or stops being the active step. */
    private static void applyStatus(final StepTiming timing, final boolean running, final long now) {
        if (running && !timing.running) {
            timing.startMillis = now;
            timing.running = true;
        } else if (!running && timing.running) {
            timing.frozenMillis += now - timing.startMillis;
            timing.running = false;
        }
    }

    private Image iconFor(final String status) {
        if ("completed".equals(status)) {
            return doneIcon;
        }
        if (isInProgress(status)) {
            return runningIcon;
        }
        return pendingIcon;
    }

    /** Empty for a step that never ran; "m:ss" (or "h:mm:ss") otherwise. */
    private static String durationText(final StepTiming timing, final long now) {
        if (!timing.running && timing.frozenMillis <= 0L) {
            return "";
        }
        return formatDuration(timing.elapsed(now));
    }

    private static String formatDuration(final long millis) {
        final long seconds = millis / 1000L;
        final long hours = seconds / 3600L;
        final long minutes = (seconds % 3600L) / 60L;
        final long rest = seconds % 60L;
        if (hours > 0) {
            return hours + ":" + pad(minutes) + ":" + pad(rest);
        }
        return minutes + ":" + pad(rest);
    }

    private static String pad(final long value) {
        return value < 10 ? "0" + value : Long.toString(value);
    }

    // ------------------------------------------------------------------
    // One-second ticker for the running step's duration
    // ------------------------------------------------------------------

    /** Re-arms the one-second timer; it keeps re-arming itself while a step is running. */
    private void scheduleTick() {
        if (tickScheduled) {
            return;
        }
        tickScheduled = true;
        getDisplay().timerExec(1000, new Runnable() {
            @Override
            public void run() {
                tickScheduled = false;
                if (isDisposed()) {
                    return;
                }
                if (refreshRunningDurations()) {
                    scheduleTick();
                }
            }
        });
    }

    /** Updates the duration cell of running steps; returns true while at least one is running. */
    private boolean refreshRunningDurations() {
        final long now = System.currentTimeMillis();
        boolean anyRunning = false;
        for (final TableItem item : table.getItems()) {
            final StepTiming timing = (StepTiming) item.getData();
            if (timing != null && timing.running) {
                item.setText(2, formatDuration(timing.elapsed(now)));
                anyRunning = true;
            }
        }
        return anyRunning;
    }
}
