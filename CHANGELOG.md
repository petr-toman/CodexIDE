# Community fork changes

Both iterations are integrated into `main` through [PR #1](https://github.com/petr-toman/CodexIDE/pull/1)
and [PR #2](https://github.com/petr-toman/CodexIDE/pull/2). Eclipse testing was reported successful
by the maintainer on 2026-11-28. The 1.5.0 iteration refreshes the composer and message presentation.

## 1.5.1 — 2026-11-28

- Reveal hidden/unrendered saved Codex docks and activate the moved conversation through Eclipse's part service and compatibility page.
- Fall back to an existing workbench page when a macOS menu/restore event has no active window.
- Show a visible warning/error when opening cannot proceed instead of silently returning; retain the detailed Error Log entry.
- Add real E4 model regression checks for hidden docks and page selection, plus actual chat-surface construction for all four stored access/plan modes.
- Run actual native chat construction on Linux and macOS CI; keep Windows build/headless coverage.

## 1.5.0 — 2026-11-28

- Introduce a bordered composer with a theme-aware HiDPI paperclip, multiple-file selection, file drop and individually removable attachment chips.
- Keep images as image input; pass other readable local files as app-server file mentions. Preserve attachment paths through queues, drafts and uncertain-delivery recovery.
- Grow the wrapped input to a bounded height; keep Send visible in narrow docked views with a responsive model label.
- Separate labelled access/approval controls; move Logs and goal actions into the More menu.
- Move connection/usage status to a compact header; show Reconnect when needed and keep routine thread status out of the transcript.
- Render Markdown code in bounded, scrollable cards with language labels and exact Copy; render tables as native virtual tables with column alignment and TSV copying.
- Reuse unchanged document widgets during streaming, retaining completed code selections; add parser, attachment/recovery and native SWT presentation checks.
- Grouped/collapsible tool activity, whole-history virtualization and dedicated ADT editor context remain follow-up work.

## 1.4.3 — 2026-11-28

- Add always-visible Codex CLI prerequisites and a clickable official installation link to the main Codex preferences page.
- Briefly explain AI-assisted code/file/command workflows and configured MCP tools, including SAP ADT MCP.
- Increase plugin and feature versions so Eclipse can update an existing 1.4.2 installation.
- Use one identical update-site ZIP for stable and beta; publish v1.4.3 as a full release to populate both channels.

## Distribution updates (introduced after 1.4.2)

- Add release-driven GitHub Pages publication of beta/stable p2 update channels and a latest-stable alias.
- Publish exact release ZIPs with checksums, p2 validation, versioned child repositories and regression tests.
- Document one-time Pages setup and installation/automatic updates through Eclipse URLs.

## 1.4.2 beta — 2026-11-28

- Detect transport crashes even between RPC calls; show connection state and Reconnect.
- Release RPC callers, close EOF streams and dismiss old approvals on reconnect.
- Give Stop and lifecycle operations independent serial lanes with operation-specific deadlines.
- Preserve sent messages, attachments and IDE context with accepted/failed/unknown delivery states.
- Reconcile positive history evidence and restore drafts explicitly, never replay user tasks.
- Reload open threads; keep the message queue paused after interruption.
- Ignore stale queued work and UI notifications from previous processes.
- Add fake-server fault injection, native approval/delivery UI tests and macOS/Windows CI smoke jobs.
- Clarify the separate permission boundary of external MCP tools in Plan mode.

## 1.4.1 beta — 2026-11-28

- Add PDE/Tycho metadata, feature/update-site packaging and CI to the published source snapshot.
- Discover Codex from macOS Finder/Dock; add executable preferences and a JVM property override.
- Include bounded stderr context in startup failures and close processes on failed initialization.
- Stop injecting invalid node_repl MCP configuration when that server is absent.
- Persist composer choices and apply them to new threads; remove the obsolete untrusted approval UI choice.
- Restore conversations and drafts through workbench mementos with workspace-preference fallback.
- Register restorable views, perspective shortcuts, optional startup view and menu/toolbar actions.
- Add a persistent Logs toggle, bounded/sanitized command previews and scroll-follow control.
- Add message author/copy headers, spacing and platform-appropriate monospace fonts.

Build/core/process tests pass in CI on Linux, macOS and Windows; native SWT coverage runs on Linux.
Automated tests use fake app-servers. The successful user Eclipse check does not imply that every
platform/SAP workflow in the manual acceptance checklist has been exercised.
