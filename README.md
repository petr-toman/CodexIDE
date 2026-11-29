<h1 align="center">CODEXIDE</h1>

> **User-tested baseline: 1.4.9. Current candidate on main: 1.4.10.**
> Versions 1.5.0 and 1.5.1 are withdrawn; do not publish the rejected 1.4.6 candidate.
> 1.4.9 was verified by the maintainer. 1.4.10 refines conversation layout and technical-event styling; verify this new candidate in Eclipse before publication.
> The 1.5.x UI changes have been reverted from `main` after user testing. The beta/stable/latest
> channels exclude those versions. If already installed, use Eclipse **Installation Details →
> Installation History → Revert** to return to a configuration with 1.4.3; Check for Updates
> does not perform a downgrade. See the [rollback instructions](docs/INSTALL_CS.md#návrat-z-150--151-na-143).


## Quick start: install and update in Eclipse

**Eclipse update site — stable channel:**

### [https://petr-toman.github.io/CodexIDE/updates/stable/](https://petr-toman.github.io/CodexIDE/updates/stable/)

**Beta channel (includes stable releases):**

### [https://petr-toman.github.io/CodexIDE/updates/beta/](https://petr-toman.github.io/CodexIDE/updates/beta/)

1. Open **Help → Install New Software… → Add…** in Eclipse.
2. Paste your chosen channel URL into **Location**, select **CodexIDE Community Fork**, and install.
3. Restart Eclipse. For later versions, use **Help → Check for Updates**.

**Already installed an older version, including from a ZIP?** Add your chosen channel URL once under
**Preferences → Install/Update → Available Software Sites** and keep it enabled.
Eclipse can then offer a newer compatible version of the existing plugin; a fresh installation
is normally unnecessary. Automatic checking/downloading is available under
**Install/Update → Automatic Updates**; installation may require confirmation and a restart.

A new version appears after its release has been published **and the update-site deployment
has succeeded**. It must have a higher internal Eclipse/OSGi plugin and feature version than
the installed one; renaming a ZIP or creating another GitHub tag alone does not create an update.
The beta channel includes published beta and stable releases. A release with the same installed
version is correctly not offered again.

Requires **Java 21+**, **Eclipse 2025-12+**, and an installed, authenticated **Codex CLI**.
[Detailed installation guide (Czech)](docs/INSTALL_CS.md) ·
[Release ZIP downloads](https://github.com/petr-toman/CodexIDE/releases)

---

> **Community fork — 1.4.3:** improved macOS CLI discovery, persistent settings and
> conversations, compact command logs, connection recovery and safe message restoration.
> Both implementation iterations are included in `main`. Basic operation has been tested in
> Eclipse by the maintainer (2026-11-28). The preferences page includes CLI setup help;
> extended ADT integration remains planned.
>
> [Install and configure (Czech)](docs/INSTALL_CS.md) · [Build and testing](docs/DEVELOPMENT.md) ·
> [Roadmap (Czech)](docs/ROADMAP_CS.md) · [Changes](CHANGELOG.md) ·
> [Download builds](https://github.com/petr-toman/CodexIDE/actions/workflows/build.yml?query=branch%3Amain).
>
> Install from the [stable update site](https://petr-toman.github.io/CodexIDE/updates/stable/)
> or the [beta channel](https://petr-toman.github.io/CodexIDE/updates/beta/)
> or use a release ZIP. Maintainers: see [publication instructions](docs/PUBLISHING.md).
> The codexide.org/com update sites belong to upstream and do not distribute these fork changes.

<p align="center">
  <strong>The OpenAI Codex agent, built right into Eclipse.</strong><br/>
  Chat, plan, refactor and review code with the full power of Codex without ever leaving your IDE.
</p>

<p align="center">
  <a href="https://www.codexide.org">www.codexide.org</a> ·
  <a href="#installation">Install</a> ·
  <a href="#features">Features</a> ·
  <a href="#embedding-the-java-client">Java client</a> ·
  <a href="#license">License</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/license-Apache--2.0-blue.svg" alt="Apache 2.0" />
  <img src="https://img.shields.io/badge/Eclipse-2025--12%2B-2C2255.svg" alt="Eclipse 2025-12+" />
  <img src="https://img.shields.io/badge/Java-21%2B-orange.svg" alt="Java 21+" />
  <img src="https://img.shields.io/badge/dependencies-none-brightgreen.svg" alt="No dependencies" />
</p>

<p align="center">
  <img src="https://codexide.org/images/main.png" alt="CODEXIDE inside the Eclipse IDE" width="1110" heigth="683" />
</p>

## What is CODEXIDE?

CODEXIDE is an open source Eclipse plugin that embeds the **OpenAI Codex agent** into the IDE. It drives the official [Codex App Server](https://developers.openai.com/codex/app-server) over JSON-RPC and reuses the account you already linked with the `codex` CLI — no separate window, no copy-paste, no context switching.

It is made of two independent layers, both in this repository:
| Layers | Packages | |
| ------------------------ | ---------------------- | ------------------------------------------------------------------ |
| **Eclipse plugin**       | `org.codexide`         | Views, menus, preference pages and the SWT chat UI                 |
| **Codex harness client** | `org.codexide.codex.*` | A standalone, dependency-free Java client for the Codex App Server |

The client layer has no Eclipse dependency and can be embedded in any Java application.

## Hello OpenAI

If OpenAI happens to have a small bag of credits, tokens, sponsorship, developer support or even a forgotten GPU-shaped piggy bank lying around we would be very happy to give it a loving home.

In exchange, we promise to spend the tokens responsibly.

Well… mostly responsibly.

Thanks for considering giving a small boost to an independent project trying to make Codex feel at home inside Eclipse. ❤️

---

## Features

### Native Eclipse experience

Codex lives in dockable views with persistent conversation settings and drafts. Local workspace context is supported; editor actions remain primarily Java/file based. SAP ADT objects can be read through a configured MCP server, but dedicated ADT editor context and navigation are still on the roadmap.

### Agentic Plan mode

Switch to **Plan Mode** to request analysis and a step-by-step implementation plan in a local read-only sandbox. External MCP tools have their own permissions: the local sandbox does not enforce a read-only SAP connection. Review the plan, then use **Execute plan** to request implementation.

<p align="center"><img src="https://codexide.org/images/plan.png" alt="Plan mode" width="406" height="443" /></p>

### Review every change

A **Changes** tab streams the running turn's cumulative unified diff, and *Open in compare editor* hands it to the familiar Eclipse compare view: a structure tree of every touched file plus a side-by-side source diff.

<p align="center"><img src="https://codexide.org/images/compare.png" alt="Diff review"  /></p>

### Editor and workspace actions

Supported editor and console context menus offer Codex actions. Java editor actions require a local workspace file; the same actions are not yet guaranteed for remote SAP ADT objects.

<p align="center"><img src="https://codexide.org/images/menu.png" alt="Codex context menu"  /></p>

**Java editor** (`Codex` submenu — with a selection the action targets the selected lines, otherwise the whole file):

- **Code Analysis by Codex** : bugs, code smells, performance, security and improvements. The reply is constrained by a JSON schema (`outputSchema`), so findings are always parseable and land as markers in the **Problems** view (marker type `org.codexide.codexProblem`).
- **Find Possible NullPointerExceptions** : NPE-focused analysis, same marker pipeline.
- **Explain Code**, **Detect Duplicated Code** : read-only conversations.
- **Code Review** : runs Codex's *native* reviewer (`review/start`) on uncommitted changes.
- **Refactor**, **Optimize**, **Simplify**, **Modernize (Recent Java)**, **Loops ↔ Streams**,
  **Generate JavaDoc**, **Generate Unit Tests** : conversations allowed to edit the project (`workspace-write` sandbox, changes still go through the approval prompt).

**Package/Project Explorer** (`Codex` submenu on any file, folder or project):
Explain / Summarize This Element, Describe Project Architecture, Ask a Question About the Project
· Generate Code, Analyze Log / Trace / Dump, Git: Generate Commit Message, Git: Explain Changes
· Git: Summarize Pull Request , Git: Pre-Commit Review.

**Console** : *Analyze Exception with Codex* uses the selection, or the last stack trace printed, and opens a conversation on the root cause. If a source file from the trace is found in the workspace, its project becomes the conversation's working directory.

### From problem to fix in one click

Right-click any entry in the **Problems** view and choose *Send to Codex*: the agent gets the full diagnostic and its location as context.

<p align="center"><img src="https://codexide.org/images/problems.png" alt="Send to Codex from the Problems view"/></p>

### Reusable custom prompts

A library of ready-made prompts — *Explain Code*, *Refactor Code*, *Optimize Code*,
*Modernize Code (Recent Java)*, *Generate Tests* — each with its own name, model, mode and approval policy, and pinnable to the editor context menu. Write your own in
**Preferences → Codex → Custom Prompts**.

<p align="center"><img src="https://codexide.org/images/prompts.png" alt="Custom prompts preferences"  /></p>

### Searchable history

Every conversation is saved, searchable and resumable across projects. The search field queries the **server** (`searchTerm`), so it covers the whole history and not just the loaded page; *Load more* pages through the rest. Rename, Fork, Rollback, Compact, archive, restore and permanent delete are all available, and the list follows server notifications live.

<p align="center"><img src="https://codexide.org/images/history.png" alt="Conversation history view"  /></p>

### Stay in control

Pick your model, choose Code or Ask mode, set a reasoning effort, follow the live token counter and keep an eye on your rolling quota from the compact toolbar under the chat box.

<p align="center"><img src="https://codexide.org/images/info.png" alt="Model selector and quota indicator" /></p>

### And also

- **Steering** : the input stays enabled during a turn, so a follow-up message steers it (`turn/steer`) instead of interrupting it.
- **`@` file mentions** : typing `@` opens a fuzzy file-search popup (`fuzzyFileSearch`) over the conversation's working directory; the reference is sent as a `mention` carrying the absolute path.
- **Images** : attach or paste (Ctrl+V) a screenshot into the chat (`localImage`).
- **Markdown chat** : headers, bold/italic, inline code, fenced blocks, lists, quotes; links open in the system browser.
- **Inline approvals** : command, file-change and permission approvals appear inside the conversation with Accept / Decline / Interrupt, plus an *Auto-approve* switch. An approval answered elsewhere disappears automatically (`serverRequest/resolved`).
- **Sandbox choice** : new conversations ask for the sandbox (read-only / workspace-write / full access) and the approval policy instead of forcing full access.
- **Skills** : add, edit and delete Codex skills from **Preferences → Codex → Skills**.
- **Windows Sandbox** : check readiness and install the sandbox helpers
  (`windowsSandbox/readiness`, `windowsSandbox/setupStart`) without leaving Eclipse.
- **Push-to-talk transcription** : hold the mic button in the composer to dictate; the text is inserted at the cursor and never sent automatically. Supports OpenAI   (`gpt-4o-mini-transcribe`, `gpt-4o-transcribe`, `whisper-1`) or a whisper.cpp server; the API key lives in Eclipse secure storage (`OPENAI_API_KEY` as a fallback). Enable it under **Preferences → Codex → Audio Transcription**.
- **Workspace refresh** : files written by the agent are refreshed in the workspace automatically.

---

## Installation

### Prerequisites

1. **Java 21+** to run the plugin, and a current Eclipse installation. The build target is
   Eclipse 2025-12 / 4.38; use that release or newer.
2. **Codex CLI installed and signed in.** Check `codex --version` and `codex login status`
   in a terminal. The plugin reuses that CLI account and launches `codex app-server` over stdio.
3. For SAP: Eclipse ADT and its MCP server must be configured separately. SAP is optional for
   the core plugin.

### Install from the update URL

The public beta update site is available. Use:

1. **Help → Install New Software… → Add…**.
2. Name: **CodexIDE Community Fork (beta)**.
3. Location: **https://petr-toman.github.io/CodexIDE/updates/beta/**.
4. Select the feature, install and restart. Keep this software site enabled for **Check for Updates**.

The beta channel includes published beta and stable releases. `/updates/stable/` and
`/updates/latest/` contain only full stable releases and remain empty until one is published.
Automatic checking/downloading is configured in **Preferences → Install/Update → Automatic Updates**.
Release ZIPs remain available for manual or offline installation as described below.

### Install from a ZIP

Download the standalone update-site ZIP from [Releases](https://github.com/petr-toman/CodexIDE/releases),
or retrieve a build artifact:

1. Open [Build and regression tests](https://github.com/petr-toman/CodexIDE/actions/workflows/build.yml?query=branch%3Amain)
   and select a successful run for **main**. Download **CodexIDE-update-site** under Artifacts
   (GitHub sign-in may be required).
2. Extract the outer GitHub artifact ZIP. Inside is `codexide-update-site-1.4.11-SNAPSHOT.zip`.
   If you already have a standalone update-site ZIP, use it directly.
3. In Eclipse select **Help → Install New Software… → Add… → Archive…** and choose the
   **inner update-site ZIP**. Select **CodexIDE Community Fork**, complete installation and restart.
4. Open **Window → Show View → Other… → Codex → Codex Chat** if the view is not already visible.
5. Configure the executable, startup view and logs in **Preferences → Codex → Connection and
   Appearance** (on macOS: **Eclipse → Settings**). CLI discovery supports common Homebrew paths;
   use **Browse… → Save and reconnect** for a custom installation.

The feature keeps upstream's `org.codexide` identity and updates the existing plugin; it is not
intended for side-by-side installation. If an existing upstream build blocks installation,
uninstall only CodexIDE through **Installation Details**, restart, and install this archive.
Keep the workspace and Codex account/configuration. Beta archives are unsigned.

For updates, add this fork's channel URL even if the original installation used a ZIP.
**Check for Updates** against an upstream site does not deliver these fork changes.
Manual Archive installation remains available as an alternative.

### Recovery and saved messages

- Connection status and **Reconnect** are visible in the composer. Reconnect reloads open
  conversations and leaves the message queue paused; it never resubmits the interrupted task.
- **Stop** has an independent control lane. If the server does not confirm it, reconnect.
  Cancellation/reconnection does not undo work already performed.
- Submission cards distinguish **Sending**, **Accepted**, **Failed** and **Delivery unknown**.
  Accepted means the server received the message, not that the task finished.
- Use **Check history** for an uncertain submission. A matching new record confirms acceptance;
  no match does not prove non-delivery. **Edit as draft** restores text, attachment paths and the
  original IDE context without overwriting an existing draft; sending is a separate action.
- **Logs** toggles bounded, sanitized command-output previews. Errors and approvals stay visible.

### Local attachments and conversation appearance (since 1.4.5)

- The paperclip selects **local files**; All files is the default filter. Add several files before
  sending. Hover the attachment count to inspect their paths; double-click it to clear them.
- Transport stays identical to 1.4.4: local paths use the existing `localImage` input. The maintainer
  reported successful image, CSV and PDF use in their CLI/model setup. This is not a new uploader,
  file converter or a guarantee that every format is supported by every CLI/model version.
- User messages have a subtle theme-derived tint; answers keep the existing Markdown renderer.
- Technical summaries are collapsed by default. Use the disclosure arrow for the full description
  and available output. **Logs** expands/collapses command details globally; individual details
  can also be opened. Failed operations remain highlighted even while collapsed.
- Connection, working and waiting states update one persistent indicator instead of adding
  repeated Thread status entries. Successful delivery uses a compact line; uncertain/failed
  submissions retain the existing recovery actions.
- This iteration does not change view docking, new-conversation creation, MCP configuration,
  permissions, submission encoding or retry behavior.

### Direct CLI configuration

Open **Preferences → Codex → CLI Configuration** to edit the real user-level `config.toml`.
The page works without starting or connecting Codex, including when a broken config prevents
startup. The displayed path respects `CODEX_HOME`; otherwise it uses `~/.codex/config.toml`.
The link above the editor opens the official [parameter reference](https://developers.openai.com/codex/config-reference/).

- **Check TOML syntax** runs the bundled TomlJ parser locally and points to the first error's
  line/column. It checks TOML 1.0 syntax and duplicate keys, not Codex option support, model
  availability, authentication or MCP connectivity. No file content is sent to a model.
- **Save** or **Apply and Close** writes the edited UTF-8 text directly. Comments, unknown keys
  and ordering are preserved. Existing content is backed up to `config.toml.codexide.bak`;
  external file changes are detected before replacement. Invalid syntax is not saved.
- **Reload from disk** reads changes made by another editor/client. Unsaved edits require an
  explicit discard confirmation. Failed saves keep the draft in the editor.
- Saving does not restart Codex or interrupt a task. Use **Connection and Appearance → Save and
  reconnect** when ready to apply startup changes. Project config and per-conversation choices
  can override this shared user file.
- This is language-independent: SAP ADT MCP, PHP/Docker tools and other CLI options use the same
  editor. Codex remains responsible for MCP connections. There is no new MCP server or dashboard.

### SAP ABAP workflow

Use the chat composer's context menu to preview editor context before adding it to the next
message or to open MCP diagnostics. The diagnostic read probe uses SAP's destination-listing tool
when the configured server advertises it. For a read-only team pilot, configure the corresponding
SAP permissions or restrict the exposed MCP tools. Queued messages retain their mode and approval
policy. Earlier messages are available from the link at the top of a long chat.

### Validation and current limits

CI passes build/core/process tests on Linux, macOS and Windows, with native SWT tests on Linux.
The maintainer also reported successful Eclipse testing on 2026-11-28. The automated suite uses
fake app-servers, not a paid model or real SAP; a full platform/SAP scenario matrix is not claimed.
Full ADT coverage and validation against a live SAP system remain [planned work](docs/ROADMAP_CS.md).

---

## Embedding the Java client

`org.codexide.codex.*` is a **dependency-free Java client for the Codex App Server**, usable outside Eclipse. It speaks JSON-RPC 2.0 over stdio using newline-delimited JSON (JSONL), exactly as documented at [developers.openai.com/codex/app-server](https://developers.openai.com/codex/app-server).
JSON is handled by the bundled `org.codexide.json` library — nothing else is required.

```java
CodexHarnessClient client = CodexHarnessClient.spawn();     // spawns `codex app-server`
// or: CodexHarnessClient.attach(serverStdout, serverStdin);

client.addListener(new CodexEventListener() {
    @Override
    public void onAgentMessageDelta(String itemId, String delta, JSONObject params) {
        System.out.print(delta);
    }
});
client.setServerRequestHandler(new CodexServerRequestHandler() {
    @Override
    public ApprovalDecision onCommandApproval(ApprovalRequest request) {
        return ApprovalDecision.accept();
    }
});

client.start();
client.initialize(new ClientInfo("my_app", "My App", "0.1.0"), new Capabilities());

CodexThread thread = client.threads().start(new ThreadStartParams());
Turn turn = client.turns().start(thread.id(), "Run the tests and fix failures.");
// ... read notifications until turn/completed ...
client.close();
```


---

## Source code layout

```
org/codexide/            Eclipse plugin + SWT chat UI
org/codexide/audio/      Audio capture / transcription (push-to-talk)
org/codexide/codex/      Codex App Server client (rpc, model, event, api)
org/codexide/json/       Bundled JSON library
```

---

## Who is behind it

This community fork is maintained by **Petr Toman** at [petr-toman/CodexIDE](https://github.com/petr-toman/CodexIDE). Fork changes and their validation are recorded in [CHANGELOG.md](CHANGELOG.md).

The original CODEXIDE project is built and maintained by the developers at **[ILM Informatique](https://www.ilm-informatique.fr)**, the team behind [jOpenDocument](https://www.jopendocument.org) (a pure-Java library for reading, writing and generating OpenDocument files without OpenOffice or LibreOffice) and [OpenConcerto](https://www.openconcerto.org) (a free, open-source ERP and management software for small and medium businesses).

AI coding agents have changed the way many developers work, but Eclipse was left behind: the available options were barely maintained, awkward to use, or stopped at a simple chat box. We use Eclipse every day and wanted the real thing : an agent that understands your files and projects, plans before it acts, and lets you review every change, right where you already code.

---

## License

Licensed under the **Apache License, Version 2.0**.

```
Copyright ILM Informatique

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

---

<p align="center"><sub>Made in France with Love.</sub></p>

### Conversation modes and model source (since 1.4.8)

| Mode | Local behavior |
| --- | --- |
| Chat | Questions and exploration; read-only local sandbox. |
| Code | Agentic edits, commands and tests within the workspace sandbox. |
| Agent (Full Access) | Agentic work without the local Codex sandbox, including outside the project; OS permissions still apply. |
| Plan | Exploration and an implementation plan; local read-only sandbox and instructions against state-changing tools. |

Ask/Auto controls approval separately. MCP has its own permissions; local read-only does not
guarantee read-only SAP or other external operations. Mode selection updates the empty-state
help, input placeholder and short hint, preserves drafts and applies to the next new task.

**Use CLI configuration** resolves the effective model/effort through Codex's `config/read`
using the conversation cwd, including trusted project configuration and profiles. Explicit
model/effort selections override those defaults for this conversation; the selector shows
`CLI: <model>` when inheriting and explains the source in its tooltip. Saved conversations
retain inheritance, rather than converting the resolved CLI model into a permanent override.
Settings are re-read before each new task, including after switching back from an explicit model.
Steering an active turn keeps that turn's model and permissions. A failed config lookup leaves
an unsent message available for recovery instead of silently using an older model. Saving
TOML does not itself restart Codex; other process-level settings may still require reconnect.

### Connection toolbar (since 1.4.9)

The conversation view's top-right toolbar now contains a connection/reconnect icon next to
New/History/Stop. Its tooltip reports Codex CLI status: connecting, ready, working, waiting for
your decision, interrupted connection or conversation recovery/error. Badges differ in shape
as well as color. Click to reconnect, or use **View menu → Reconnect Codex**. The action is
unavailable while reconnecting; it restarts the shared connection for all open conversations
and may interrupt a running task. Drafts are kept and user tasks are never resent automatically.
MCP status remains separate. The lower connection strip is removed in Eclipse; standalone SWT
windows retain their existing label/button fallback.

### Conversation appearance (1.4.10 candidate)

User questions are inset to the right; Codex answers span the conversation width and start at
the left edge. The inset becomes smaller in narrow docks. Individual technical events have
quieter backgrounds, smaller text/gaps and a short command summary. Hover or expand for the
full command/output; Logs still opens command details. Failed events retain their status text,
symbol, colored foreground and a thin accent. Events are never merged into a shared box.

Recognized generated **Eclipse context** is folded under the user message. Expand it to inspect
the workspace/editor metadata. **Copy** retains the exact complete original message, including
metadata. This changes presentation only: model input, attachment paths, history/recovery and
CLI configuration are unchanged. Ordinary text, unrecognized context formats and fenced code
examples stay inline. The mode hint above the input uses a quieter theme-derived foreground. Accepted/sending delivery
labels are small and right-aligned below the question; failed/uncertain delivery keeps its recovery controls.
