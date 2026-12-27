# Eskerra Go app contract

Product behavior and boundaries for the native Android app. Non-obvious rules that code alone does not express belong here.

## Core capabilities

- Git-first workspace setup (one workspace per install).
- Clone from `file://` or sanitized `https://` remotes; vault sync for HTTPS remotes only.
- Inbox list from markdown files; create and edit inbox notes; non-inbox notes read-only.
- Markdown reader with clickable wiki links (title or filename stem, case-insensitive; path-like targets stay case-sensitive).
- Full-text vault search (SQLite FTS5).
- HTTPS remote sync: commits all local vault changes; integrates remote via fast-forward or auto-merge with conflict sidecars. Runs on the sync button and automatically on note writes, boot, and foreground return — always foreground work, never a background scheduler.
- R2 binary downloads with a downloaded-binaries tile in sync settings.
- Floating shell chrome with a menu and sync indicator.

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
- **A share always lands where the pill is visible**: it pops out of search (the pill drives the query there), and leaves the user in place on the inbox or a note reader.
- If the workspace is not set up yet, the share waits and is delivered once setup completes; it is not persisted across process death.
- `MainActivity` is `singleTask`, so a share reuses the single existing instance instead of building a second composition root. Consequence: **Back after a share returns to the launcher**, not to the sharing app.

## Compose pill focus

A completed inbox-note save releases the field's focus and lets the keyboard go — for every note, not only shared ones. A failed save keeps focus so the error can be fixed in place.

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

Selecting inbox notes offers delete, snooze and, with more than one Noteflow, **Move to
workspace**: the file is renamed into that Noteflow's `Inbox/`, byte for byte. A taken name gets a
numeric suffix, so nothing is replaced. Links inside the note are not rewritten. Selecting other
rows offers **Mark done**; a mixed selection offers none of these. Marking a dated note done appends ✅ to its first H1, or adds
`# <file name> ✅` below any frontmatter. It refuses a note that changed since it was listed, and one
with a Setext title.

Marking an action or reminder done strikes its token as `@~~…~~` in the note that holds it, whether
or not that note is editable, and changes no other byte. The token is found again by its line, then
by its position among equal tokens; if that is not certain, nothing is written and the row stays
selected. All marks in one note are one write under the shared Git mutex. Order: oldest first; a missing time
sorts on top; then file name (numeric, ignoring case) and path. A row shows the title, a snippet
without frontmatter or Markdown syntax, a relative date and its kind (🗒️ note, 📬 dated note, ‼️ action, 🔔 reminder).
A dated row is titled after its folder.

Inbox cold start may show the last cached inbox list briefly while the workspace rescan runs in the background (see [boot-optimization.md](boot-optimization.md)).

## Git write and sync channels

All JGit mutations share one process-wide mutex. Details: [sync-hardening-and-recovery.md](sync-hardening-and-recovery.md).

| Channel | Trigger | Staged paths | Integration | Push |
| --- | --- | --- | --- | --- |
| Vault sync | User taps sync, **any note write** (inbox create, editor save, inbox delete), **boot**, or **foreground return** | All safe local changes | FF when behind; auto-merge on divergence | Yes, with retry |

**Sync moments.** Note writes, app boot, and every foreground return always start a vault sync — the
same code path as the button, with coalescing so rapid triggers collapse to one follow-up. Automatic
syncs fail **silently**: the `"!"` shell badge and the sync screen carry the detail; there are no
toasts. Trigger rules (coalescing, blocked preflight, mutex contention) are in
[sync-hardening-and-recovery.md](sync-hardening-and-recovery.md#automatic-vault-sync-triggers).
Boot's sync waits until launch has settled and one frame has been drawn, keeping Git and network work
off the startup path ([boot-optimization.md](boot-optimization.md)); the first `ON_START` of the
process is boot's, so it does not sync twice.

All of this is foreground work tied to user actions, never a background scheduler.

Vault sync auto-merges diverged histories with conflict sidecars.

## Shell sync indicator

One badge slot on the hamburger carries the whole sync story, and it never changes size — the pending-change count, the `"!"` after a failure, and the spinner all occupy the same 16×16 dp `Badge` inside the existing `BadgedBox`, so nothing shifts as the state changes. While a sync runs, the spinner **replaces** the count; the count returns when the spinner stops.

- The spinner is drawn ([SyncSpinner.kt](app/src/main/java/com/eskerra/go/feature/sync/SyncSpinner.kt)), not a rotated asset: every coordinate derives from the draw scope's `center` and one radius, and rotation uses `rotate(pivot = center)` rather than `Modifier.graphicsLayer { rotationZ }`, whose pivot is the layer's center and drifts when the composable is not perfectly square. A rotated vector icon wobbles because its drawn centroid is not its viewport center; that wobble is the reason this composable exists.
- Spinner visibility is held for a minimum duration (`holdTrueAtLeast`) so a sync that finishes in 200 ms does not flash it. The hold is a Flow operator, not a UI timer, so it is unit-testable with virtual time.

## Sync branch alignment

Configured sync branch, local checkout, and `origin/<branch>` must stay aligned for manual sync. See [sync-branch-alignment.md](sync-branch-alignment.md).

## Explicitly out of scope

- Multi-workspace support.
- Automatic merge/rebase/conflict-resolution UI.
- SSH remotes.
- iOS.
