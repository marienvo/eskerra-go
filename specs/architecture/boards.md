# Boards

A Board is a folder with a `.board` marker, shown as cards of the notes directly in it. Studio owns
the contract: `specs/features/board.md` in notebox. Go shows Boards, and creates and edits
their notes. It never writes the marker.

## Contract

- Marker: `.board`, else `.noteboard`, else `.noteground`; a regular file with exactly that name.
- Never a Board: the vault root, an excluded folder, and a folder that also holds `.flow`.
- Cards: `.md` notes directly in the folder. Subfolders do not count.
- The marker may hold `{"version": 1, "customOrder": ["name.md"]}`. Unknown and repeated names are
  skipped; notes that are not listed follow by file name. An empty marker is valid. An unreadable
  one gives title order and a message.
- `color` in a note's frontmatter tints its card: 16 fixed keys, anything else is a plain card. The
  app is dark, so a card has a dark variant of the color, with the same hue and light text.

## Behavior

- A Board is a workspace beside the noteflows: while it is active it is Home, with its name in the
  title bar. It has no inbox. See "Workspaces and the title bar" in [app-contract.md](app-contract.md).
- Its tabs are Home (the Board), Recent and More, where search covers the whole vault.
- The Board shows its cards in two columns and has no search or sorting of its own. First come the
  notes the marker does not list, last changed on top, so that a new note is in sight; then the
  marker's order. Studio puts unlisted notes last. The position lasts while the app runs.
- **Recent** shows the cards that were opened last on this device, in one column, at most 50 per
  Board. A new note counts as opened. The list is kept in app storage, never in the vault, and a
  note that is deleted, renamed or moved drops out.
- The compose pill, "New board note...", is on the Board, on Recent and in notes. It works like the
  inbox pill and writes a note directly in the Board's folder. Every Board has a draft of its own.
  A share never goes there: it opens the last noteflow.
- Every note directly in a Board can be edited. The editor shows the whole file, frontmatter and
  `# ` included, and changes nothing that was not typed. If the note changed elsewhere meanwhile, the
  first save only says so; a second one replaces that version.
- An open Board follows the note registry and reloads after a sync. The reload is needed because a
  new `customOrder` changes no note. A Board that is not shown reads nothing.
- The app starts on the Board that was active. If that Board is gone, it opens the last noteflow.

## Dates

Git keeps no file times, so after a clone or pull they are wrong. A card's date is the earlier of
the file time and the last commit of its content. History is read in the background when a Board
opens and kept in memory per file revision, and never before launch has settled. Until then a card has no date and its
place follows the file time, so cards may move once. A note that is not committed keeps its file time.

## Cost

Discovery starts after launch has settled and a frame was drawn. It checks for markers only in
folders the registry knows and does not walk the vault; a Board without direct notes is therefore
listed from its first note on. The risk is one marker check per note folder: measure that on a large
vault. Opening a Board reads the first 16K characters of its notes for the color, also on a start
on that Board. Such a start counts as ready after at most 400 ms: without a stored note registry
the cards wait for a scan, which itself waits for the launch to settle.

## Differences from Studio

Not in Go: coloring and reordering notes, making or moving to a Board, tags on
cards, Board-tinted wiki links and the Board link above a note.
