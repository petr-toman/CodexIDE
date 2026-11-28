# Build and validation

Prerequisites: JDK 21+, Maven 3.9+, access to Maven Central and Eclipse p2.
The API target is fixed to Eclipse 2025-12 / 4.38. Packaging resolves Linux x86_64,
macOS Intel/Apple Silicon and Windows x86_64; this does not mean all native platforms were executed.

```sh
mvn -B -f releng/pom.xml verify
bash scripts/test.sh
# Native widget tests on Linux:
xvfb-run -a bash scripts/test.sh --ui
```

Output: `repository/target/codexide-update-site-1.4.1-SNAPSHOT.zip` (Eclipse p2 archive).
CI builds, runs both suites and attaches this ZIP. No API/SAP credentials are required for tests.
For PDE, import the root as an Existing Project into Workspace and run an Eclipse Application
against a separate test workspace. Manifest, plugin.xml, .project and .classpath are included.

## Automated regression coverage

- executable lookup, invalid paths, paths with spaces and JVM property overrides;
- process launch and JSON-RPC initialization against a fake local CLI;
- preferences saved/reloaded through recreated stores; mode, approval, model, effort and Logs;
- conservative unknown-approval fallback and read-only Plan sandbox;
- incremental ANSI/OSC cleanup across deltas, control characters and bounded previews;
- native SWT hidden-output behavior, toggling, viewport bounds and message header/copy rendering.

## Manual acceptance on macOS and Windows

1. Install in a disposable workspace, start from Finder/Dock, test Homebrew detection and a response.
2. Change the executable in Preferences, reconnect, then test an invalid path and recovery.
3. Select model/effort, Full Access and on-request. Start another chat and restart Eclipse.
   Check displayed choices and actual permissions used for a read-only task.
4. Leave drafts and two tabs open. Restart twice without activating one restored tab between restarts.
5. Reopen a deleted/unavailable thread: check that the replacement chat remains usable.
6. Move the view to another stack, restart and check placement/focus. Test the startup-view preference.
7. Generate long terminal output; toggle Logs, scroll up during streaming and check approvals/errors
   and final answers. Also test a real long model answer.
8. Read one ABAP report through the configured sap_adt MCP and compare with ADT.

## Follow-up work

Conversation virtualization, expandable tool cards, richer Markdown/tables, ADT-specific navigation
and form elicitation should be separate changes. Form support is not fixed by sandbox permissions.
