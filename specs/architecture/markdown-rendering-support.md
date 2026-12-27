# Markdown rendering support

What the read-only views show of the constructs that desktop Eskerra knows. The goal is support in
Android style, not pixel parity. Desktop (`notebox`) is the reference for syntax and rules. Nothing
here writes to the vault, and no view adds editing interaction.

## Supported

| Construct | Behaviour | Where |
| --- | --- | --- |
| GFM, wiki links, relative links, callouts | Callouts have a type icon and inline formatting in the title | all vault views |
| `==highlight==`, `%%muted%%` | Exactly two delimiters; literal in code | all vault views |
| Task list boxes | Read-only checkbox | all vault views |
| `<sub>`, `<sup>`, `<u>`, `<br>` | Inline only; other HTML stays literal | all vault views |
| `::today-section::` | Divider | all vault views |
| Tables | Cells wrap; the table scrolls sideways | all vault views |
| `![[image]]` | Bare name: `Assets/Attachments`; path: relative to the note | all vault views |
| Date and action tokens | Pills; struck tokens show as done | reader, Home |
| `#tag` | Pill with the configured name and color | reader, Home |
| Prices and `$total()` | Stickers in list items only | reader, Home |
| Lone `http(s)` line | Link preview card | reader, Home |
| Other bare `http(s)` URL | Short link: host and the start of the path (`github.com/someone/…`) | all vault views |
| `layout: Visual index` / `Descriptive index` | Top-level lone wiki-link bullets become cards | reader only |

In the reader, a blank line (or several) between two blocks shows as one line of white space, as high
as a line in the editor. Blank lines inside a block (loose list items, callout and quote bodies) do not.

Inbox detail is a deliberately limited renderer: no pills, previews or cards.

A short link opens the whole URL, and copying all of it gives the whole URL. The host is never cut; a
URL without a readable host, or with user info, shows in full. A URL written as a link's label and a
URL in code stay as written.

## Settings

Read from `appSettings` in `.eskerra/settings-shared.json`, never written by the renderer:
`formatting.locale`, `formatting.priceStickers`, `formatting.priceCurrencies`, `tags.definitions`,
`editor.linkPreviews.enabled` and `editor.linkPreviews.blockedDomains`, plus the legacy
`linkSnippetBlockedDomains`. They are read after the first composition and again on resume. An empty
currency list follows the locale, as on desktop.

## Link previews and the network

A preview fetches the linked page when its card is composed, so opening a note can contact the sites
it links to. Nothing is fetched until the settings are read. Results are cached in the app cache
directory: seven days, or one hour after a failure. A request is limited to eight seconds and 1.5 MB.

## Differences from desktop

- Action pills show the workspace slug, not its display name.
- A lone URL is recognised per paragraph line, so a URL in a table cell or heading gets no card.
- Embeds resolve without an attachment index.
- Note embeds (`![[Note]]`) show as `!` followed by a link.

## Not supported

Mermaid, code syntax highlighting, emoji toggles and the frontmatter property editor.
