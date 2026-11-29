# Community fork changes

## 1.4.11 beta 1 — 2026-11-29

- Open stored conversations immediately and show history before Codex resumes the session.
- Restore transcript scrolling during long responses and open older turns directly in the transcript reader.
- Bound chat rendering and diff previews. Preserve exact file references and the permissions selected when a message was queued.
- Add editor context preview, ADT navigation, MCP diagnostics and form input. Live SAP validation remains pending.

## 1.4.10 candidate — 2026-11-28

- Give user messages a responsive right inset with the same right edge as full-width answers. Fade the inset in narrow docks and cap it in wide panes; remove horizontal padding from Codex answers so text starts at the conversation's left edge.
- Keep every technical event separate. Reduce row gaps, background contrast and typography; replace the heavy disclosure button with a keyboard-accessible triangle link. Show short command summaries, retaining exact commands in tooltips/details and streamed output in the existing bounded detail viewport.
- Indicate failed events with a text/symbol/foreground and a thin accent instead of bold full-width red bands. Preserve individual disclosure, Logs, scrolling and error visibility.
- Fold recognized generated Eclipse metadata below a user message with a lazy, bounded detail view. Only the display is split: raw messages, outgoing requests, recovery matching and full-message Copy remain intact. Unrecognized suffixes and fenced examples stay inline.
- Mute the mode hint above the composer and right-align quiet delivery acknowledgements below questions; failed/uncertain delivery retains prominent recovery controls. Add cross-platform context-format tests and native geometry, resize, Markdown, exact clipboard, metadata disclosure and individual tool-detail tests; retain all connection/docking/model/attachment regressions.
- Maintainer confirmed 1.4.9 works and is preparing its release. 1.4.10 remains a candidate for manual Eclipse acceptance before publication.

## 1.4.9 — 2026-11-28

- Move the Eclipse conversation's connection status and Reconnect control into one logical 16px view-toolbar action next to New/History/Stop. Remove the redundant lower connection strip from Eclipse; keep the standalone SWT window fallback.
- Show Codex CLI connection/ready/working/waiting/error status in the tooltip, using distinct colored badges and shapes. Also expose Reconnect in the view menu for keyboard access. This indicates CLI status, not MCP-server health.
- Reuse the existing shared-session restart and all-conversation recovery. Disable the action immediately during a reconnect, ignore repeated activation, retain drafts, and never replay a user turn automatically.
- Extend the real Eclipse workbench test (fresh and restored workspace): assert actual toolbar placement, native tooltip/icon updates, no lower strip or status-history growth, a gated reconnect, EOF, failed startup and successful retry, all-view resume and no user-turn replay. Keep all mode/model/attachment/config regressions.
- Maintainer verified 1.4.8 and confirmed it is on the public update site. 1.4.9 remains a candidate for manual Eclipse verification before publication.

## 1.4.8 — 2026-11-28

- Explain Chat / Code / Agent (Full Access) / Plan with a theme-aware empty-conversation panel, mode-specific input placeholder, persistent short hint and detailed tooltips. Switching mode preserves drafts and no longer adds Plan status strips to history.
- Rename Full Access to Agent (Full Access), preserving saved mode indices, sandbox and approval policies. Explain that local read-only permissions do not enforce read-only access through external MCP tools.
- Replace Default model with Use CLI configuration. Resolve model/effort through app-server config/read for the conversation's working directory, retaining project/profile/CLI layering. A recommended catalog model is used only if effective config does not specify a model.
- Explicit conversation model/effort choices override CLI defaults. Re-resolve settings before each new turn and send the resolved model in both turn/start and collaborationMode, so returning to CLI configuration resets a sticky earlier thread override. Steering a running task leaves its settings unchanged.
- Show the resolved model and CLI/explicit origin in the selector/tooltip. Persist inheritance rather than a resolved snapshot; config-read errors prevent an unintended turn and retain the message for recovery. Configuration reads do not modify TOML or create a second MCP owner.
- Add cross-platform precedence tests and native composer/request tests for all modes, drafts, restored selection, changed config, Plan/steer parity and failed-read recovery. Retain the real-workbench docking regression from user-verified 1.4.7.
- User confirmed that 1.4.7 fixes opening new conversations. 1.4.8 still requires manual Eclipse acceptance before release publication.

## 1.4.7 — 2026-11-28

