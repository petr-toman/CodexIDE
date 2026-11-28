package org.codexide;

/** Presentation only. Indices and wire permissions remain compatible with saved conversations. */
final class ChatModeHelp {
    static final int PLAN = 3;
    static final String[] LABELS = { "Chat", "Code", "Agent (Full Access)", "Plan" };
    static final String[] DESCRIPTIONS = {
        "Ask questions, explain code and explore files. Local commands start in a read-only sandbox.",
        "Edit project files, run commands and tests, and work through a task inside the workspace sandbox.",
        "Work through a task with access outside the project and no local Codex sandbox. Your operating-system permissions still apply.",
        "Explore the task and propose an implementation plan. Local commands run read-only; the agent is instructed not to change files or call state-changing MCP tools."
    };
    static final String BOUNDARY = "Ask / Auto controls approval separately. MCP tools have their own permissions; a local read-only sandbox does not enforce read-only access to SAP or other external systems.";
    static String shortHint(final int mode) {
        return switch (mode) {
            case 0 -> "Ask or explore · local read-only sandbox";
            case 2 -> "Agent · full local access, including outside the project";
            case 3 -> "Explore and plan · local read-only sandbox";
            default -> "Edit project files, run commands and tests";
        };
    }
    private ChatModeHelp() { }
}
