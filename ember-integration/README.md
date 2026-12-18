# ember-integration

The browser test harness for the Ember editor. **Not published** — it exists to run the actually
linked application in real browser engines, not to ship as a library.

| | |
| --- | --- |
| sbt ID | `ember-integration` |
| Scala package | `ember.editor.integration` |
| Dependencies | every library module: `core`, `rich-text`, `list`, `link`, `code`, `table`, `code-highlighting`, `image`, `history`, `markdown`, `json`, `html`, `ui`, `browser`, `browser-support`, `clipboard`, `forms`, `toolbar`, `standard`, the Word profile's modules with `document-control`, `page`, `browser-review`, `docx`, `ribbon` and `icons` |

## Why it exists

Many unit-level tests use a DOM stub, and stubs don't provide a trustworthy IME/selection engine.
This module runs the **actually linked** Scala editor in Chromium, Firefox and WebKit, so a green
run here means the Ember engine and the UI runtime work together in the same bundle, real
keystrokes reach the model, and disposal cleans up both.

## Running it

```bash
sbt --server "ember-integration/fullLinkJS"
cd ember-integration/browser
npm ci
npx playwright install chromium firefox webkit
npm run verify
```

`npm run verify` runs in two stages:

| Step | What it proves |
| --- | --- |
| `test:server` | The module loads in a server process without touching `window` or `document` — a prerequisite for SSR. |
| `test:browser` | The full chain, in three real engines. |

Both abort loudly without a prior link, rather than running against a stale build. **The link must
be `fullLinkJS`.** The server reads from `target/ember-browser-tests/`; `fastLinkJS` writes to
`target/ember-browser-tests-fast/`, which the harness never looks at, and it fails loudly when
**no** output exists — a stale one looks identical to a current one.

### Firefox on Windows

The Firefox build bundled with Playwright fails to launch on some Windows machines
(`browserType.launch: spawn UNKNOWN`), due to a missing private side-by-side assembly
(`mozglue`) that Windows refuses to resolve even though the file and its manifest are present. A
regularly installed Firefox of the same version starts fine, so the problem is specific to the
bundled build, not the project or the machine. The workaround is to point Playwright at the
installed Firefox instead, over WebDriver BiDi rather than Juggler:

```bash
EMBER_FIREFOX_CHANNEL=moz-firefox npm run test:browser
```

CI runs under Linux against the bundled build, which stays the canonical target browser.

## Suites

