package org.codexide;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;
import org.eclipse.jface.preference.IPreferenceStore;

/**
 * Persistence of the {@link CustomPrompt} table in the plugin preference store,
 * as one JSON array under {@link #KEY}. The default value pre-fills the table
 * with the prompts that used to be hardcoded in the editor context menu
 * (explain, duplicates, refactor, optimize, simplify, modernize,
 * loops&nbsp;&harr;&nbsp;streams, javadoc, tests), so "Restore Defaults" on the
 * preference page brings them back.
 */
public final class CustomPromptStore {

    /** Preference key holding the JSON array of custom prompts. */
    public static final String KEY = "customPrompts";

    private static final Logger LOGGER = Logger.getLogger(CustomPromptStore.class.getName());

    private CustomPromptStore() {
        // Static helpers only.
    }

    // ------------------------------------------------------------------
    // Load / save
    // ------------------------------------------------------------------

    /** The current table (never null); the built-in defaults when unset or unreadable. */
    public static List<CustomPrompt> load() {
        final IPreferenceStore store = store();
        return parse(store.getString(KEY));
    }

    /** The prompt named {@code name}, or null if the table has no such entry. */
    public static CustomPrompt findByName(final String name) {
        if (name == null) {
            return null;
        }
        for (final CustomPrompt prompt : load()) {
            if (name.equals(prompt.name())) {
                return prompt;
            }
        }
        return null;
    }

    public static void save(final List<CustomPrompt> prompts) {
        final JSONArray array = new JSONArray();
        for (final CustomPrompt prompt : prompts) {
            array.add(prompt.toJson());
        }
        store().setValue(KEY, array.toString());
    }

    /** The built-in table (the prompts formerly hardcoded in the editor menu). */
    public static List<CustomPrompt> defaults() {
        return parse(defaultJson());
    }

    private static IPreferenceStore store() {
        final IPreferenceStore store = CodexPlugin.getDefault().getPreferenceStore();
        store.setDefault(KEY, defaultJson());
        return store;
    }

    private static List<CustomPrompt> parse(final String json) {
        final List<CustomPrompt> prompts = new ArrayList<CustomPrompt>();
        if (json == null || json.isEmpty()) {
            return prompts;
        }
        try {
            final JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.size(); i++) {
                final CustomPrompt prompt = CustomPrompt.fromJson(array.optJSONObject(i));
                if (prompt != null) {
                    prompts.add(prompt);
                }
            }
        } catch (final Exception ex) {
            LOGGER.log(Level.WARNING, "Unreadable custom prompts preference; using defaults", ex);
            return defaults();
        }
        return prompts;
    }

    // ------------------------------------------------------------------
    // Default table
    // ------------------------------------------------------------------

    private static String defaultJson() {
        final JSONArray array = new JSONArray();
        array.add(entry("Explain Code",
                "Explain the code below: its role, how it works step by step, "
                + "the concepts used and points needing attention."));
        array.add(entry("Detect Duplicate Code",
                "Look for duplicated code: first within the code below, then between this code and "
                + "the rest of the project. For each duplication found, indicate the locations "
                + "(files and lines) and propose a way to factor it out. Respond in English."));
        array.add(entry("Refactor Code",
                "Refactor the code below to improve its structure and readability "
                + "(better class/method/variable names, method extraction, splitting up "
                + "methods that are too long) without changing behavior. Modify the file directly, "
                + "then summarize the changes made."));
        array.add(entry("Optimize Code",
                "Optimize the performance of the code below (algorithms, data structures, "
                + "unnecessary allocations, I/O) without changing behavior. Modify the file directly, "
                + "then explain each optimization and its expected impact."));
        array.add(entry("Simplify Code",
                "Simplify the code below: reduce complexity, remove dead code and unnecessary "
                + "indirection, clarify conditions, without changing behavior. "
                + "Modify the file directly, then summarize the simplifications."));
        array.add(entry("Modernize Code (Recent Java)",
                "Modernize the code below using recent Java features where they "
                + "improve the code: try-with-resources, switch expressions, records, var, text blocks, "
                + "Optional, the java.time API, Streams where relevant. Do not change behavior. "
                + "Modify the file directly, then summarize the changes."));
        array.add(entry("Convert Loops ↔ Streams",
                "In the code below, convert loops to Streams where it improves "
                + "readability, and conversely replace Stream chains that have become "
                + "unreadable or inefficient with loops. Do not change behavior. Modify the "
                + "file directly, then justify each conversion."));
        array.add(entry("Generate JavaDoc",
                "Generate JavaDoc (in English) for the elements of the code below that lack it, "
                + "and improve the existing JavaDoc: description, @param, @return, @throws. "
                + "Insert it directly into the file without modifying the code itself."));
        array.add(entry("Generate Unit Tests",
                "Generate JUnit unit tests for the code below: nominal cases, edge cases and "
                + "error cases. Identify the project's test framework and test source folder "
                + "(create it if needed) and create the test class in the right place, then summarize the cases covered."));
        return array.toString();
    }

    private static JSONObject entry(final String name, final String prompt) {
        return new CustomPrompt(name, prompt).toJson();
    }
}
