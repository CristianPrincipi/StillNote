# Project sheet and token help text: design

Date: 2026-12-18. Approved by the user. Two independent changes, designed together with the user. Build the token text
first; it is small.

## 1. Token help text

### Why

Notion now offers two ways to give an app access: a **personal access token** (PAT), made in the
developer portal, which acts as the user and sees what they see, so no database has to be shared
with it; and an **internal connection** (the old "internal integration"), which sees only the
databases added to it through ••• › Connections. The app still says "internal integration",
"secret" and notion.so/my-integrations, while the README already says "personal access token".
Both kinds of token are `ntn_…` (older ones `secret_…`) and both already work: only words change.

### Decided with the user

The PAT is the main path; a connection is still covered, since the user and other existing users
have one. One word, **token**, everywhere instead of "secret" and "integration".

- **Setup step 1 (mockup 02).** The card keeps four lines, so it keeps its size:
  - Title "Get your token", with **Open Notion ↗**.
  - 1 "Go to Personal access tokens"
  - 2 "Create a token for the Notion API"
  - (Shortened while building so that each step fits on one line, as in mockup 02.)
  - 3 "Copy it: Notion shows it only once"
  - 4 "Using a connection instead?" with the mono detail "Add it to your tasks database: ••• › Connections"
  - Intro: "The app reads and writes your tasks with a Notion token that only you hold."
  - Field label "Paste your token". The help line under it stays as it is.
- **Setup step 2.** Intro "Databases this token can see. Choose the one that holds your to-dos."
  The line by Refresh: "Missing one? With a connection, add it in Notion (••• › Connections), then refresh."
- **Settings.** Label "Notion token". Help: "Create a personal access token in Notion's developer
  portal. With a connection, also add it to each database: ••• › Connections."
- **Docs.** README (Connect Notion), `docs/notion-setup.md` and DESIGN.md §4.1 and §4.6 use the
  same words. CLAUDE.md's rule "Never hard-code, log or commit the Notion token" is unchanged.

### Left to the builder

- The exact address behind **Open Notion ↗**: the developer portal's personal access token page.
  Check it on developers.notion.com before writing it in; if there is no stable deep link, use the
  portal's home.
- The PAT on Business and Enterprise plans needs an admin to allow it; the docs can say so in one
  line. The app doesn't.
- Screenshots: 02 and 14 change only in text; compare them with the PNGs as usual and note the
  differences.

## 2. Project sheet: archive or delete a project

### Why

The user wants to get rid of projects from the phone, mostly two kinds: **made by mistake**
(like "Ggggg", made on the phone during a test) and **finished**. Renaming and reordering stay in
Notion: the API can't rename a select option, and doing it by hand would mean rewriting every task.

### Goals, non-goals, anti-goals

- Goal: a project made by mistake can be deleted; a finished one can be put away, from the phone.
- Non-goals: renaming, reordering, changing a project's group, bringing an archived project back
  (that is done in Notion by setting the status back to active).
- Anti-goals: the app never removes an option from the Project select, and never leaves tasks
  without their project in Notion. A finished project's history stays in Notion.

### Decided with the user

- **Finished → archive.** The app writes the archived option into the registry's Status select
  (for the user: Stato = Archiviato). The project then disappears from Projects, the picker and the
  Project widget's picker, exactly as when the status is changed in Notion today, and Atlas sees
  the same status. This is the first time the app writes to the registry.
- **Made by mistake → delete.** Only a project that exists just on the phone (`ProjectRow.local`,
  not an option in Notion) and has no tasks can be deleted. Notion is not touched.
- **An action that can't be done isn't offered.** No registry, or a registry without Status, or a
  Status select without an option the app reads as archived (DESIGN.md §5.3), or a project with no
  row in the registry: no Archive. A project
  that exists in Notion: no Delete. A sheet with neither action has only Cancel and says why
  (see below).
- **Open tasks are named before archiving.** They stay in Notion with their project. Dated ones
  still show on Today and Calendar; undated ones show nowhere until the project is active again.
  The sheet says so: "2 open tasks stay in Notion; 1 has no date and won't show anywhere."
- **Where:** tapping a ProjectCard's header (today it does nothing; DESIGN.md §7) opens the
  **ProjectSheet**, in the NewProjectSheet's style: an index card, 342 wide, tilted −1°, with tape,
  over the scrim and blur.

```
┌ ─ tape ─ ┐
  PROJECT
  Trading-Bot                      ← Kalam 32/700
  ─────────────────────────────── (indexRed rule)
  2 open · 5 done · Secondario      ← mono, ink2
  2 open tasks stay in Notion;      ← Kalam 18, ink3
  1 has no date and won't show anywhere.

  ARCHIVE PROJECT            CANCEL ← text buttons, 48 dp targets
```

  For a phone-only project the action is **DELETE PROJECT**, over "It only exists on this phone."
  Tapping the scrim or Back closes it, like Cancel.

### Approaches considered

- **Sheet from the card header (chosen):** room for the name, the counts and the warning, and it
  reuses the NewProjectSheet's look.
- Menu slips above the header, like the AddMenu: lighter, but no room for the warning.
- Long press on the card: nobody would find it.
- For finished projects, removing the Project option: rejected by the user; tasks would lose their
  project in Notion and the registry row would be orphaned.

### Builder's calls (proposed, open to correction)

- **Writing the status goes through the push queue**, like a task change: the project is hidden at
  once, the write waits while offline, and a refusal shows the existing "Couldn't save." strip with
  Retry. A pull doesn't overwrite a registry row whose archive is still waiting.
- **The registry rows need their page id**, which the app doesn't keep today: a new column on
  `RegistryRow` (and a pending flag), so a Room schema version 5 with a migration.
- **No undo snackbar** after archiving or deleting: the sheet already asks, and archiving is undone
  in Notion.
- The archived option written is the first option of the Status select that `ProjectState.of`
  reads as Archived.
- **When neither action is possible**, the sheet says why in Kalam 18 `ink3`, over Cancel alone:
  "To archive it, set up a project registry with a status: Settings › Change database or fields."
  (no registry or no Status), or "It has tasks. Move them to another project to delete it." (a
  phone-only project with tasks).
- **A Project widget on a project that gets archived** shows what it shows for a project that is
  gone (CLAUDE.md, widgets), until it is picked again.
- Demo mode (`FakeTaskRepository` with `demo_groups`) supports both actions, for the screenshots.
- `docs/notion-setup.md` changes "StillNote only reads the registry" to say it writes the status
  when a project is archived from the phone.

### A project with no row in the registry

Decided with the user: **no Archive** for it. The app only writes to rows that already exist and
never adds rows to a registry other tools (Atlas) read. The sheet says "Add it to the registry in
Notion to archive it."

### Testing

JVM tests for which actions a project offers and for the warning's counts; sync tests for writing
the status, for a pull not undoing a waiting archive, and for a refused write; the fake Notion
gains PATCH on registry pages; `tools/notion_e2e.py` archives a project and deletes a phone-only
one; `tools/screens.py` shoots the sheet in demo mode (no mockup to compare with).
