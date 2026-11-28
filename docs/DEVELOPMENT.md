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

Output: `repository/target/codexide-update-site-1.5.1-SNAPSHOT.zip` (Eclipse p2 archive).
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

## Presentation checks (1.5.0)

`PresentationTests` verifies prose/code/table boundaries, incomplete/mismatched streaming fences,
code whitespace, escaped/inline-code table pipes and column alignment. It checks supported file
mention vs image wire input and attachment recovery/history matching without a paid model.
`PresentationUiTests` exercises individually removable chips, bounded input growth, native tables,
code clipboard fidelity and reuse of completed blocks/selection. It checks that Send remains
visible at 700/420/320-pixel shell widths. An optional output PNG argument captures the native
component preview for visual inspection. It is not an end-to-end Eclipse workbench test.

## Opening/placement regressions (1.5.1)

`ViewPlacementTests` uses real E4 model elements and service doubles. The hidden/unrendered
saved-stack case fails on 1.5.0: the new part moves into its stack without revealing the stack.
The regression checks render/visibility flags, selected part and an ACTIVATE request through
Eclipse's part service, plus fallback page selection when no workbench window is active.
`ChatConstructionUiTests` constructs the actual `CodexChatComposite`, including its real
composer and initialization order, for all four saved modes. An isolated in-memory preference
store avoids account/workspace changes. It also edits a draft and resizes the dock.
Linux runs this with the UI suite; macOS CI uses `--construction` and `-XstartOnFirstThread`.
This is native component/model coverage, not a full running Eclipse workbench or a reproduction
of every macOS workspace layout. Verify the affected workspace after installing the patch.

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
SAP tools and paid models are not used by CI. The 1.5.0 presentation changes keep the transport/session behavior; native rendering checks run on Linux, while macOS/Windows run build and headless checks.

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
12. Select/drop mixed local files and images, remove one, queue a message and restore a draft.
    Check that only selected paths are sent. Verify the CLI can read the document using its permissions.
13. Render ABAP/code/table answers in light/dark themes and a narrow dock on macOS and Windows.
    Copy code/table, scroll within a large block, and select completed code while prose streams.
14. Reconnect while approving a command, with a question form open, and with two chat tabs.
    Old approvals must disappear and must not approve commands on the new process.

## Follow-up work

Conversation virtualization, expandable tool cards, syntax highlighting and ADT-specific navigation
and form elicitation should be separate changes. Form support is not fixed by sandbox permissions.


## Release update-site publication

[Publish Eclipse update sites](../.github/workflows/publish-updates.yml) is independent of the Java
build: it publishes exactly the ZIP attached to each GitHub Release. See [PUBLISHING.md](PUBLISHING.md)
for one-time Pages setup, channel behavior, verification and the versioned p2 layout.
Run its standalone regression suite with `python -m unittest discover -s tests/publishing -v`.
