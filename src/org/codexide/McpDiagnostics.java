package org.codexide;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import org.codexide.codex.model.McpServerStartupStatus;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

/** Formats a status report from explicit protocol fields, excluding raw errors and config. */
final class McpDiagnostics {
    private McpDiagnostics() { }

    static String report(final Function<String, JSONObject> page, final Map<String, String> startup) {
        final StringBuilder report = new StringBuilder();
        final var remaining = new java.util.TreeMap<>(startup);
        final var seenCursors = new HashSet<String>();
        String cursor = null;
        do {
            final JSONObject response = page.apply(cursor);
            final JSONArray servers = response.optJSONArray("data");
            if (servers == null) { throw new IllegalStateException("MCP status response has no server list"); }
            for (int i = 0; i < servers.size(); i++) {
                final JSONObject server = servers.optJSONObject(i);
                if (server == null) { continue; }
                final String name = server.optString("name", "");
                if (name.isBlank()) { continue; }
                final String startupState = startup.get(name);
                remaining.remove(name);
                report.append(label(name)).append('\n');
                final String environment = server.optString("environmentId", "");
                if (!environment.isBlank() && !"null".equals(environment)) {
                    report.append("Environment: ").append(label(environment)).append('\n');
                }
                final String status = server.optString("runtimeStatus", "");
                report.append("Connection: ").append(switch (status) {
                    case "connected" -> "Connected";
                    case "starting" -> "Starting";
                    case "notStarted" -> "Not started";
                    case "authenticationRequired" -> "Authentication required";
                    case "failed" -> "Failed";
                    case "cancelled" -> "Cancelled";
                    case "disabled" -> "Disabled";
                    default -> "Not reported";
                }).append('\n');
                report.append("Authorization: ").append(switch (server.optString("authStatus", "")) {
                    case "oAuth", "oauth" -> "OAuth";
                    case "bearerToken" -> "Bearer token configured";
                    case "notLoggedIn" -> "Sign-in required";
                    case "unsupported" -> "Authentication status unavailable";
                    default -> "Unknown";
                }).append('\n');
                if (startupState != null) { report.append("Last startup: ").append(startupState).append('\n'); }
                final String error = server.optString("toolsError", "");
                final JSONObject tools = server.optJSONObject("tools");
                if (!error.isBlank() && !"null".equals(error)) {
                    report.append("Tool discovery: ").append(errorCategory(error)).append('\n');
                } else if (tools == null || tools.keySet().isEmpty()) {
                    report.append("No tools reported.\n");
                } else {
                    report.append("Tools:\n");
                    tools.keySet().stream().sorted().forEach(tool -> report.append("  ").append(label(tool)).append('\n'));
                }
                report.append('\n');
            }
            cursor = response.optString("nextCursor", "");
            if (cursor.isBlank() || "null".equals(cursor)) { break; }
            if (!seenCursors.add(cursor) || seenCursors.size() >= 20) {
                report.append("The server list is incomplete. Refresh to try again.\n");
                break;
            }
        } while (true);
        remaining.forEach((name, state) -> report.append(label(name))
                .append("\nLast startup: ").append(state).append("\nTool inventory unavailable.\n\n"));
        return report.isEmpty() ? "Codex reported no MCP servers." : report.toString().stripTrailing();
    }

    static String startupStatus(final McpServerStartupStatus status) {
        return switch (status.state()) {
            case READY -> "Ready";
            case STARTING -> "Starting";
            case CANCELLED -> "Cancelled";
            case UNKNOWN -> "Unknown";
            case FAILED -> "reauthenticationRequired".equals(status.failureReason())
                    ? "Failed — sign-in required" : "Failed — " + errorCategory(status.error());
        };
    }

    private static String errorCategory(final String error) {
        final String message = error == null ? "" : error.toLowerCase(Locale.ROOT);
        if (message.contains("unauthorized") || message.contains("401") || message.contains("authentication")) {
            return "Authentication failed";
        }
        if (message.contains("forbidden") || message.contains("403")) { return "Access denied"; }
        if (message.contains("timeout") || message.contains("timed out")) { return "Timed out"; }
        if (message.contains("connection refused")) { return "Connection refused"; }
        if (message.contains("certificate") || message.contains("tls")) { return "TLS error"; }
        return "Server or tool discovery error";
    }

    private static String label(final String value) {
        return value.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ");
    }
}
