package org.codexide;

import org.codexide.json.JSONObject;

/**
 * One user-defined prompt of the editor "Codex" context menu: a display name
 * (the menu label) and the prompt text sent to Codex, followed by the usual
 * file/selection context block. The table of custom prompts is edited in the
 * "Codex &gt; Custom prompts" preference page and persisted as JSON in the
 * plugin preference store (see {@link CustomPromptStore}).
 *
 * <p>
 * When {@link #topLevel()} is set, the prompt is shown directly in the editor
 * context menu (carrying the Codex chat-bubble icon) instead of inside the
 * "Codex" submenu; see {@link EditorCodexMenu}.
 *
 * <p>
 * The optional {@link #mode()} (sandbox preset), {@link #model()} (model id),
 * {@link #effort()} (reasoning effort) and {@link #approval()} (approval policy)
 * override the defaults the conversation is started with; a null/blank value means
 * "use the default". {@link #autoExecute()} controls whether the composed prompt is
 * sent immediately or left editable in the new conversation (see
 * {@link EditorCodexHandler}).
 */
public final class CustomPrompt {

    /**
     * Sentinel {@link #mode()} value selecting plan mode: the conversation starts
     * read-only and its first turn runs as a plan-mode turn (see
     * {@link EditorCodexHandler}). Not a {@code ThreadStartParams.SANDBOX_*} value.
     */
    public static final String MODE_PLAN = "plan";

    private String name;
    private String prompt;
    private boolean topLevel;
    /** Whether selecting this prompt immediately starts its first turn. */
    private boolean autoExecute;
    /** Sandbox preset (a {@code ThreadStartParams.SANDBOX_*} wire value), or null for the default. */
    private String mode;
    /** Model id, or null/blank for the default. */
    private String model;
    /** Reasoning effort ({@code ReasoningEffort} wire value), or null for the model's default. */
    private String effort;
    /** Approval policy ({@code ApprovalPolicy} wire value), or null for the default. */
    private String approval;

    public CustomPrompt(final String name, final String prompt) {
        this(name, prompt, false);
    }

    public CustomPrompt(final String name, final String prompt, final boolean topLevel) {
        this.name = name == null ? "" : name;
        this.prompt = prompt == null ? "" : prompt;
        this.topLevel = topLevel;
        this.autoExecute = true;
    }

    public String name() {
        return name;
    }

    public void name(final String value) {
        name = value == null ? "" : value;
    }

    public String prompt() {
        return prompt;
    }

    public void prompt(final String value) {
        prompt = value == null ? "" : value;
    }

    /** Whether to show this prompt directly in the context menu (not in the "Codex" submenu). */
    public boolean topLevel() {
        return topLevel;
    }

    public void topLevel(final boolean value) {
        topLevel = value;
    }

    /** Whether selecting this prompt immediately sends it to Codex. */
    public boolean autoExecute() {
        return autoExecute;
    }

    public void autoExecute(final boolean value) {
        autoExecute = value;
    }

    /** Sandbox preset for this prompt (a {@code ThreadStartParams.SANDBOX_*} value), or null. */
    public String mode() {
        return mode;
    }

    public void mode(final String value) {
        mode = blankToNull(value);
    }

    /** Model id for this prompt, or null for the default. */
    public String model() {
        return model;
    }

    public void model(final String value) {
        model = blankToNull(value);
    }

    /** Reasoning effort for this prompt (a {@code ReasoningEffort} wire value), or null. */
    public String effort() {
        return effort;
    }

    public void effort(final String value) {
        effort = blankToNull(value);
    }

    /** Approval policy for this prompt (an {@code ApprovalPolicy} wire value), or null. */
    public String approval() {
        return approval;
    }

    public void approval(final String value) {
        approval = blankToNull(value);
    }

    private static String blankToNull(final String value) {
        if (value == null) {
            return null;
        }
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    // ------------------------------------------------------------------
    // JSON round-trip (preference store persistence)
    // ------------------------------------------------------------------

    public JSONObject toJson() {
        final JSONObject json = new JSONObject();
        json.put("name", name);
        json.put("prompt", prompt);
        json.put("topLevel", topLevel);
        json.put("autoExecute", autoExecute);
        json.putOpt("mode", mode);
        json.putOpt("model", model);
        json.putOpt("effort", effort);
        json.putOpt("approval", approval);
        return json;
    }

    /** Returns null for entries without a usable name. */
    public static CustomPrompt fromJson(final JSONObject json) {
        if (json == null) {
            return null;
        }
        final String name = json.optString("name", "").trim();
        if (name.isEmpty()) {
            return null;
        }
        final CustomPrompt prompt = new CustomPrompt(name, json.optString("prompt", ""),
                json.optBoolean("topLevel", false));
        prompt.autoExecute(json.optBoolean("autoExecute", true));
        prompt.mode(json.optString("mode", null));
        prompt.model(json.optString("model", null));
        prompt.effort(json.optString("effort", null));
        prompt.approval(json.optString("approval", null));
        return prompt;
    }
}
