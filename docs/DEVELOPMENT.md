# Build and validation

Prerequisites: JDK 21+, Maven 3.9.x, access to Maven Central and Eclipse p2.
CI pins Maven 3.9.11 (including its published SHA-512 verification) on all platforms;
it does not use the runner's potentially incompatible default Maven.
The API target is fixed to Eclipse 2025-12 / 4.38. Packaging resolves Linux x86_64,
macOS Intel/Apple Silicon and Windows x86_64; this does not mean all native platforms were executed.

```sh
mvn -B -f releng/pom.xml verify
bash scripts/test.sh
# Native widget tests on Linux:
xvfb-run -a bash scripts/test.sh --ui
```

Output: `repository/target/codexide-update-site-1.4.10-SNAPSHOT.zip` (Eclipse p2 archive).
CI builds and tests on Linux (including native SWT), plus core/process smoke tests on macOS and Windows. Linux attaches this ZIP. No API/SAP credentials are required for tests.
For PDE, import the root as an Existing Project into Workspace and run an Eclipse Application
against a separate test workspace. Manifest, plugin.xml, .project and .classpath are included.

## Automated regression coverage

- executable lookup, invalid paths, paths with spaces and JVM property overrides;
- process launch and JSON-RPC initialization against a fake local CLI;
- preferences saved/reloaded through recreated stores; mode, approval, model, effort and Logs;
- conservative unknown-approval fallback and read-only Plan sandbox;
- incremental ANSI/OSC cleanup across deltas, control characters and bounded previews;
- native SWT hidden-output behavior, toggling, viewport bounds and message header/copy rendering.

## Recovery fault injection

`RecoveryTests` uses an in-memory fake app-server and the actual transport/session scheduler:
EOF without outstanding RPCs, cleanup after EOF, pending-call cancellation, timed-out mutation
and late acknowledgement, urgent interrupt behind a hung ordinary RPC, restart, stale queued
operations, and positive history matching against exact text/context. It verifies that a previous
identical user message is not proof of delivery and that accepted delivery cannot regress.
`RecoveryUiTests` checks native delivery controls and restarts the real session while an inline
SWT approval is open. No test sends SAP writes or calls a paid model.

Connection recovery never retries a user turn. Ordinary operations stay serial; metadata,
interrupts and lifecycle each have a separate serial lane. Generation guards discard queued work
from old processes. RPC acknowledgements use 5s (interrupt), 15s (initialize/account/model list),
30s (ordinary calls), 60s (turn start/steer), and 120s (thread start/resume); these deadlines do not
limit the duration of a streamed agent task.

## Validation baseline (2026-11-28)

Both implementation PRs are included in `main`. At the tested implementation head,
GitHub Actions passed on Linux, macOS and Windows; native SWT execution is Linux only.
The maintainer reported successful Eclipse testing before requesting the merge.
That report is basic user acceptance, not a claim that every scenario/platform below was tested.
SAP tools and paid models are not used by CI. The 1.4.3 release adds preferences help and uses the same tested transport/session behavior.

## Manual acceptance checklist for further builds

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
9. Kill `codex app-server` during a response. Expect disconnected status, stopped progress,
   a paused queue and an editable composer. Reconnect; verify every open conversation reloads.
10. Disconnect while a message is being accepted. Check its saved delivery card and history before
    restoring a draft. Verify context and images survive. Do not expect a negative history lookup
    to prove non-delivery. The plugin must never replay the task automatically.
11. Stop a turn before its ID arrives and while an unrelated read is blocked. If the server never
    confirms cancellation, use Reconnect; cancellation does not guarantee rollback of side effects.
12. Reconnect while approving a command, with a question form open, and with two chat tabs.
    Old approvals must disappear and must not approve commands on the new process.

## Transcript performance and SAP acceptance

The Linux SWT suite includes `PerformanceUiTests`. It restores 550 items per chat in three
surfaces, streams oversized output, verifies bounded native controls and ingress buffering, and
opens a large diff. The test reports elapsed time and the observed heap delta as diagnostics.
The numbers vary by platform and JVM. The assertions check resource bounds rather than a fixed
wall-clock target.

Current app-servers fetch recent turns first and request earlier pages on demand. Older app-servers
can fall back to a full read, with the same limit on native chat controls. Earlier messages are
available in a paged text reader. Long messages, plan documents and large diffs use bounded previews.
The app-server retains the full conversation.

For a SAP team pilot, use a development system and give each participant the SAP permissions
required for that pilot. For a read-only pilot, use a read-only SAP role or expose only the
approved read tools in the MCP configuration. Plan and Chat configure the local sandbox.
Changing those modes does not change SAP server authorization.

Open **Preview editor context…** from the chat composer menu to see and select the exact editor
context for the next message. The preview includes a selection or bounded unsaved excerpt if
available. Object identity comes from the editor's exposed ADT URI and project adapters. Open
**MCP diagnostics…** in the same menu to inspect server status and tools. **Test SAP connection**
makes the read-only destination-list request when the selected server advertises it and a chat
thread is available. The panel shows the result and timing without displaying the destination list.
Test these actions in an actual ADT installation before rollout, including duplicate names across
SAP systems, a remote object link, a form request, and server permissions for the intended role.

## Release update-site publication

[Publish Eclipse update sites](../.github/workflows/publish-updates.yml) is independent of the Java
build: it publishes exactly the ZIP attached to each GitHub Release. See [PUBLISHING.md](PUBLISHING.md)
for one-time Pages setup, channel behavior, verification and the versioned p2 layout.
Run its standalone regression suite with `python -m unittest discover -s tests/publishing -v`.

## Attachment request regression (1.4.4 / 1.4.5)

