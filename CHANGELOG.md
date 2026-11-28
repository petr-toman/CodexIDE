# Community fork changes

## 1.4.2 development — 2026-11-28

- Detect transport crashes even between RPC calls; show connection state and Reconnect.
- Release RPC callers, close EOF streams and dismiss old approvals on reconnect.
- Give Stop and lifecycle operations independent serial lanes with operation-specific deadlines.
- Preserve sent messages, attachments and IDE context with accepted/failed/unknown delivery states.
- Reconcile positive history evidence and restore drafts explicitly, never replay user tasks.
- Reload open threads; keep the message queue paused after interruption.
- Ignore stale queued work and UI notifications from previous processes.
- Add fake-server fault injection, native approval/delivery UI tests and macOS/Windows CI smoke jobs.
- Clarify the separate permission boundary of external MCP tools in Plan mode.

## 1.4.1 development — 2026-11-28

- Add PDE/Tycho metadata, feature/update-site packaging and CI to the published source snapshot.
- Discover Codex from macOS Finder/Dock; add executable preferences and a JVM property override.
- Include bounded stderr context in startup failures and close processes on failed initialization.
- Stop injecting invalid node_repl MCP configuration when that server is absent.
- Persist composer choices and apply them to new threads; remove the obsolete untrusted approval UI choice.
- Restore conversations and drafts through workbench mementos with workspace-preference fallback.
- Register restorable views, perspective shortcuts, optional startup view and menu/toolbar actions.
- Add a persistent Logs toggle, bounded/sanitized command previews and scroll-follow control.
- Add message author/copy headers, spacing and platform-appropriate monospace fonts.

Build/core/SWT tests are automated. Real macOS/Windows workbench and SAP MCP acceptance remains manual.
