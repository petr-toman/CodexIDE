package org.codexide;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.event.CodexEventListener;
import org.codexide.codex.model.ThreadItem;
import org.codexide.codex.model.ThreadStartParams;
import org.codexide.codex.model.Turn;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.WorkspaceJob;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;

/**
 * Runs one marker-producing Codex analysis: opens a conversation tab that
 * sends the analysis prompt, listens to that thread's notifications, and when
 * the turn completes parses the agent's JSON verdict into problem markers
 * ({@link CodexPlugin#MARKER_TYPE}) shown in the Problems view.
 *
 * <p>Two analyses are offered: {@link #analyzeCode} (bugs, code smells,
 * performance, security, improvements) and {@link #findNullPointerRisks}
 * (possible NullPointerExceptions). Both constrain the reply with a JSON
 * schema ({@code TurnStartParams.outputSchema}), so the final message is
 * guaranteed to be one parseable object:
 * {@code {"summary":"","problems":[{"line":12,"severity":"error","category":"bug","message":""}]}}.
 */
public final class CodeAnalysisReporter implements CodexEventListener {

    private static final Pattern FENCED_JSON =
            Pattern.compile("```(?:json)?\\s*(\\{.*?\\})\\s*```", Pattern.DOTALL);

    private final CodexHarnessClient client;
    private final String threadId;
    private final IFile file;
    private volatile String lastAgentText;

    private CodeAnalysisReporter(final CodexHarnessClient client, final String threadId, final IFile file) {
        this.client = client;
        this.threadId = threadId;
        this.file = file;
    }

    // ------------------------------------------------------------------
    // Entry points (UI thread). startLine/endLine are 1-based inclusive;
    // pass -1 to analyse the whole file.
    // ------------------------------------------------------------------

    /** "Code analysis by Codex": bugs, code smells, performance, security, improvements. */
    public static void analyzeCode(final IFile file, final int startLine, final int endLine) {
        final StringBuilder prompt = new StringBuilder();
        prompt.append("Analyze the file ").append(fileReference(file));
        appendLineScope(prompt, startLine, endLine);
        prompt.append(" and detect:\n")
                .append("- bugs (logic errors, poorly handled edge cases, resource leaks, concurrency issues);\n")
                .append("- code smells (poor design, duplication, unnecessary complexity);\n")
                .append("- performance problems;\n")
                .append("- security problems;\n")
                .append("- possible improvements.\n\n")
                .append(jsonContract());
        appendLineRestriction(prompt, startLine, endLine);
        start(file, "Codex analysis : " + file.getName(), prompt.toString());
    }

    /** "Find possible NullPointerExceptions". */
    public static void findNullPointerRisks(final IFile file, final int startLine, final int endLine) {
        final StringBuilder prompt = new StringBuilder();
        prompt.append("Analyze the file ").append(fileReference(file));
        appendLineScope(prompt, startLine, endLine);
        prompt.append(" and specifically look for possible NullPointerExceptions: ")
                .append("dereferences of potentially null values, method returns that may be null, ")
                .append("poorly handled Map.get/Optional results, auto-unboxing, uninitialized fields. ")
                .append("Use the \"npe\" category for each problem.\n\n")
                .append(jsonContract());
        appendLineRestriction(prompt, startLine, endLine);
        start(file, "Possible NPEs : " + file.getName(), prompt.toString());
    }

    private static String fileReference(final IFile file) {
        return "\"" + file.getFullPath().toString() + "\" (path: "
                + file.getLocation().toOSString() + ")";
    }

    private static void appendLineScope(final StringBuilder prompt, final int startLine, final int endLine) {
        if (startLine > 0) {
            prompt.append(", focusing on lines ").append(startLine)
                    .append(" to ").append(endLine).append(",");
        }
    }

    private static void appendLineRestriction(final StringBuilder prompt, final int startLine, final int endLine) {
        if (startLine > 0) {
            prompt.append(" Only report problems located between lines ")
                    .append(startLine).append(" and ").append(endLine).append(".");
        }
    }

    private static String jsonContract() {
        return "Your final reply is automatically constrained to a JSON object with a \"summary\" "
                + "string (one short paragraph describing what you found) and a \"problems\" array. "
                + "Each problem has \"line\" (integer), \"severity\" (error | warning | info), "
                + "\"category\" (bug | codeSmell | performance | security | improvement | npe) and "
                + "\"message\" (short description in English). "
                + "If there are no problems, return an empty \"problems\" array.";
    }

