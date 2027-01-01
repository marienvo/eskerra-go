# Eskerra Go app contract

Product behavior and boundaries for the native Android app. Non-obvious rules that code alone does not express belong here.

## Core capabilities

- Git-first setup of one or more repositories, one of them active; see [repositories.md](repositories.md).
- Clone from `file://` or sanitized `https://` remotes; vault sync for HTTPS remotes only.
- Inbox page listing markdown files; create notes in an inbox or a Board; edit and delete every note.
- Boards (folders with a `.board` marker) as card overviews; see [boards.md](boards.md).
- Markdown reader with clickable wiki links (title or filename stem, case-insensitive; path-like targets stay case-sensitive).
- Full-text vault search (SQLite FTS5).
- HTTPS remote sync: commits all local vault changes; integrates remote via fast-forward or auto-merge with conflict sidecars. Runs on the sync button and automatically on note writes, boot, and foreground return — always foreground work, never a background scheduler.
- R2 binary downloads with a downloaded-binaries tile in sync settings.
- A tab bar at the bottom with a sync status dot; see [Tab bar](#tab-bar).

## Tab bar

Every screen but the editor has a bar with the tabs. It has the color of the page, and content fades
out above it. The active tab is bright, with a filled icon and a bold name; the others are dimmed. The keyboard closes over the bar.

| Workspace | Tabs |
| --- | --- |
| Noteflow | Home, Inbox, More |
| Board | Home, Recent, More |

- **Home** on More, search or a settings page first returns to the screen they were opened over, such
  as a note; the next tap goes Home. From any other screen it goes Home at once. Home on a noteflow
  always shows the current week; on a Board it returns to the Board as it was left.
- **Inbox** opens the inbox page or returns to it. Its badge counts the rows, up to "99+"; there is
  none when the inbox is empty or not read yet. After a start straight into a note it waits for the
  first visit to Home or the inbox.
- **More** is a page of tiles: how the sync stands, repositories and sync settings.
  The first one leads to the sync status, or to the settings when the problem is solved there. It carries the [sync dot](#shell-sync-indicator).
  At its bottom is the [search bar](#search-entry). The screens behind the tiles have a Back button.
- **Recent** on a Board lists the notes opened last. See [boards.md](boards.md).
- Every page names itself with the same title (`PageTitle`), at the same height: Inbox, Recent,
  More and the pages below it, and the week on Home.
- The app is grayscale. Only what has a function has color: links, search matches, dots and
  badges, errors, and what the user colored in the vault. The theme takes the color out of every
  Material role but the error ones ([Grayscale.kt](app/src/main/java/com/eskerra/go/ui/theme/Grayscale.kt)).
- Tapping the tab of Home, the inbox or Recent while it is on display scrolls it to the top.
- A note keeps the tab it was opened from. Search and the settings belong to More.
- Below each tab there is only Home, so system Back from a tab leads there.
- The tab, like the title, changes in the same frame as the screen.

## Workspaces and the title bar

A workspace is a noteflow or a [Board](boards.md). Home, the inbox page, Recent, the reader,
the editor, and More with the pages below it name the active one in a title that stays put while the
content scrolls. More is not about a workspace, but a title that comes and goes is restless.

- Tapping the name leads to that workspace's Home. On Home already, a noteflow returns to the
  top of the current week and a Board scrolls to the top.
- With two or more workspaces the title has a ▾ that lists them, noteflows first, and a horizontal
  swipe over the title goes to the next or previous one, stopping at both ends. Switching from a
  note, More or a page below it leads to Home. On the inbox page, switching to another noteflow stays there and shows its
  inbox from the top; a Board, and the name of the current noteflow, lead to Home.
- In the editor each of these is a way out, so with unsaved text it asks what
  [Back](#leaving-the-editor) asks.
- Opposite Back, in the same round style, a note has Edit and the
  editor has Delete. Home of a noteflow has Edit there too, for the shown week.
- Title, Back, Edit, Delete and edge fades belong to the screen and are drawn with it (`ShellScreen`), so opening
  or leaving a screen is one change of picture. Only the tab bar and the compose pill stay put.
- Content fades into the page behind the title, in one long curve without a solid bar or an edge.
  The fade stretches with the first 32 dp of scrolling, so at rest nothing on the page is dimmed.
- At the bottom content fades out as long as there is more below. Over the last 48 dp of the page
  the fade moves down as far as the content moves up, so at the end nothing is dimmed.
  An inbox selection brings its own solid bars instead.
- A notification, and a link to a week file, activate the noteflow they belong to.

### Editing

Every note that opens in the reader can be edited: inbox, Board and dated notes, `Today.md` and any
other. A week is edited from Home, all columns on one page, and has no Delete; see
[noteflow-parity.md](noteflow-parity.md). Of an inbox note
the editor hides the `# ` of the title; every other file it shows whole, frontmatter included, and
changes nothing that was not typed. If such a note changed elsewhere meanwhile, the first save only says
so; a second one replaces that version. A file that is not valid UTF-8 is never saved over.

**Delete** always asks first, and says so when unsaved text goes too. It removes the file and its draft
and leads to the screen the note was opened from. A failed delete stays in the editor with the text.
The next sync deletes the note on the remote; if it was changed there meanwhile, that version comes back.

### Leaving the editor

With unsaved text, Back (button or system) and the workspace title ask "Save changes?": Save, Discard
(drops the text and its draft) or Cancel. After Save or Discard the user ends up where they were
going; if saving fails they stay, and the switch is forgotten. Without changes leaving is immediate,
and while a save or delete runs it does nothing. The editor has no tab bar.

Saving is one change of picture: from the editor to the note with its new text. Until then the
editor does not move: the keyboard stays up, no message appears, and the button says "Saving…" only
when the save takes long enough to notice (300 ms). A failed save shows its message there.

## Noteflow Home and the inbox page

Each screen has one job: Home is for reading the week, the inbox is for working through what came
in. Home shows nothing of the inbox: the tab's badge tells that something is there.

- One **week header** names the shown week (`This week`, `Last week`, `3 weeks ago`, `Next week`,
  …) with its date range, today's place in it and the previous/next arrows. The date column has no
  heading of its own. Outside the current week a **Today** button before the arrows returns to it;
  the arrows do not move.
- Home shows no dated-folder links and no `.flow` links.
- The inbox page has the workspace title, the compose pill and pull to sync; its own name is a
  heading above the rows. As a tab it has no Back button.
- A note saved from the pill raises the count, also from a note.
- A week opened from an inbox row shows on Home; Back returns to the inbox.
- An empty inbox shows "All clear" in the middle of the page. It fades in only when the last row
  leaves while the page is open. An inbox that is not read yet stays blank.

### Selection

A row's age dot or a long press starts a selection; while it lasts a tap on a row toggles it, and
rows of the other kind are dimmed. Close and the count take the title's place, and the actions take
the tab bar's place: the same bar, with the same height and columns. Title, tabs and pill are hidden,
and the rows do not move. Back or close ends the selection. Delete asks first, as it cannot be undone here.

## Share target (other apps → inbox draft)

Eskerra appears in the Android share sheet for **`text/plain` and `image/*`** (`ACTION_SEND`; no `ACTION_SEND_MULTIPLE`, no other MIME types). The share sheet names the action "Add note" (label on the intent-filter); the launcher stays "Eskerra Go".

**Images are accepted for their text, never for their bytes.** Some senders package a link as a picture — ChatGPT's thread share is the reason this exists — and still put the URL in `EXTRA_TEXT` and the title in `EXTRA_SUBJECT`. Only those extras build the note; `EXTRA_STREAM` is checked for presence and its URI is never resolved (no content resolver, no permission grant). A share that carries an attachment alongside usable text prefills as usual plus a "Image ignored" toast; a share with **only** binary opens the app with a "Images not supported yet" toast and no draft.

A share prefills the existing compose pill and **never saves by itself** — the user still presses send, exactly as for a note typed by hand.

Line 1 of the pill becomes the note's h1 **and its filename**, which drives the two shapes:

| Shared | Line 1 | Line 3 | Caret |
|---|---|---|---|
| Anything with a usable `EXTRA_SUBJECT` | the subject (sanitized, ≤120 chars) | the shared text | end of line 1 |
| A bare URL whose page title was fetched | the fetched `<title>` | the URL | end of line 1 |
| A bare URL with no title available, or plain text | *(empty — user types it)* | the shared text | offset 0 |

Rules that follow from that:

- **A URL is never line 1.** "It is a URL" means the whole trimmed share is one `http(s)` token; a link inside prose is body text.
- **`EXTRA_SUBJECT` wins and costs no network call.** The page `<title>` is fetched only when no usable subject arrived; it is bounded (4 s, 256 KB, textual responses only) and any failure is silent — the draft is already usable, and the user simply types the title.
- **A late-arriving fetched title is applied only while the draft is untouched** — still byte-for-byte what the app wrote for that share, with no save in flight. One keystroke and it is dropped silently.
- **A share never destroys typed text**: it takes a blank draft, otherwise it appends below. A share arriving mid-save is replayed after the save settles.
- **A share always lands where the pill is visible**: it leaves search and More for Home (the pill does not write a note there) and leaves a Board for the last noteflow (a share always goes to the inbox), and leaves the user in place on Home, the inbox or a note reader. It ends an inbox selection, which hides the pill.
- If the workspace is not set up yet, the share waits and is delivered once setup completes; it is not persisted across process death.
- `MainActivity` is `singleTask`, so a share reuses the single existing instance instead of building a second composition root. Consequence: **Back after a share returns to the launcher**, not to the sharing app.

## Compose pill focus

A completed inbox-note save releases the field's focus and lets the keyboard go — for every note, not only shared ones. A failed save keeps focus so the error can be fixed in place.

The pill rides on its own keyboard only. One that another field leaves behind, such as the note editor's, closes over it.

While the draft takes more than one line the pill has a clear button. It empties the draft at once,
the stored one included, and keeps the focus. The empty pill then offers undo, until other text
arrives (typed, shared, selected or from a link). The cleared text is only held in memory.

## Search entry

The compose pill only writes a note. Search starts at the search bar on More, for every workspace.

- Tapping it opens the search page: the same bar as a text field, with the keyboard up and a previous
  term selected. Back leads to More.
- In search the pill shows back and clear. Results follow the typing; the keyboard's search key only hides the keyboard.
- Returning from a result keeps the term and results and leaves the keyboard down.
- Leaving search releases focus, so nothing lands in the draft unnoticed. The draft survives a search untouched.

## Selecting text → new inbox note

Text in the note reader (title and body) and the week columns on Home is selectable by long-press. Controls are not: inbox rows, navigation, headers, index and link cards.

The selection menu offers **New inbox note** (on a Board **New board note**), Copy and Select all. It puts the selection in the compose pill and **never saves by itself**; the clipboard is left as it was.

- Line 1 of the selection is line 1 of the pill (h1 and filename). A line over 120 characters or a bare URL leaves line 1 empty, as for a share.
- Typed text is never replaced: the selection is appended below it.
- The text is what is on screen, not the Markdown source. List items are separate lines without bullets; other blocks are separated by a blank line.
- Limit: the lists are lazy, so text scrolled far out of view is not part of the selection, and Select all covers only what is loaded.

## Inbox note scan rules

When indexing markdown files for the Inbox list:

- The scanner skips `.git` subtrees entirely during filesystem traversal.
- Symlinked markdown files and symlinked directories are not followed or indexed.
- Rationale: a cloned workspace must not read app-private files outside the workspace via symlinks (for example credentials stored under the same app-private `filesDir`).

The Inbox shows the active Noteflow's `Inbox/` notes and the unread current note of each dated
folder, live action tokens `@[workspace]YYYY-MM-DD_HHMM` for that Noteflow and due date-token
reminders, as Studio does (`inbox-on-noteflow.md` and `action-tokens.md` in notebox). A workspace
is named by the slug of its folder. Actions in fenced code are ignored. A reminder below a Noteflow
folder shows only there; any other shows in every Noteflow. Action and reminder rows open their note.
The order is that of Studio. Git keeps no file times, so an inbox or dated note whose content is
committed is dated by the earlier of its file time and the commit that last changed it. History is
read in the background after a scan, for new and changed notes only, up to 5000 commits back; until
then the file time counts. A Noteflow switch never waits for a scan or a sync: it paints from the
last known registry, which a full load then corrects.

Selecting inbox notes offers delete, snooze and, with more than one Noteflow, **Move**: the file is renamed into that Noteflow's `Inbox/`, byte for byte. A taken name gets a
numeric suffix, so nothing is replaced. Links inside the note are not rewritten. Selecting other
rows offers **Mark done**, and **Snooze** when all of them are dated notes; a selection holds only one of the two kinds. Marking a dated note done appends ✅ to its first H1, or adds
`# <file name> ✅` below any frontmatter. It refuses a note that changed since it was listed, and one
with a Setext title.

Marking an action or reminder done strikes its token as `@~~…~~` in the note that holds it
and changes no other byte. The token is found again by its line, then
by its position among equal tokens; if that is not certain, nothing is written and the row stays
selected. All marks in one note are one write under the shared Git mutex. Order: oldest first; a missing time
sorts on top; then file name (numeric, ignoring case) and path. A row shows the title, a snippet
without frontmatter or Markdown syntax, a relative date and a muted icon for its kind (note, dated note, action, reminder). A small
dot shows its age.
A dated row is titled after its folder.

Inbox cold start may show the last cached inbox list briefly while the workspace rescan runs in the background (see [boot-optimization.md](boot-optimization.md)).

## Git write and sync channels

All JGit mutations share one process-wide mutex. Details: [sync-hardening-and-recovery.md](sync-hardening-and-recovery.md).

| Channel | Trigger | Staged paths | Integration | Push |
| --- | --- | --- | --- | --- |
| Vault sync | User taps sync, **any note write** (inbox create, editor save, any delete), **boot**, **foreground return**, **leaving the app**, or **network restored** | All safe local changes | FF when behind; auto-merge on divergence | Yes, with retry |

**Sync moments.** App boot and every foreground return start a vault sync at once, the same code
path as the button, with coalescing so rapid triggers collapse to one follow-up. Note writes are
bundled and leaving the app delivers them; see
[sync-hardening-and-recovery.md](sync-hardening-and-recovery.md#delivery). Automatic syncs show
**no toasts**: the shell dot, the first tile on More and the sync screen carry the detail.
Boot's sync waits until launch has settled and one frame has been drawn, keeping Git and network work
off the startup path ([boot-optimization.md](boot-optimization.md)); the first `ON_START` of the
process is boot's, so it does not sync twice.

Delivery uses WorkManager, so it continues after the app is left.

Vault sync auto-merges diverged histories with conflict sidecars.

## Shell sync indicator

A dot on the More tab. The first matching rule wins,
and the first tile on More spells it out ([SyncDot.kt](app/src/main/java/com/eskerra/go/core/model/SyncDot.kt)).

| State | Dot |
| --- | --- |
| No remote configured | none |
| The user has to act (token, unsafe path, manual repair) | red |
| Something open and offline, or an attempt failed | yellow |
| Something open, 15 s past its planned push | yellow |
| Something open, within that margin | none |
| Everything confirmed | none |

The dot shows the worst of all repositories; the first tile is about the active one, and the
Repositories tile about the others.

No dot means: equal to GitHub at the last check, whose time that tile shows. Opening the app requests a
check, so a failed fetch turns yellow even with nothing to push. Loading spinners elsewhere appear
only after 300 ms.

## Sync branch alignment

Configured sync branch, local checkout, and `origin/<branch>` must stay aligned for manual sync. See [sync-branch-alignment.md](sync-branch-alignment.md).

## Explicitly out of scope

- Automatic merge/rebase/conflict-resolution UI.
- SSH remotes.
- iOS.
