# ember-demo

A standalone Scala.js showcase application for the Ember editor, structured like the demo in
`scalajs-ui`: navigation, real UI components, sample documents, and viewport windows. **Not
published** — an application, not a library.

The demo links the **local Ember modules** directly; it needs neither a checkout of the neighbor
repository nor a prior release of Ember. Only Scala EE UI (`scala-ee-ui-browser`, `scala-ee-ui-ssr`,
`scala-ee-ui-browser-viewport`) is resolved as published Maven artifacts.

## Running it

Prerequisites: a JDK, sbt, and Node.js.

From the repository root:

```bash
npm --prefix ember-demo run dev
```

This runs `sbt --server "ember-demo/fastLinkJS"` and then starts
[http://127.0.0.1:4200](http://127.0.0.1:4200). No `npm install` is needed for a normal start —
the small build/server scripts only need Node.js itself.

Alternatively, split into two terminals for a faster edit loop:

```bash
sbt --server "~ember-demo/fastLinkJS"
```

```bash
npm --prefix ember-demo run serve
```

Reload the page after a Scala build; CSS is served directly from the repository on every load.
`EMBER_DEMO_PORT` sets a different port.

## Examples and controls

- **Write an article** — headings, text formatting, quotes, a numbered list and a link.
- **Notes & lists** — nested lists with indent/outdent.
- **Code & media** — a Scala code block with syntax highlighting, an image from the repository,
  and a divider. The "Code" entry of the toolbar opens language selection: create a block with a
  language, change the language, or lift a code block back to text.
- **Empty document** — a genuinely editable blank page.
- **Word-Dokument** — the Word editor (`ember-document-control`) with pages, over a short German sample document: styles
  and character formatting, numbered headings and a multilevel list, a table with a table style and a merged row, Find
  and Replace (Ctrl+F, Ctrl+H, F3), the browser's own spell check (two typos on purpose), the ruler, the status bar
  with the switch to the flow view and the zoom; a header and a footer with
  "Seite X von Y", a table of contents, a footnote, a cross-reference and a date field, a comment and two tracked
  changes with the reviewing pane, and a section of its own with line numbers, a floating picture
  (`dev/landscape.svg`), a text box and automatic hyphenation. The JavaFX demo shows the same
  document (`shared/scala-3`, `WordSample`). Its commands are in the ribbon ([`ember-ribbon`](../ember-ribbon/README.md)), and only
  there: with the mouse, or with `Alt+F10` and the key tips. **Datei** holds the demo's own groups, as an application would add
  them: it opens and saves DOCX files, which stay on the computer, and prints (`WordFile`); the templates and the AutoCorrect
  options stand on the same tab. The caret in a table, a click on a picture or a header one edits bring their tabs, and
  Insert Link, Picture from Address, Alt Text, Insert Table and Table Properties are dialogs of the ribbon. A selected picture has
  its frame with handles to size, turn and crop it, a floating one is dragged over the page, a table under the pointer has
  its move, resize, row and insert handles, and both have a context menu ([`ember-browser-handles`](../ember-browser-handles/README.md));
  the sample has a picture turned and cropped. Their commands stand on the picture's tab (Zuschneiden with the size, the
  menu Drehen under Anordnen, Bild und Größe zurücksetzen under Bild) and on the table's (the menu Auswählen). Below 960 px
  of its width the ribbon is one line under the tabs, and its menu at the strip's end switches between the classic ribbon
  and the line. The page is mounted in the browser after hydration, so the Pages build renders
  its heading and not the editor; leaving the page keeps its document and view, not its history.
- **E-Mail** — a mail composer: the same editor without pages under the mail ribbon (`DocumentRibbon.mail`), one line of
  one tab without a strip, no higher than a toolbar's row, over a short message with a table (`shared/scala-3`,
  `MailSample`, which the JavaFX demo shows too). The arrow after a group opens all of it, "…" what the line has no room
  for, and with the caret in the table the line ends in the table's chip. Leaving the page keeps the message.

Navigation uses hash-route links, including browser back/forward. Each example keeps its
document, selection and undo history across navigation. Reloading the page discards changes —
there is no backend and no autosave. JSON and Markdown can be downloaded from the source view.

The toolbar of the Markdown examples groups history, font, paragraph, lists and insert actions. Active formats are shown;
unavailable actions are disabled. Keyboard: one tab stop for the toolbar, arrow keys/Home/End
between its actions; Ctrl+Z / Ctrl+Shift+Z drive undo/redo. Inside the editor, Tab indents lists
and code; Escape then Tab leaves the editing surface.

Links and images are edited in ordinary `Viewport.WindowConf` windows. Selection and focus are
preserved across opening/closing. Addresses are checked against the Ember policies. Images can be
edited by URL, alt text, title and width. File uploads need an application service and are not
wired up in this local demo.

Other features: light/dark, reading mode, reset with confirmation, and a toggleable live view for
Markdown, JSON, HTML and the document tree. On narrow screens, navigation and toolbar stay
horizontally scrollable, and the source view moves below the editor.

## Format limits

The Markdown examples use the native CommonMark profile, not an extended Markdown dialect. Tables and raw HTML
are not part of this example profile. Image widths are preserved in the document and in JSON. The Word page uses
the Word profile; its value is Ember JSON.

## Build and CI

```bash
npm --prefix ember-demo run build       # fastLinkJS build
npm --prefix ember-demo run build:full  # fullLinkJS build
npm --prefix ember-demo run verify      # full build + Playwright tests
```

The published showcase lives at
[anjunar.github.io/scala-ee-ui-ember](https://anjunar.github.io/scala-ee-ui-ember/). Every push to
`master` builds the optimized application, checks it under its real subpath (`/scala-ee-ui-ember/`),
and then publishes the Pages artifact. Pull requests build and check the same artifact without
publishing it — a pre-rendered HTML page in Node, hydrated in the browser.

With the Word page, its ribbon and DOCX the optimized bundle is about 12.6 MB, 1.8 MB compressed. The demo is not one of the profiles
whose sizes the build measures against a budget.

## Related modules

- [`ember-standard`](../ember-standard/README.md), [`ember-toolbar`](../ember-toolbar/README.md), [`ember-code-highlighting`](../ember-code-highlighting/README.md) — the feature set this demo assembles.
- [`ember-document-control`](../ember-document-control/README.md), [`ember-page`](../ember-page/README.md), [`ember-ribbon`](../ember-ribbon/README.md) — the Word editor, its pages and its ribbon.
- [`ember-integration`](../ember-integration/README.md) — the separate, unpublished browser test harness (not a demo).