    /**
     * JSON schema applied to the analysis turn ({@code TurnStartParams.outputSchema}): the final
     * agent message is guaranteed to be one object matching it, so the marker parsing cannot fall
     * over free-form prose.
     */
    private static JSONObject outputSchema() {
        final JSONObject problem = new JSONObject();
        problem.put("type", "object");
        problem.put("additionalProperties", false);
        problem.put("required", strings("line", "severity", "category", "message"));
        final JSONObject problemProperties = new JSONObject();
        problemProperties.put("line", new JSONObject().put("type", "integer")
                .put("description", "1-based line number of the problem in the analyzed file"));
        problemProperties.put("severity", new JSONObject().put("type", "string")
                .put("enum", strings("error", "warning", "info")));
        problemProperties.put("category", new JSONObject().put("type", "string")
                .put("enum", strings("bug", "codeSmell", "performance", "security", "improvement", "npe")));
        problemProperties.put("message", new JSONObject().put("type", "string")
                .put("description", "Short description of the problem, in English"));
        problem.put("properties", problemProperties);

        final JSONObject schema = new JSONObject();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        schema.put("required", strings("summary", "problems"));
        final JSONObject properties = new JSONObject();
        properties.put("summary", new JSONObject().put("type", "string")
                .put("description", "One short paragraph summarizing the analysis"));
        properties.put("problems", new JSONObject().put("type", "array").put("items", problem));
        schema.put("properties", properties);
        return schema;
    }

    private static JSONArray strings(final String... values) {
        final JSONArray array = new JSONArray();
        for (final String value : values) {
            array.add(value);
        }
        return array;
    }