`AttachmentRequestUiTests` runs in the native Linux suite with an isolated in-memory preference
store and fake app-server. It constructs the actual chat, supplies the image state normally
populated by the unchanged chooser, clicks Send/queue and inspects received JSON-RPC messages.
It checks `localImage` path fidelity (including spaces) in `turn/start`, `turn/steer` and an
attachment-only queued turn; clearing the composer must not clear the outgoing snapshot.
The 1.4.5 extension verifies multiple CSV/PDF local paths, unchanged `localImage` encoding,
attachment wording/draft restoration and persistent status updates that do not grow history.
This verifies GUI-to-app-server transmission, not document interpretation by a paid model.
The maintainer reported real-model image/CSV/PDF success in 1.4.4; verify 1.4.5 in Eclipse too.

`ChatUiTests` covers collapsed streamed details, individual disclosure with Logs off, global Logs,
bounded previews, full command descriptions, visible failed summaries, scroll-follow and
light/dark palette ownership. `RecoveryUiTests` keeps uncertain-delivery controls available
while accepted rows hide disabled actions. The 1.4.5 appearance change did not modify production dock/view lifecycle files.

## Raw CLI configuration regression (retained in 1.4.7)

`ConfigFileTests` runs on every platform with a real bundled TomlJ parser and temporary homes.
It covers default/custom/relative CODEX_HOME resolution, comments and unknown keys, valid HTTP
and stdio/Docker MCP syntax, malformed/duplicate TOML, exact save/backup bytes, external edits
and deletes, UTF-8 BOM, malformed UTF-8, POSIX permissions and symlink targets where supported.

`CliConfigurationUiTests` constructs the real page with no CodexPlugin/session/account. It
checks the reference link, syntax errors and positions, Apply/save/backup, reload, conflicting
external changes, retained drafts, missing-file creation and a generic Docker MCP config.
An unchanged legacy form must close without attempting RPC writes. Native SWT runs on Linux.

The library in `lib/` is checksum-pinned, included on Bundle-ClassPath/PDE/test classpaths, and
packaged inside the plugin alongside both licenses. No downloads or Python are needed at runtime.
Syntax checking uses TOML 1.0 only; Codex schema/model/MCP validation is intentionally separate.
The page does not change conversation routing, MCP ownership, view lifecycle or reconnect policy.

## Real workbench docking regression (1.4.7)

`--ui` also runs `scripts/test-workbench.py` on Linux with the actual Tycho-resolved Eclipse
bundles and the checksum-pinned Equinox launcher from Maven Central. It packages a test-only
fragment/application outside the production installer and starts an isolated workspace twice.
The fake JSON-RPC app-server avoids Codex login, real threads, SAP and paid model calls.

The real registered New command and toolbar must each create exactly one active view with a
visible native widget and non-zero bounds, including after all chats close, a target stack is
explicitly hidden, and that hidden stack is saved/restored in another process. History's actual
double-click listener is exercised too. The toolbar must expose a logical 16px image.
Logs are retained under `target/workbench-tests/`. The hidden-stack assertion fails with the
previous production placement code. These tests cover workbench/renderer behavior missing
from the earlier widget-only suite; they do not replace a macOS user-workspace acceptance test.

## Mode help and effective CLI model selection (1.4.8)

`CliModelSettingsTests` runs on all CI platforms against an in-memory JSON-RPC server. It checks
CLI configuration versus catalog recommendations, independent explicit model/effort overrides,
project-cwd requests, changed configuration and known-unsent read failures.
`ModeModelUiTests` constructs the actual chat, checks help/drafts and inspects turn/start and
turn/steer requests. It covers returning from an explicit model to CLI inheritance, matching
collaboration-mode settings, all four sandbox mappings, restored choices and an unavailable
config. It sends no paid model requests and does not claim to test actual provider fallback.

Config is resolved off SWT via app-server config/read (cwd and includeLayers=false). Preview
reads use the metadata lane; required reads run before turn/start. Only the model/effort result
is retained; no raw configuration is logged. A failed read is classified as known unsent and
never retries a user task automatically. The config editor and MCP ownership stay unchanged.

## Connection action regression (1.4.9)

Eclipse constructs the shared chat with an external-connection-toolbar flag and contributes its
`CodexConnectionAction` to the real view toolbar/menu. Standalone callers retain the two-argument
constructor and the existing label/button fallback. Both presentations share the status resolver
and original plugin-level reconnect; transport and submission policies are unchanged.

The real-workbench suite checks native 16px action rendering, tooltip changes for every state,
no lower connection controls/status-history growth, repeated activation during gated initialization,
all-view resume, retained drafts, EOF, a failed reconnect and a successful retry. Assertions require
zero new threads/user turns during recovery. The same scenarios run in fresh and restored workspaces.
The fake server uses fresh transports on reconnect; tests do not call a real model or SAP system.

## Conversation presentation regression (1.4.10)

`UserMessageDisplayTests` runs on every CI platform and verifies recognized generated suffixes,
CRLF, unrecognized trailing content and fenced examples. Folding is deliberately conservative;
raw text is kept in the bubble for exact Copy and stays unchanged in transport/recovery code.

`MessageLayoutUiTests` measures actual native widget bounds in a wide and narrow viewport:
right-inset questions share the right edge with full-width answers, answer text starts at the
left edge, and no horizontal overflow is introduced. It verifies Markdown, lazy metadata disclosure,
exact native clipboard content, individual compact event summaries, foreground error distinction,
normal font weight and neutral event backgrounds, full commands and live detail output.
Existing ChatUiTests still cover dark-theme color ownership, scrolling, Logs and bounded output.
All workbench/connection/mode/model/attachment regressions remain enabled. No events are merged.
