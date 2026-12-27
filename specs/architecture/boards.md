# Boards

A Board is a folder with a `.board` marker, shown as cards of the notes directly in it. Studio owns
the contract: `specs/features/board.md` in notebox. Go only shows Boards and writes nothing.

## Contract

- Marker: `.board`, else `.noteboard`, else `.noteground`; a regular file with exactly that name.
- Never a Board: the vault root, an excluded folder, and a folder that also holds `.flow`.
- Cards: `.md` notes directly in the folder. Subfolders do not count.
- The marker may hold `{"version": 1, "customOrder": ["name.md"]}`. Unknown and repeated names are
  skipped; notes that are not listed follow by file name. An empty marker is valid. An unreadable
  one gives title order and a message.
- `color` in a note's frontmatter tints its card: 16 fixed keys, anything else is a plain card.

## Behavior

- A Board is a workspace beside the noteflows: while it is active it is Home, with its name in the
  title bar. It has no inbox. See "Workspaces and the title bar" in [app-contract.md](app-contract.md).
- At the bottom there is only the search button, on the Board and in notes opened from it. Nothing
  there starts a note: the selection menu has no **New inbox note**, and a link to a missing note
  shows "Note not found".
- Two columns. Search covers file name, title and snippet. Sorting: Custom when the marker holds an
  order (then the default), Title and Modified. Search, sort and position last while the app runs.
- An open Board follows the note registry and reloads after a sync. The reload is needed because a
  new `customOrder` changes no note. A Board that is not shown reads nothing.
- The app starts on the Board that was active. If that Board is gone, it opens the last noteflow.

## Dates

Git keeps no file times, so after a clone or pull they are wrong. A card's date is the earlier of
the file time and the last commit of its content. History is read in the background when a Board
opens and kept in memory per file revision, and never before launch has settled. Until then a card has no date and Modified uses the file
time. A note that is not committed keeps its file time.

## Cost

Discovery starts after launch has settled and a frame was drawn. It checks for markers only in
folders the registry knows and does not walk the vault; a Board without direct notes is therefore
listed from its first note on. The risk is one marker check per note folder: measure that on a large
vault. Opening a Board reads the first 16K characters of its notes for the color, also on a start
on that Board. Such a start counts as ready after at most 400 ms: without a stored note registry
the cards wait for a scan, which itself waits for the launch to settle.

## Differences from Studio

Not in Go: creating, editing, coloring and reordering notes, making or moving to a Board, tags on
cards, Board-tinted wiki links and the Board link above a note.