- Fix new conversations being created but remaining invisible when the last Codex tab was closed or a hidden Codex stack was restored. Revive the target stack and its ancestors in the active perspective, then ask the workbench to show/activate the moved part. Preserve the existing dock position.
- Replace the oversized 32px main-toolbar icon with a 16px vector new-conversation icon. The toolbar and menu still call the same command; icon size was separate from the docking bug and already existed in 1.4.3.
- Add a real OSGi/Eclipse workbench regression with an in-memory app-server, native visibility/bounds checks, registered New command, toolbar click, History double-click, closing all conversations and restoring the same saved workspace in a second process. The hidden-container case fails against the previous placement implementation.
- Retain the raw CLI Configuration editor, TOML checks, local attachment requests and conversation appearance. Do not publish 1.4.6; exclude that rejected candidate from update channels alongside withdrawn 1.5.x.
- Local real-workbench execution is Linux/GTK. Verify the reported scenario in the maintainer's macOS workspace before publishing 1.4.7.

## 1.4.6 withdrawn candidate — 2026-11-28

- Add Preferences → Codex → CLI Configuration: edit the actual user config.toml with its path and the official parameter-reference link. Works offline and respects CODEX_HOME.
- Bundle TomlJ 2.2.0 with its licenses for local TOML 1.0 syntax/duplicate checks and error positions. Do not enforce Codex schemas or send config content to a model.
- Preserve raw UTF-8 text, comments, unknown keys, BOM and symlink targets; back up existing bytes, detect external changes, and replace files atomically where supported. Invalid syntax is not saved.
- Keep disk/parsing work off SWT; use standard progress handling for Apply and Close. Saving never reconnects or interrupts Codex automatically.
- Prevent an unchanged legacy configuration form from writing stale values over edits made in the raw editor.
- Add real-parser/file tests on all CI platforms and native offline preference tests on Linux, alongside the existing conversation/attachment/recovery suite. Verify this candidate in Eclipse before publication.

## 1.4.5 — 2026-11-28

- Call attachments local files throughout the chooser, composer and queue. Default the chooser to All files; preserve existing local paths, multi-file snapshots, clipboard images, drafts and request encoding.
- Distinguish user messages, Codex answers and technical events with restrained theme-derived colors and spacing; keep the existing Markdown renderer.
- Collapse technical details by default and create their bounded text widgets only when opened. Keep the global Logs toggle and per-event disclosure; highlight failures in collapsed summaries.
- Replace repeated Thread status history entries with the persistent connection/working/waiting indicator. Compact accepted delivery rows while retaining uncertain/failed recovery actions.
- Leave conversation/view lifecycle, MCP configuration, permission policies and automatic retry behavior unchanged.
- Extend native fake-server tests to cover status events, multiple local CSV/PDF paths, file drafts, collapsed streams, error summaries and dark-theme resource ownership. Manual Eclipse verification of this candidate is still required before publication.

## 1.4.4 — 2026-11-28

- Replace the attachment `+` with a paperclip using the existing toolbar icon renderer and view-owned image lifetime.
- Preserve the 1.4.3 image chooser and input/request path. This candidate adds no general document-upload support.
- Add a native test using the real chat Send action and a fake app-server: assert exact `localImage` paths in `turn/start`, `turn/steer`, and queued image-only requests after the composer clears.
- Maintainer subsequently confirmed working Eclipse conversations and real-model image recognition, and reported successful local CSV/PDF use through the existing input path.


## Rollback to 1.4.3 — 2026-11-28

- Withdraw 1.5.0/1.5.1 after user testing found multiple problems; fully revert their implementation, build/test and documentation changes.
- Restore the plugin/build source to the tested 1.4.3 commit `104d780` without rewriting Git history.
- Exclude withdrawn 1.5.0/1.5.1 versions from all update channels, even if their GitHub Releases remain published.
- Keep the original 1.4.3 release ZIP unchanged. Installed 1.5.x clients require an explicit Eclipse Installation History revert/downgrade.
- Restart UI work in small, individually tested changes; no replacement redesign is included in this rollback.


Both iterations are integrated into `main` through [PR #1](https://github.com/petr-toman/CodexIDE/pull/1)
and [PR #2](https://github.com/petr-toman/CodexIDE/pull/2). Eclipse testing was reported successful
by the maintainer on 2026-11-28. Version 1.4.3 is prepared for the stable and beta channels.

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
