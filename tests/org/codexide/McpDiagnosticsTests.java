package org.codexide;

import java.util.Map;

import org.codexide.codex.model.McpServerStartupStatus;
import org.codexide.json.JSONArray;
import org.codexide.json.JSONObject;

public final class McpDiagnosticsTests {
    public static void main(final String[] args) throws Exception {
        try (var server = new RecoveryTests.Server()) {
            server.client.start();
            server.held.add("mcpServerStatus/list");
            final var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
            try {
                final var pending = worker.submit(() -> McpDiagnostics.report(
                        cursor -> server.client.mcp().statusList("toolsAndAuthOnly", cursor, 50, "thread-a"),
                        Map.of("offline", McpDiagnostics.startupStatus(McpServerStartupStatus.fromJson(
                                new JSONObject("{\"status\":\"failed\",\"failureReason\":\"reauthenticationRequired\",\"error\":\"private-token\"}"))))));
                final JSONObject first = server.waitFor("mcpServerStatus/list");
                final JSONObject params = first.optJSONObject("params");
                RegressionTests.require("thread-a".equals(params.optString("threadId", "")), "query uses the active conversation");
                RegressionTests.require("toolsAndAuthOnly".equals(params.optString("detail", "")), "queries only inventory and auth");
                final var connected = new JSONObject()
                        .put("name", "local").put("runtimeStatus", "connected").put("authStatus", "bearerToken")
                        .put("tools", new JSONObject().put("list_files", new JSONObject().put("description", "private-token")))
                        .put("httpOrigin", "https://private-token.example");
                server.reply(first, new JSONObject().put("data", new JSONArray().put(0, connected)).put("nextCursor", "page2"));
                final JSONObject second = server.waitFor("mcpServerStatus/list");
                RegressionTests.require("page2".equals(second.optJSONObject("params").optString("cursor", "")),
                        "the next page uses the returned cursor");
                final var failed = new JSONObject().put("name", "cloud").put("runtimeStatus", "failed")
                        .put("toolsError", "Unauthorized: private-token");
                server.reply(second, new JSONObject().put("data", new JSONArray().put(0, failed)));
                final String report = pending.get(4, java.util.concurrent.TimeUnit.SECONDS);
                RegressionTests.require(report.contains("Connected") && report.contains("list_files")
                        && report.contains("Authentication failed") && report.contains("Failed — sign-in required"),
                        "report includes server status, tool names, discovery and startup failure");
                RegressionTests.require(!report.contains("private-token"), "raw errors, configuration and tool descriptions are omitted");
                RegressionTests.require(!report.contains("incomplete"), "the final page ends normally");
                RegressionTests.require(McpDiagnostics.report(cursor -> new JSONObject().put("data", new JSONArray()),
                        Map.of()).contains("no MCP servers"), "empty inventory has a clear message");
                RegressionTests.require(McpDiagnostics.report(cursor -> new JSONObject()
                        .put("data", new JSONArray()).put("nextCursor", "repeated"), Map.of()).contains("incomplete"),
                        "a repeated cursor ends discovery");
            } finally {
                worker.shutdownNow();
                server.client.close();
            }
        }
        System.out.println("PASS: MCP diagnostics queries the conversation, follows pages and summarizes errors without raw secrets");
    }
}
