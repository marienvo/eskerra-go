# Eskerra Go app contract

Product behavior and boundaries for the native Android app. Non-obvious rules that code alone does not express belong here.

## Core capabilities

- Git-first workspace setup (one workspace per install).
- Clone from `file://` or sanitized `https://` remotes; vault sync for HTTPS remotes only.
- Inbox page listing markdown files; create and edit inbox notes; non-inbox notes read-only.
- Boards (folders with a `.board` marker) as read-only card overviews; see [boards.md](boards.md).
- Markdown reader with clickable wiki links (title or filename stem, case-insensitive; path-like targets stay case-sensitive).
- Full-text vault search (SQLite FTS5).
- HTTPS remote sync: commits all local vault changes; integrates remote via fast-forward or auto-merge with conflict sidecars. Runs on the sync button and automatically on note writes, boot, and foreground return — always foreground work, never a background scheduler.
- R2 binary downloads with a downloaded-binaries tile in sync settings.
- Floating shell chrome with a menu and sync status dot. The menu is a drawer from the side of its
  button; it closes on a scrim tap, Back or a swipe to that edge, and opens only by the button.

## Workspaces and the title bar

A workspace is a noteflow or a [Board](boards.md). Home, the inbox page, the reader and the editor
name the active one in a title that stays put while the content scrolls.

- Tapping the name leads to that workspace's Home. On Home already, a noteflow returns to the
  current week and a Board scrolls to the top.
- With two or more workspaces the title has a ▾ that lists them, noteflows first, and a horizontal
  swipe over the title goes to the next or previous one, stopping at both ends. Switching from a
  note leads to Home. On the inbox page, switching to another noteflow stays there and shows its
  inbox from the top; a Board, and the name of the current noteflow, lead to Home.