    /** Opens the conversation tab and hooks this reporter on the new thread. */
    private static void start(final IFile file, final String title, final String prompt) {
        final ThreadStartParams params =
                new ThreadStartParams().sandbox(ThreadStartParams.SANDBOX_READ_ONLY);
        final String workspace = EclipseIDEContext.workspacePath();
        if (workspace != null) {
            params.cwd(workspace);
        } else if (file.getProject() != null && file.getProject().getLocation() != null) {
            params.cwd(file.getProject().getLocation().toOSString());
        }
        final String fullPrompt = prompt + "\n\n" + EclipseIDEContext.describe(true);
        final var shell = org.eclipse.swt.widgets.Display.getCurrent().getActiveShell();
        if (shell == null || !ContextPreviewDialog.confirm(shell, fullPrompt, "Analyze")) { return; }
        ConversationViews.openNewWithPrompt(title, params, fullPrompt, outputSchema(), new Consumer<String>() {
            @Override
            public void accept(final String threadId) {
                // Runs on the session executor after thread/start, before the prompt is sent.
                final CodexHarnessClient client = CodexPlugin.getDefault().session().client();
                if (client != null) {
                    client.addListener(new CodeAnalysisReporter(client, threadId, file));
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // CodexEventListener (transport reader thread)
    // ------------------------------------------------------------------

    private boolean isOurs(final JSONObject params) {
        final String eventThread = params == null ? null : params.optString("threadId", null);
        return threadId.equals(eventThread);
    }

    @Override
    public void onItemCompleted(final ThreadItem item, final JSONObject params) {
        if (!isOurs(params) || item == null || !item.isType("agentMessage")) {
            return;
        }
        if (item.text() != null) {
            lastAgentText = item.text();
        }
    }

    @Override
    public void onTurnCompleted(final Turn turn, final JSONObject params) {
        if (!isOurs(params)) {
            return;
        }
        client.removeListener(this);
        reportMarkers(lastAgentText);
    }

    // ------------------------------------------------------------------
    // Parsing + markers
    // ------------------------------------------------------------------

    private void reportMarkers(final String agentText) {
        final JSONObject verdict = extractVerdict(agentText);
        final JSONArray problems = verdict == null ? null : verdict.optJSONArray("problems");
        if (problems == null) {
            notifyChat("⚠ Analysis response could not be used: no \"problems\" JSON found. "
                    + "No marker created.");
            return;
        }
        final List<Problem> parsed = new ArrayList<Problem>();
        for (int i = 0; i < problems.size(); i++) {
            final JSONObject entry = problems.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            final Problem problem = new Problem();
            problem.line = Math.max(1, entry.optInt("line", 1));
            problem.severity = toMarkerSeverity(entry.optString("severity", "warning"));
            problem.message = markerMessage(entry.optString("category", null),
                    entry.optString("message", "(no description)"));
            parsed.add(problem);
        }
        final IFile target = file;
        new WorkspaceJob("Codex: analysis markers for " + target.getName()) {
            @Override
            public IStatus runInWorkspace(final IProgressMonitor monitor) throws CoreException {
                if (!target.exists()) {
                    return Status.OK_STATUS;
                }
                target.deleteMarkers(CodexPlugin.MARKER_TYPE, false, IResource.DEPTH_ZERO);
                for (final Problem problem : parsed) {
                    final IMarker marker = target.createMarker(CodexPlugin.MARKER_TYPE);
                    marker.setAttribute(IMarker.LINE_NUMBER, problem.line);
                    marker.setAttribute(IMarker.SEVERITY, problem.severity);
                    marker.setAttribute(IMarker.MESSAGE, problem.message);
                }
                return Status.OK_STATUS;
            }
        }.schedule();
    }

    private static String markerMessage(final String category, final String message) {
        final String label = categoryLabel(category);
        return label == null ? "[Codex] " + message : "[Codex][" + label + "] " + message;
    }

    private static String categoryLabel(final String category) {
        if (category == null || category.isEmpty()) {
            return null;
        }
        if ("bug".equalsIgnoreCase(category)) {
            return "Bug";
        }
        if ("codeSmell".equalsIgnoreCase(category)) {
            return "Code smell";
        }
        if ("performance".equalsIgnoreCase(category)) {
            return "Performance";
        }
        if ("security".equalsIgnoreCase(category)) {
            return "Security";
        }
        if ("improvement".equalsIgnoreCase(category)) {
            return "Improvement";
        }
        if ("npe".equalsIgnoreCase(category)) {
            return "Possible NPE";
        }
        return category;
    }

    private void notifyChat(final String message) {
        final CodexUiSession session = CodexPlugin.getDefault() == null
                ? null : CodexPlugin.getDefault().session();
        final ChatPeer chat = session == null ? null : session.chatFor(threadId);
        if (chat != null) {
            chat.postInfo(message);
        } else {
            CodexPlugin.log(IStatus.INFO, message, null);
        }
    }

    /**
     * Pulls the {@code problems} array out of the agent's reply. Convenience
     * over {@link #extractVerdict}.
     */
    static JSONArray extractProblems(final String agentText) {
        final JSONObject verdict = extractVerdict(agentText);
        return verdict == null ? null : verdict.optJSONArray("problems");
    }

    /**
     * Pulls the verdict object ({@code summary} + {@code problems}) out of the
     * agent's reply. With {@code outputSchema} the whole reply is that raw JSON
     * object; the fenced-block form is kept as a fallback for older histories.
     */
    static JSONObject extractVerdict(final String agentText) {
        if (agentText == null || agentText.isEmpty()) {
            return null;
        }
        final Matcher matcher = FENCED_JSON.matcher(agentText);
        String lastFenced = null;
        while (matcher.find()) {
            lastFenced = matcher.group(1);
        }
        JSONObject verdict = verdictOf(lastFenced);
        if (verdict != null) {
            return verdict;
        }
        final int open = agentText.indexOf('{');
        final int close = agentText.lastIndexOf('}');
        if (open >= 0 && close > open) {
            verdict = verdictOf(agentText.substring(open, close + 1));
        }
        return verdict;
    }

    /**
     * Converts the machine-readable analysis verdict into the text shown in an agent bubble.
     * Non-verdict messages are returned unchanged. This is also applied when history is reopened,
     * so persisted structured replies remain readable.
     */
    static String humanReadableReply(final String agentText) {
        final JSONObject verdict = exactVerdict(agentText);
        if (verdict == null) {
            return agentText;
        }
        final String summary = verdict.optString("summary", null);
        return summary == null || summary.trim().isEmpty() ? "Analysis complete." : summary;
    }

    /** True for the summary/problems schema used by the code-analysis actions. */
    static boolean isVerdictSchema(final JSONObject schema) {
        if (schema == null) {
            return false;
        }
        final JSONObject properties = schema.optJSONObject("properties");
        return properties != null && properties.optJSONObject("summary") != null
                && properties.optJSONObject("problems") != null;
    }

    private static JSONObject exactVerdict(final String agentText) {
        if (agentText == null) {
            return null;
        }
        final String trimmed = agentText.trim();
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return null;
        }
        final JSONObject verdict = verdictOf(trimmed);
        return verdict != null && verdict.has("summary") ? verdict : null;
    }

    private static JSONObject verdictOf(final String json) {
        if (json == null) {
            return null;
        }
        try {
            final JSONObject object = new JSONObject(json);
            return object.optJSONArray("problems") == null ? null : object;
        } catch (final Exception ex) {
            return null;
        }
    }

    private static int toMarkerSeverity(final String severity) {
        if ("error".equalsIgnoreCase(severity)) {
            return IMarker.SEVERITY_ERROR;
        }
        if ("info".equalsIgnoreCase(severity)) {
            return IMarker.SEVERITY_INFO;
        }
        return IMarker.SEVERITY_WARNING;
    }

    private static final class Problem {
        int line;
        int severity;
        String message;
    }
}