| File | Checks |
| --- | --- |
| `identity.spec.mjs` | The full chain: DOM event → command → transaction → commit → projection, plus disposal and the error sink. |
| `text-splice.spec.mjs` | `spliceText` from `ui-core`: UTF-16 offsets, DOM text-node identity, and that an unchanged value triggers **no** write. |
| `move.spec.mjs` | `Runtime.move`: element and list identity, synchronized logical/DOM child lists, rejected operations without side effects. |
| `projection.spec.mjs` | The keyed `DocumentView`: DOM identity across text edits and moves, the scope of writes, and that SSR and the browser produce the same initial output. |
| `editor-hydration.spec.mjs` | Claiming a server-rendered page, including content typed before the script ran. |
| `selection.spec.mjs` / `focus.spec.mjs` | The position mapping table in both directions; focus scope across iframes and Shadow DOM. |
| `editing.spec.mjs` / `native-input.spec.mjs` | Real key events through `beforeinput`/`input`, including engine-specific quirks. |
| `composition.spec.mjs` / `mutation-race.spec.mjs` | IME composition protocol; recovery from mutations the editor didn't cause. |
| `clipboard.spec.mjs` / `drop.spec.mjs` | Copy/cut/paste and drag/drop, including MIME fallback and confirmed cut. |
| `media.spec.mjs` / `multipart.spec.mjs` | The upload pipeline, including a no-JavaScript multipart submission. |
| `table-editing.spec.mjs` | Table typing, structural commands, Tab/Escape, drag-to-select cells. |
| `code-highlighting.spec.mjs` | Syntax highlighting as a pure view decoration. |
| `toolbar-a11y.spec.mjs` | Toolbar/dialog accessibility: mouse, keyboard, focus management, Forced Colors, Reduced Motion. |
| `nojs-form.spec.mjs` / `source-form.spec.mjs` | The form field with JavaScript disabled, and in source mode. |
| `profiles.spec.mjs` | Three independently linked profile applications (text, markdown, standard) under `/profile?name=...`. |
| `document.spec.mjs` | The Word profile (WL2): `DocumentSample` in `ember-document`'s views, every block's and run's computed style against `DocumentLook`, margins that add up, and a style change that reaches every paragraph and neighbour. |
| `page-view.spec.mjs` | The page view of `ember-page` (WL5) at `/pages`: the seeded documents of the JavaFX page view's tests over pages, typing, Enter, deleting and undo across a page edge, a list, a table with repeated header rows and a quote over pages, sections that start a new page, a style that lays all text out again reaching the skipped pages through the idle sweep, a font that arrives after the first layout seen by its probe (F-WL5P-15); every test ends with the pages equal to a fresh layout. |
| `page-stories.spec.mjs` | Headers, footers, notes and fields on pages (WL6): a footnote at the foot of the page of its reference and moving with it to the next page, a header on every page with that page's number, live on one page and hidden from assistive technology on the others, made live on another page by a double click, a header taller than its margin moving the body down, an endnote after the last block, the notes after the body in the continuous view, a table of contents that shows the pages of its headings and follows them, a line in the middle of the gap between columns and gone again; every test ends with the pages equal to a fresh layout. |
| `page-input.spec.mjs` | Input over page edges in the page view (WL5.4c, 5.7.4 of the plan): a composition at both sides of an edge holds the pages until it ends and is one step of history, one that outgrows its page, the key of an input method over a selection across the edge, a lost `compositionend`, other blocks the browser wrote into put back, native input read back over both parts, the last line of a justified part, a triple click, presses beside the text. |
| `page-keys.spec.mjs` | Keys, the clipboard, the mouse and tabs over page edges in the page view (WL5.4c): Left, Right, Home, End, Down and Up across an edge, Shift selections, typing over pages and undo, select all, copy and cut over whole pages and paste back, a paragraph that grows and shrinks over its edge, bold over both parts, a click in each part, Shift+click and drags over an edge and over two pages, a tab in each part at a stop of its column, no heading last on a page, table rows not divided. |
| `page-print.spec.mjs` | The page view at a zoom and in print (WL5.4d): at 150 %, 75 % and 200 % the pages equal a fresh layout at the same zoom and no part leaves its body, and at 100 % again the layout is the one before; typing and a tab at an edge at 150 %; in print media every page box is one sheet, stacked without gaps, with the parts where they are on screen (not in Firefox, which Playwright cannot switch to print media); to PDF in Chromium one sheet a page at the page size, also from 150 %. |
| `document-editor-pages.spec.mjs` | The Word profile's editor with the page module's addition (WL5.5): it starts with pages or the continuous surface and switches between them with the selection, the focus and the history kept (typing on both sides of a switch is one step of the history), the section break a line with its name on the continuous surface only, the toolbar working over either view; the status bar shows the page of the selection, the words (counted again after typing) and the language, its view buttons switch, and its zoom (Word's steps on the buttons, any value on the slider) scales the pages and stays over a switch; the Layout group turns the page, sets the margins and inserts breaks, its dialog applies, each a step of the history; the ruler stands over the caret's page, its markers set the indents, a click adds a tab stop, a stop dragged off goes away, it scales with the zoom and is gone on the continuous surface; the Header & Footer and References groups (WL6): Header opens the header on every page, a page number "Page X of Y" shows each page's own, Close goes back to the caret in the body, Insert Footnote puts a numbered note at the foot of the page and undo takes it away; with FlowOnly no pages, no switch, no Layout group. |
| `ribbon.spec.mjs` | The ribbon over the same editor, on `/ribbon` (`RibbonFixtures`; docs/RIBBON-PLAN.md, 13.8): no toolbar in the page; every control of every tab met with the arrow keys, its role and its name against the golden list the JavaFX ribbon's tests walk too; the layouts at eleven widths against the solver; a click that leaves the focus and the selection in the document, a press beside a popup that reaches what it is on, a field that takes the focus and gives it back with the document's selection painted meanwhile; Alt+F10, Ctrl+F6, Ctrl+F1 and the key tips; popups at the viewport's corners, the table grid, the swatches; the tabs of a table, a picture and a header; copy and paste by the buttons with the permission (Chromium) and refused; the screen tip, forced colours (Chromium), a page with a stylesheet of its own. |
| `ribbon-line.spec.mjs` | The ribbon's single line (RB4; docs/RIBBON-PLAN.md, 8.1 to 8.3, 6.4): what the line shows at a series of widths against `SingleLine`, `Auto` at 960 px of the ribbon's own width and the ribbon's menu, the line's keys and key tips, the group's arrow and "…", popups that fit the window, the mail ribbon of one tab (`/ribbon?base=mail`) against its golden list, its chips, a strip too narrow for its tabs. |
| `handles.spec.mjs` | The handles of pictures and tables on the Word editor's pages, on `/handles` (`HandleFixtures`; docs/WORD-LEVEL-PLAN.md, appendix X): a picture's frame with eight named handles and the rotate handle; a corner keeping the ratio, Shift freeing it, a side changing one side, each drag one step of history; the rotate handle in steps of 15 degrees with Shift; the keys that resize, turn and leave; crop mode from the context menu with its handles and keys; a floating picture dragged to the margin and snapped there, moved by the arrows; a table's move, resize, row edge and "+" handles; the table's context menu and Shift+F10; the handles at a zoom of 150 %. |

`text-splice` and `move` deliberately do not duplicate the neighbor UI project's own suite — that
suite covers the same contracts JVM-side; what it cannot cover is **DOM node identity**, an `===`
comparison on real DOM objects that a newly created text node would fail, taking the caret,
selection and any running IME input down with it. The no-op contract ("identical text produces no
mutation") is checked with a `MutationObserver` — the only honest witness, since it also sees a
write that sets the same value.

## What a browser test cannot answer either

A real input method. Real device/IME/screen-reader acceptance requires a manual test with a
documented device result and is outside what any automated suite — synthetic or real-keyboard —
can certify.

## Related modules

- [`ember-browser`](../ember-browser/README.md), [`ember-browser-support`](../ember-browser-support/README.md) — the input pipeline exercised here.
- [`ember-standard`](../ember-standard/README.md), [`ember-toolbar`](../ember-toolbar/README.md), [`ember-forms`](../ember-forms/README.md) — the feature set assembled into this harness.
- [`ember-demo`](../ember-demo/README.md) — the separate, user-facing showcase application (not a test harness).