- In the editor each of these is a way out, so with unsaved text it asks what
  [Back](#leaving-the-editor) asks.
- Title, Back and edge fades belong to the screen and are drawn with it (`ShellScreen`), so opening
  or leaving a screen is one change of picture. Only the menu and the compose pill stay put.
- Content fades into the page behind the title, in one long curve without a solid bar or an edge.
  The fade stretches with the first 32 dp of scrolling, so at rest nothing on the page is dimmed.
  An inbox selection brings its own solid bars instead.
- A notification, and a link to a week file, activate the noteflow they belong to.

### Leaving the editor

With unsaved text, Back (button or system) and the workspace title ask "Save changes?": Save, Discard
(drops the text and its draft) or Cancel. After Save or Discard the user ends up where they were
going; if saving fails they stay, and the switch is forgotten. Without changes leaving is immediate,
and while a save runs it does nothing. The menu does not ask: it opens on top of the editor, which
keeps its text.

Saving is one change of picture: from the editor to the note with its new text. Until then the
editor does not move: the keyboard stays up, no message appears, and the button says "Saving…" only
when the save takes long enough to notice (300 ms). A failed save shows its message there.

## Noteflow Home and the inbox page

Each screen has one job: Home is for reading the week, the inbox is for working through what came
in.

- One **week header** names the shown week (`This week`, `Last week`, `3 weeks ago`, `Next week`,
  …) with its date range, today's place in it and the previous/next arrows. The date column has no
  heading of its own. Outside the current week a **Today** button before the arrows returns to it;
  the arrows do not move.
- A noteflow's Home starts with the **Inbox**, then the week. The Inbox line shows how many rows
  the inbox holds, is muted without a number when there are none, and keeps its height whatever it
  shows. While the inbox is not read yet it shows no number and no rows.
- Under the line are at most three rows, for looking at: due reminders first (latest due first),
  then notes and unread dated notes (newest first), then actions and rows without a time. Reminders
  take at most two places while there is anything else. A row shows the age dot, the title on one
  line, the date and the kind. A tap opens what it is about, and Back returns to Home. Nothing is
  selected here. A row that arrives while the week is scrolled into view does not move it.
- Home shows no dated-folder links and no `.flow` links.
- The line opens the inbox page. It has Back, the menu, the compose pill and pull to sync. It has
  the workspace title like any other screen; its own name is a heading above the rows, where Home
  has the line that leads to it.
- A note saved from the pill on Home raises the count.
- A week opened from an inbox row shows on Home; Back returns to the inbox.
- An empty inbox shows "All clear" in the middle of the page. It fades in only when the last row
  leaves while the page is open. An inbox that is not read yet stays blank.

### Selection

A row's age dot or a long press starts a selection; while it lasts a tap on a row toggles it, and
rows of the other kind are dimmed. Close and the count take the title's place, and the actions take
the compose pill's place, with their names under them. Title, buttons and pill are hidden, and the
rows do not move. Back or close ends the selection. Delete asks first, as it cannot be undone here.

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
- **A share always lands where the pill is visible**: it pops out of search (the pill drives the query there) and leaves a Board for the last noteflow (a Board has no pill), and leaves the user in place on Home, the inbox or a note reader. It ends an inbox selection, which hides the pill.
- If the workspace is not set up yet, the share waits and is delivered once setup completes; it is not persisted across process death.
- `MainActivity` is `singleTask`, so a share reuses the single existing instance instead of building a second composition root. Consequence: **Back after a share returns to the launcher**, not to the sharing app.

## Compose pill focus

A completed inbox-note save releases the field's focus and lets the keyboard go — for every note, not only shared ones. A failed save keeps focus so the error can be fixed in place.

The pill rides on its own keyboard only. One that another field leaves behind, such as the note editor's, closes over it.

## Search entry

At rest the compose pill only writes a note. Search has its own round button to its left.

- Tapping it focuses the field and raises the keyboard, with a previous term selected.
- In search the pill shows back and clear. Results follow the typing; the keyboard's search key only hides the keyboard.
- Returning from a result keeps the term and results and leaves the keyboard down.
- Leaving search releases focus, so nothing lands in the draft unnoticed. The draft survives a search untouched.

## Selecting text → new inbox note

Text in the note reader (title and body) and the week columns on Home is selectable by long-press. Controls are not: inbox rows, navigation, headers, index and link cards.

The selection menu offers **New inbox note** (not while a Board is active), Copy and Select all. New inbox note puts the selection in the compose pill and **never saves by itself**; the clipboard is left as it was.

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
rows offers **Mark done**; a selection holds only one of the two kinds. Marking a dated note done appends ✅ to its first H1, or adds
`# <file name> ✅` below any frontmatter. It refuses a note that changed since it was listed, and one
with a Setext title.

Marking an action or reminder done strikes its token as `@~~…~~` in the note that holds it, whether
or not that note is editable, and changes no other byte. The token is found again by its line, then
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
| Vault sync | User taps sync, **any note write** (inbox create, editor save, inbox delete), **boot**, **foreground return**, **leaving the app**, or **network restored** | All safe local changes | FF when behind; auto-merge on divergence | Yes, with retry |

**Sync moments.** App boot and every foreground return start a vault sync at once, the same code
path as the button, with coalescing so rapid triggers collapse to one follow-up. Note writes are
bundled and leaving the app delivers them; see
[sync-hardening-and-recovery.md](sync-hardening-and-recovery.md#delivery). Automatic syncs show
**no toasts**: the shell dot, the menu status line and the sync screen carry the detail.
Boot's sync waits until launch has settled and one frame has been drawn, keeping Git and network work
off the startup path ([boot-optimization.md](boot-optimization.md)); the first `ON_START` of the
process is boot's, so it does not sync twice.

Delivery uses WorkManager, so it continues after the app is left.

Vault sync auto-merges diverged histories with conflict sidecars.

## Shell sync indicator

A fixed dot on the hamburger; the button never moves or changes shape. The first matching rule wins,
and the menu's top line spells it out ([SyncDot.kt](app/src/main/java/com/eskerra/go/core/model/SyncDot.kt)).

| State | Dot |
| --- | --- |
| No remote configured | none |
| The user has to act (token, unsafe path, manual repair) | red |
| Something open and offline, or an attempt failed | yellow |
| Something open, 15 s past its planned push | yellow |
| Something open, within that margin | none |
| Everything confirmed | none |

No dot means: equal to GitHub at the last check, whose time the menu shows. Opening the app requests a
check, so a failed fetch turns yellow even with nothing to push. Loading spinners elsewhere appear
only after 300 ms.

## Sync branch alignment

Configured sync branch, local checkout, and `origin/<branch>` must stay aligned for manual sync. See [sync-branch-alignment.md](sync-branch-alignment.md).

## Explicitly out of scope

- Multi-workspace support.
- Automatic merge/rebase/conflict-resolution UI.
- SSH remotes.
- iOS.
