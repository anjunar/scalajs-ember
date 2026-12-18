# Scala EE UI Ember

A headless-first rich-text editor engine for Scala.js. One immutable document drives server-rendered HTML and a
hydrated editor in the browser; there is no `contenteditable` command layer underneath.

| Version | Platform | Scala | License |
| --- | --- | --- | --- |
| 2.0.0 | Scala.js | 3.9 | MIT |
| 2.1.0 | Scala.js; the headless modules also on the JVM; a JavaFX editor (JVM) | 3.9 | MIT |
| 3.0 (first published in 3.5.0) | as 2.1, now as `com.anjunar:scala-ee-ui-ember-*` ([migration guide](docs/MIGRATION-3.0.md)) | 3.9 | MIT |
| 3.1 (first published in 3.5.0) | as 3.0, with headers, footers, notes, fields and the table of contents on pages ([moving from 3.0](docs/MIGRATION-3.1.md)) | 3.9 | MIT |
| 3.2 (first published in 3.5.0) | as 3.1, with comments and tracked changes in both editors and in DOCX ([moving from 3.1](docs/MIGRATION-3.2.md)) | 3.9 | MIT |
| 3.3 (first published in 3.5.0) | as 3.2, with line numbers, hyphenation, floating pictures, text boxes and rows across pages ([moving from 3.2](docs/MIGRATION-3.3.md)) | 3.9 | MIT |
| 3.4 (first published in 3.5.0) | as 3.3, with mail merge, compare documents, AutoCorrect, Restrict Editing, ODT and a template gallery ([moving from 3.3](docs/MIGRATION-3.4.md)) | 3.9 | MIT |
| 3.5.0 | as 3.4, with a ribbon in both editors, handles to resize, turn and crop pictures and to move tables, Ember's words in fifteen languages beside English and a theme of the application's own on JavaFX ([moving from 3.4](docs/MIGRATION-3.5.md)) | 3.9 | MIT |

2.0 renders through [Scala EE UI](https://github.com/anjunar/scala-ee-ui) 1.1 instead of `scalajs-ui` 1.1, and takes
in the editor as a form control (`scalajs-ember-control` in 2.x, `scala-ee-ui-ember-control` from 3.0, formerly
`scalajs-ui-editor`). See
[Moving from 1.x](#moving-from-1x).

**Documentation: [docs.anjunar.com/en/guides/ui/ember](https://docs.anjunar.com/en/guides/ui/ember)**  
Website: [English](https://anjunar.com/en/scalajs-ember) · [Deutsch](https://anjunar.com/de/scalajs-ember)
Demo: [anjunar.github.io/scala-ee-ui-ember](https://anjunar.github.io/scala-ee-ui-ember/)

The repository was called `scalajs-ember` until 2026-12-15. GitHub forwards the old repository links; the demo
moved to the address above, and the old one answers 404. The artifact coordinates are not affected: 2.x stays
`scalajs-ember-*`, 3.0 is `scala-ee-ui-ember-*`.

## Installation

Modules are published one by one. A minimal rich-text editor needs the kernel, the rich-text profile, the HTML
contract and the view. Enable Scala.js in `project/plugins.sbt`:

```scala
addSbtPlugin("org.scala-js" % "sbt-scalajs" % "1.23.0")
```

```scala
enablePlugins(ScalaJSPlugin)

libraryDependencies ++= Seq(
  "com.anjunar" %% "scala-ee-ui-ember-core"      % "3.5.0",
  "com.anjunar" %% "scala-ee-ui-ember-rich-text" % "3.5.0",
  "com.anjunar" %% "scala-ee-ui-ember-html"      % "3.5.0",
  "com.anjunar" %% "scala-ee-ui-ember-ui"        % "3.5.0"
)
```

The whole editor as a field of a Scala EE UI form, with Markdown as its value, is one module:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-control" % "3.5.0"
```

From 2.1.0 the headless modules (see [Modules](#modules)) are also built for the JVM, under the same names with
`_3` instead of `_sjs1_3`. They carry the editor on JavaFX with Scala EE UI
([`ember-fx-control`](ember-fx-control/README.md), [plan](docs/JAVAFX-PLAN.md)). In sbt 2, `%%` picks the row by
the project's platform, so a JVM project reads and writes Ember documents, Markdown, JSON and HTML with the same
lines:

```scala
libraryDependencies ++= Seq(
  "com.anjunar" %% "scala-ee-ui-ember-core"             % "3.5.0",
  "com.anjunar" %% "scala-ee-ui-ember-rich-text"        % "3.5.0",
  "com.anjunar" %% "scala-ee-ui-ember-standard-formats" % "3.5.0"
)
```

## First example

Resolve the extensions, build an empty document, open a session, mount the view and dispatch a command:

```scala
import ember.editor.core.*
import ember.editor.richtext.*
import ember.editor.standard.ParagraphSupport
import ember.editor.ui.DocumentView
import com.anjunar.scalaee.ui.browser.DomRoot
import org.scalajs.dom

val generator = NodeIdGenerator.sequential()
val resolved  = ExtensionResolver.resolve(Vector(RichText(generator))).getOrElse(sys.error("extensions"))
val document  = RichText.emptyDocument(resolved.schema, generator).getOrElse(sys.error("document"))
val session   = EditorSession.create(document, resolved, resolved.sessionConfig()).getOrElse(sys.error("session"))

val view = DocumentView.mount(session, new DomRoot(dom.document.getElementById("root")), ParagraphSupport.views)

session.update(_.setSelection(RichText.caretAtStart(session.document)))
session.dispatch(RichText.InsertText, "Hello, Ember")
session.dispatch(RichText.ToggleMark, StandardMarks.Strong)
```

For SSR, `DocumentView.renderToHtml(document, views)` renders a plain `Document` – no session, no selection, no
history; [`ember-browser`](ember-browser/README.md) then claims that same markup in the browser. The overview page of
the documentation runs this editor live, with an inspector that shows the document as Markdown, JSON, HTML and tree.

## The principle

**01 / Document – Immutable and always valid.** A `Document` only comes from `Document.build` and already satisfies
its invariants. Holding one means nothing more needs checking.

**02 / Transaction – Every change is one commit.** Commands turn intent into transactions. A transaction yields the
new document, a change set and a position mapping in one step.

**03 / View – Rendered once, claimed by the browser.** The same semantics render the page on the server and the
editable surface in the browser. Hydration claims the page instead of rebuilding it.

```text
Document (immutable) --apply operation--> Document', ChangeSet, PositionMapping
       |
       +--> ember-html / ember-ui  --> SSR string / live editable surface
       +--> ember-json             --> versioned wire format
       +--> ember-markdown         --> CommonMark source text
```

## Contents

The model pages explain what an edit is; the format pages how a document travels; the browser pages how it becomes
editable.

**Document**
- [Document model](https://docs.anjunar.com/en/guides/ui/ember/document) – an immutable, always valid tree of nodes referenced by ID
- [Sessions and commands](https://docs.anjunar.com/en/guides/ui/ember/session) – how every change becomes one transaction and one commit
- [Extensions](https://docs.anjunar.com/en/guides/ui/ember/extensions) – feature modules that contribute node types, commands and rules

**Editing**
- [Rich text](https://docs.anjunar.com/en/guides/ui/ember/rich-text) – paragraphs, headings and marks through typed commands
- [Lists](https://docs.anjunar.com/en/guides/ui/ember/lists) – create, indent and outdent ordered or unordered lists
- [Links](https://docs.anjunar.com/en/guides/ui/ember/links) – validated link targets inside inline content
- [Code](https://docs.anjunar.com/en/guides/ui/ember/code) – code blocks, language metadata and line indentation
- [Images](https://docs.anjunar.com/en/guides/ui/ember/images) – inline media references, alt text and URL policies
- [Tables](https://docs.anjunar.com/en/guides/ui/ember/tables) – rows, columns, headers and rectangular cell selection
- [History](https://docs.anjunar.com/en/guides/ui/ember/history) – undo and redo with explicit grouping
- [Selection](https://docs.anjunar.com/en/guides/ui/ember/selection) – carets, ranges and table cells that survive edits

**Integration**
- [Clipboard](https://docs.anjunar.com/en/guides/ui/ember/clipboard) – copy, cut and paste structured document fragments
- [Form field](https://docs.anjunar.com/en/guides/ui/ember/form-field) – a rich editor with one reliable submitted value
- [Custom node types](https://docs.anjunar.com/en/guides/ui/ember/custom-nodes) – extend the schema and add format and view adapters

**Formats**
- [Markdown](https://docs.anjunar.com/en/guides/ui/ember/markdown) – a CommonMark parser and writer, with losses reported instead of dropped
- [JSON](https://docs.anjunar.com/en/guides/ui/ember/json) – the versioned wire format, strict for untrusted input
- [HTML](https://docs.anjunar.com/en/guides/ui/ember/html) – one semantic description for the editable surface and the delivered page

**Browser**
- [Rendering and hydration](https://docs.anjunar.com/en/guides/ui/ember/rendering) – the same view on the server and in the browser, claimed instead of rebuilt
- [Input and toolbar](https://docs.anjunar.com/en/guides/ui/ember/input) – browser intents, key bindings and an accessible command toolbar

**Reference**
- [Modules](https://docs.anjunar.com/en/guides/ui/ember#the-build) – every module, its package and what it is responsible for

## Limits

- The editor runs in the browser only. The headless modules run in a plain Node process on the server, and from
  2.1.0 on the JVM too; the view needs the browser or Scala EE UI's server render (`scala-ee-ui-ssr`). On JavaFX,
  2.1.0 has the view ([`ember-fx`](ember-fx/README.md)), editing with keyboard, mouse, input methods, the clipboard
  and drag and drop ([`ember-fx-input`](ember-fx-input/README.md)), the toolbar and its dialogs
  ([`ember-fx-toolbar`](ember-fx-toolbar/README.md)) and the editor as a form control with Markdown as its value
  ([`ember-fx-control`](ember-fx-control/README.md)); no media upload there yet
  ([docs/JAVAFX-PLAN.md](docs/JAVAFX-PLAN.md)). The JavaFX modules need Java 23 or later (OpenJFX 25); try them with
  `sbt ember-fx-demo/run` ([`ember-fx-demo`](ember-fx-demo/README.md)).
- Ember has no renderer, VDOM or scheduler of its own. The view layer is built on
  [Scala EE UI](https://github.com/anjunar/scala-ee-ui) (`scala-ee-ui-browser`).
- Underline, strikethrough, image dimensions and media IDs have no CommonMark form. Under `LossPolicy.Strict` the
  Markdown export fails; under `AllowLossy` each loss is reported in `EncodedMarkdown.losses`, never dropped silently.
- The stored JSON is the document only: no selection, history or revision.
- Tab leaves the editor by default. Indenting on Tab is opt-in (`EditorBindings.tabIndentation` with
  `TabPolicy.IndentsUntilEscape`); Ctrl+] and Ctrl+[ indent without Tab.

## Modules

Directory and sbt ID `ember-<module>`, artifact `com.anjunar:scala-ee-ui-ember-<module>` (up to 2.1
`scalajs-ember-<module>`, see the [migration guide](docs/MIGRATION-3.0.md)), Scala package `ember.editor.<module>`. A
dependency-boundary lint (`boundaryCheck` in [`build.sbt`](build.sbt)) enforces the allowed edges between modules as a
build gate.

The modules marked JS + JVM are cross-built (from 2.1.0): one source tree, a Scala.js row (sbt ID
`ember-<module>`, artifact `_sjs1_3`) and a JVM row (sbt ID `ember-<module>JVM`, artifact `_3`). Code
that only one platform has lives in `src/main/scala-js` or `src/main/scala-jvm`; the boundary lint keeps
`org.scalajs` and `javafx` out of the shared sources, and `scala.scalajs` out of the JVM row.

| Module | Platforms | Package | Depends on | Responsibility |
| --- | --- | --- | --- | --- |
| [`ember-core`](ember-core/README.md) | JS + JVM | `core` | — | Immutable document model, transactions, commands, extensions |
| [`ember-rich-text`](ember-rich-text/README.md) | JS + JVM | `richtext` | core | Paragraphs, headings, marks, text editing, Unicode boundaries |
| [`ember-list`](ember-list/README.md) | JS + JVM | `list` | core, rich-text | Ordered/unordered lists, indent/outdent |
| [`ember-format`](ember-format/README.md) | JS + JVM | `format` | core, rich-text | Character and paragraph formatting, styles in the head, the style resolver (Word profile) |
| [`ember-link`](ember-link/README.md) | JS + JVM | `link` | core, rich-text | Typed inline links with a validated URL policy |
| [`ember-image`](ember-image/README.md) | JS + JVM | `image` | core | Reference-based media as inline atoms |
| [`ember-code`](ember-code/README.md) | JS + JVM | `code` | core, rich-text | Code blocks with typed language metadata |
| [`ember-table`](ember-table/README.md) | JS + JVM | `table` | core, rich-text | Tables with rectangular cell selection |
| [`ember-history`](ember-history/README.md) | JS + JVM | `history` | core | Undo/redo with explicit grouping rules |
| [`ember-decoration`](ember-decoration/README.md) | JS + JVM | `decoration` | core | Decorations over the text, kept through edits; the spell check's SPI and source |
| [`ember-search`](ember-search/README.md) | JS + JVM | `search` | core, rich-text, decoration | Find and replace over every story |
| [`ember-section`](ember-section/README.md) | JS + JVM | `section` | core, rich-text, format, json, html | Sections, page setup, section breaks, headers and footers; an addition to the Word profile |
| [`ember-note`](ember-note/README.md) | JS + JVM | `note` | core, rich-text, format, json, html | Footnotes and endnotes; an addition to the Word profile |
| [`ember-field`](ember-field/README.md) | JS + JVM | `field` | core, rich-text, format, list, note, json, html | Fields, the table of contents, captions and cross-references; an addition to the Word profile |
| [`ember-layout`](ember-layout/README.md) | JS + JVM | `layout` | core, rich-text, format, section, note, field, document-formats | The page composer: blocks and sections in, pages out, with headers, footers and notes |
| [`ember-merge`](ember-merge/README.md) | JS + JVM | `merge` | core, field, section | Word's Finish & Merge: a record on pages of its own, a document a record; recipients from CSV |
| [`ember-autocorrect`](ember-autocorrect/README.md) | JS + JVM | `autocorrect` | core, rich-text, format, list, link, table, document-formats, actions, toolbar-core | Word's AutoCorrect and AutoFormat As You Type, each correction a step undo takes back; the options dialog; an addition to any profile with formatting |
| [`ember-page-actions`](ember-page-actions/README.md) | JS + JVM | `pageactions` | core, rich-text, section, note, field, merge, actions, toolbar-core | Word's Layout group (margins, orientation, size, columns, breaks, the Page Setup dialog), its Header & Footer group and tools, its References group and its Mailings group |
| [`ember-review`](ember-review/README.md) | JS + JVM | `review` | core, decoration, rich-text, format, json, html, clipboard-core, document-formats | Comments and tracked changes: tracking, accept and reject, threads, the displays for review, the overview and decorations; Compare; Restrict Editing; an addition to the Word profile |
| [`ember-review-actions`](ember-review-actions/README.md) | JS + JVM | `reviewactions` | core, rich-text, review, actions, toolbar-core | Word's Review, Compare and Protect groups and what the reviewing pane does, for both platforms |
| [`ember-handles`](ember-handles/README.md) | JS + JVM | `handles` | core, rich-text, format, image, section, table, layout, document-formats, clipboard-core, input, actions, toolbar-core | Direct manipulation, headless: a picture's frame, its resize, turn and crop, a floating picture dropped on a page, a table's handles, their keys, commands and context menus; each gesture one step of history |
| [`ember-json`](ember-json/README.md) | JS + JVM | `json` | core | Versioned JSON wire format, schema migration |
| [`ember-html`](ember-html/README.md) | JS + JVM | `html` | core | Semantic HTML contract, fragment import/export |
| [`ember-markdown`](ember-markdown/README.md) | JS + JVM | `markdown` | core | CommonMark 0.31.2 parser, writer, source maps |
| [`ember-standard-formats`](ember-standard-formats/README.md) | JS + JVM | `standard` | core, rich-text, list, link, code, image, table, markdown, json, html | Semantic HTML, HTML import, JSON codecs and Markdown rules of the standard node types and tables |
| [`ember-document-formats`](ember-document-formats/README.md) | JS + JVM | `document` | format, standard-formats, decoration and what they depend on | The Word profile, headless: JSON of formats and styles, HTML with presentation, the import of `style` and of Word's HTML, the profile's extensions, its spell check |
| [`ember-docx`](ember-docx/README.md) | JS + JVM | `docx` | document-formats and what it depends on | DOCX import and export of the Word profile: what it does not map is kept where it stands and written back |
| [`ember-odt`](ember-odt/README.md) | JS + JVM | `odt` | docx and what it depends on | ODT import and export of the Word profile: OpenDocument text as LibreOffice reads and writes it, with the losses |
| [`ember-templates`](ember-templates/README.md) | JS + JVM | `templates` | format, list, table, actions, toolbar-core | The template gallery: new documents from templates, a template's styles, Ember's four templates in English and German |
| [`ember-input`](ember-input/README.md) | JS + JVM | `input` | core, rich-text | Input intents and bindings, key chords, composition, deferred intents, focus, Tab and editability rules |
| [`ember-input-support`](ember-input-support/README.md) | JS + JVM | `inputsupport` | input + feature modules | The feature bindings to intents and key chords for every surface; caret motion; selection shapes |
| [`ember-clipboard-core`](ember-clipboard-core/README.md) | JS + JVM | `clipboard` | core, rich-text, json, html | Validated fragments, their codec, copy/cut/paste and moves as session operations |
| [`ember-forms-core`](ember-forms-core/README.md) | JS + JVM | `forms` | core, markdown, json, image, clipboard-core | The editor as a form field's value: codecs, the commit rule, the source draft, the media coordinator |
| [`ember-toolbar-core`](ember-toolbar-core/README.md) | JS + JVM | `toolbar` | core, rich-text, link, image, clipboard-core | The toolbar model: actions and the other items, groups, states, forms of dialogs, the dialogs' document side |
| [`ember-actions`](ember-actions/README.md) | JS + JVM | `actions` | format, list, history, input, link, image, toolbar-core, ribbon-core, decoration, search | The Word profile's toolbar actions, its ribbon, its dialogs' forms and keys, for both platforms |
| [`ember-ribbon-core`](ember-ribbon-core/README.md) | JS + JVM | `ribbon` | core, toolbar-core | The ribbon without a screen: its definition by item ids, the merge of fragments, the layouts for a width, the arrow keys, key tips, contexts |
| [`ember-icons`](ember-icons/README.md) | JS + JVM | `icons` | toolbar-core | The ribbon's 134 drawings from Material Symbols as path data |
| [`ember-control-core`](ember-control-core/README.md) | JS + JVM | `control` | the feature modules, markdown, forms-core, toolbar-core, standard-formats, `scala-ee-ui-core` | What the browser's and the JavaFX editor control share: the Markdown dialect, the messages, the session, toolbar and dialogs |
| [`ember-languages`](ember-languages/README.md) | JS + JVM | `languages` | actions, control-core, `scala-ee-ui-core` | The labels of the document editor and the messages of the Markdown control in fifteen languages beside English |
| [`ember-view`](ember-view/README.md) | JS + JVM | `view` | core | The keyed projection engine shared by the browser and the JavaFX view |
| [`ember-ui`](ember-ui/README.md) | JS | `ui` | core, html, view, `scala-ee-ui-browser`, `scala-ee-ui-ssr` | Keyed document projection onto the UI runtime |
| [`ember-browser`](ember-browser/README.md) | JS | `browser` | core, rich-text, html, input, ui | Hydration, selection mapping, input pipeline |
| [`ember-browser-decoration`](ember-browser-decoration/README.md) | JS | `browserdecoration` | core, decoration, ui | Paints decorations in the browser: the CSS Custom Highlight API, scoped stylesheets |
| [`ember-browser-support`](ember-browser-support/README.md) | JS | `browsersupport` | browser, input-support + feature modules | Concrete keyboard/input bindings per feature, in the browser's types |
| [`ember-clipboard`](ember-clipboard/README.md) | JS | `clipboard` | clipboard-core, browser | Copy/cut/paste and structured drag-and-drop in the browser |
| [`ember-code-highlighting`](ember-code-highlighting/README.md) | JS | `codehighlighting` | core, code, ui, decoration, browser-decoration | Syntax highlighting as a source on the decoration layer |
| [`ember-forms`](ember-forms/README.md) | JS | `forms` | forms-core, core, markdown, json, html, ui, browser, image, clipboard | The editor as a form field, with a no-JS fallback |
| [`ember-toolbar`](ember-toolbar/README.md) | JS | `toolbar` | toolbar-core, core, rich-text, history, link, image, clipboard, ui, browser | Optional accessible command toolbar and dialogs |
| [`ember-standard`](ember-standard/README.md) | JS | `standard` | standard-formats and nearly everything | The one place node types and renderers meet |
| [`ember-document`](ember-document/README.md) | JS | `document` | document-formats, format, ui | The Word profile in the browser: formatted text as typed CSS |
| [`ember-document-control`](ember-document-control/README.md) | JS | `documentcontrol` | document, actions, toolbar, browser-support, clipboard, history, browser-decoration, search | The Word profile's editor in the browser: toolbar and document, find and replace, spelling, Ember JSON as its value |
| [`ember-page`](ember-page/README.md) | JS | `page` | ui, document, section, note, field, layout, document-formats | The page view in the browser: pages of the sections' size in one editable host, a paragraph or table across an edge, headers, footers and notes on pages |
| [`ember-browser-review`](ember-browser-review/README.md) | JS | `browserreview` | document-control, review, review-actions, browser, browser-decoration | The review in the browser's document editor: the displays, colours, change bars, the reviewing pane |
| [`ember-browser-handles`](ember-browser-handles/README.md) | JS | `browserhandles` | handles, document-control, page, browser, actions, toolbar-core, table, image | The handles of pictures and tables in the browser's document editor: frame, resize, rotate, crop, floating drag, a table's move, resize, row and insert handles, context menus |
| [`ember-ribbon`](ember-ribbon/README.md) | JS | `ribbon` | ribbon-core, actions, document-control | The ribbon in the browser, in the place of the document editor's toolbar |
| [`ember-control`](ember-control/README.md) | JS | `control` | control-core, browser-support, standard, toolbar, forms, table, code-highlighting, `scala-ee-ui-browser-forms`, `scala-ee-ui-browser-viewport` | The editor as a form control of Scala EE UI, Markdown as its value |
| [`ember-fx`](ember-fx/README.md) | JVM | `fx` | core, view, `scala-ee-ui-javafx`, JavaFX 25 | The document view on JavaFX: text blocks, position map, caret and selection, viewport cull, accessibility |
| [`ember-fx-standard`](ember-fx-standard/README.md) | JVM | `fxstandard` | fx and the standard node modules | JavaFX views of the standard nodes and marks |
| [`ember-fx-document`](ember-fx-document/README.md) | JVM | `fxdocument` | fx, fx-standard, format, document-formats | The Word profile on JavaFX: paragraphs, headings and cells with their resolved formatting, section 8's emulations |
| [`ember-fx-decoration`](ember-fx-decoration/README.md) | JVM | `fxdecoration` | fx, decoration | Paints decorations on JavaFX: paths in the view's overlay |
| [`ember-fx-spelling`](ember-fx-spelling/README.md) | JVM | `fxspelling` | decoration, Apache Lucene's Hunspell | Hunspell dictionaries for the spell check; the only module with a third-party dependency |
| [`ember-fx-page`](ember-fx-page/README.md) | JVM | `fxpage` | fx, fx-document, section, note, field, layout, document-formats | The page view on JavaFX: pages of the sections' size, a paragraph across an edge, headers, footers and notes on pages, printing |
| [`ember-fx-review`](ember-fx-review/README.md) | JVM | `fxreview` | fx, fx-decoration, fx-document-control, review, review-actions | The review in the JavaFX document editor: the displays, colours, change bars, the reviewing pane |
| [`ember-fx-handles`](ember-fx-handles/README.md) | JVM | `fxhandles` | handles, fx, fx-document-control, fx-page, fx-input, actions, toolbar-core, table, image | The handles of pictures and tables in the JavaFX document editor: frame, resize, rotate, crop, floating drag, a table's move, resize, row and insert handles, context menus |
| [`ember-fx-ribbon`](ember-fx-ribbon/README.md) | JVM | `fxribbon` | ribbon-core, actions, fx-document-control, fx-input | The ribbon on JavaFX, in the place of the document editor's toolbar |
| [`ember-fx-input`](ember-fx-input/README.md) | JVM | `fxinput` | fx, input-support, clipboard-core, history | Keyboard, mouse, input methods, clipboard and drag and drop on JavaFX |
| [`ember-fx-toolbar`](ember-fx-toolbar/README.md) | JVM | `fxtoolbar` | toolbar-core, `scala-ee-ui-javafx-controls` | The command toolbar, its fields and dialogs, the link and image dialogs on JavaFX |
| [`ember-fx-control`](ember-fx-control/README.md) | JVM | `fxcontrol` | fx-input, fx-standard, fx-toolbar, control-core, `scala-ee-ui-forms` | The editor as a form control of Scala EE UI on JavaFX, Markdown as its value |
| [`ember-fx-document-control`](ember-fx-document-control/README.md) | JVM | `fxdocumentcontrol` | fx-document, fx-input, fx-toolbar, fx-decoration, actions, search, `scala-ee-ui-javafx-controls` | The Word profile's editor on JavaFX: find and replace, spelling with a dictionary, Ember JSON as its value |
| [`ember-demo`](ember-demo/README.md) | JS | `demo` | most modules + `scala-ee-ui-browser-viewport` | Runnable showcase application, not published |
| [`ember-fx-demo`](ember-fx-demo/README.md) | JVM | `fxdemo` | fx-control, fx-document-control, fx-ribbon | The JavaFX demo (`sbt ember-fx-demo/run`), not published |
| [`ember-integration`](ember-integration/README.md) | JS | `integration` | every module | Real-browser test harness, not published |

`ember-core`, `ember-rich-text`, `ember-history`, `ember-json`, `ember-html`, `ember-markdown`,
`ember-format`, `ember-standard-formats`, `ember-document-formats`, `ember-docx`, `ember-odt`, `ember-templates`, `ember-actions`, `ember-decoration`, `ember-search`, `ember-section`, `ember-note`, `ember-field`, `ember-merge`, `ember-autocorrect`, `ember-review`, `ember-review-actions`, `ember-handles`, `ember-layout`, `ember-page-actions`, `ember-input`, `ember-input-support`, `ember-clipboard-core`, `ember-forms-core`, `ember-toolbar-core`, `ember-ribbon-core`, `ember-icons` and `ember-view` are headless – no DOM, no UI runtime. Of the rest, only `ember-ui`, `ember-standard`, `ember-document`, `ember-page`,
`ember-code-highlighting`, `ember-browser-decoration`, `ember-browser`, `ember-browser-support`, `ember-toolbar`, `ember-control`,
`ember-document-control`, `ember-ribbon`, `ember-integration` and `ember-demo` depend on Scala EE UI (1.1: `scala-ee-ui-browser` and `scala-ee-ui-ssr`), the
last two and `ember-control` also on its forms or viewport modules. The boundary lint blocks `scala-ee-ui` (and the old `scalajs-ui`)
as a whole and reopens exactly the core, browser and server modules, so an accidental forms or viewport import below
`ember-control` fails the build.

`ember-control-core` and `ember-languages` need Scala EE UI's core (`scala-ee-ui-core`) for the translatable messages, and no browser module.
`ember-fx`, `ember-fx-standard`, `ember-fx-document`, `ember-fx-decoration`, `ember-fx-input` and `ember-fx-page` (JVM only) depend on Scala EE UI's JavaFX module (`scala-ee-ui-javafx`)
instead, `ember-fx-toolbar`, `ember-fx-document-control` and `ember-fx-ribbon` on its JavaFX controls and `ember-fx-control` also on its forms.
`ember-fx-spelling` needs neither Scala EE UI nor JavaFX, only Apache Lucene, which the boundary lint keeps out of every
other module.
Their lint keeps out Scala.js, every browser module of Ember and Scala EE UI, and HTML; the cross modules below them
keep out `javafx`. Their suites run on the JavaFX application thread in a forked JVM and are cancelled where there is
no display.

## Moving from 1.x

2.0 changes the view layer, not the engine: the document model, transactions, formats and commands are the same.

- **The UI runtime.** 1.x rendered through `scalajs-ui-core` 1.1; 2.0 through Scala EE UI 1.1. A view is mounted on
  a render root instead of a cursor (`DocumentView.mount(session, new DomRoot(element), views)`, or `mountChild`
  under a parent component), and `renderToHtml` renders on Scala EE UI's server environment.
- **The editor control.** `scalajs-ui` 1.1.7's editor (`scalajs-ui-editor`, package `ui.editor`) moved here as
  `scalajs-ember-control` (`scala-ee-ui-ember-control` from 3.0), package `ember.editor.control`. Its DSL stays.
- **Migrating code.** Scala EE UI's Scalafix rules (`"com.anjunar" %% "scala-ee-ui-rules"`, rule `ScalaEeUi`) move
  `scalajs-ui` 1.1 code, editor imports included, to Scala EE UI and to this module; their guide lists what is left
  to do by hand
  ([migrating-from-scalajs-ui.md](https://github.com/anjunar/scala-ee-ui/blob/master/docs/guide/migrating-from-scalajs-ui.md)).
- **Build.** Scala 3.9, Scala.js 1.23 and the Scala EE family at 1.1.0. A form over a model binds through the model's description, so an
  application using `scala-ee-ui-ember-control` with typed forms also enables `sbt-scala-ee-reflection`.

## Development

Requires a JDK and sbt 2; the browser harness also needs Node/npm.

```bash
sbt --server "Test/testOnly *"
```

runs the complete headless Scala test suite, on Scala.js and, for the cross-built modules, on the JVM. Use
`sbt --server`: the `sbtn` thin client does not start reliably on every machine, and plain `sbt test` is incremental
in sbt 2, which is no acceptance gate. `sbt --server testJVM` runs the JVM rows alone, `publishLocalJVM` publishes
them alone.

The demo builds the local sources, no prior release needed; it serves on
[http://127.0.0.1:4200](http://127.0.0.1:4200):

```bash
npm --prefix ember-demo run dev
```

The real-browser acceptance suite runs in Chromium, Firefox and WebKit:

```bash
sbt --server "ember-integration/fullLinkJS"
cd ember-integration/browser && npm ci && npm run verify
```

See [`ember-integration`](ember-integration/README.md) for the suite list and a Windows workaround for Firefox
(`EMBER_FIREFOX_CHANNEL=moz-firefox npm run test:browser`).

### Releasing

Library modules publish as `com.anjunar:scala-ee-ui-ember-*`, the cross-built ones in both rows (`_sjs1_3` and `_3`);
the demo, harness and benchmark profiles are `publish / skip`. The script signs with `sbt-pgp`, stages under
`target/sona-staging` and uploads to the Central Portal:

```powershell
.\scripts\publish-central.ps1
```

```bash
scripts/publish-central.sh
```

It needs a release version in `build.sbt` (a `-SNAPSHOT` is rejected), a GPG signing key, and credentials in
`~/.sbt/sonatype_central_credentials` or `SONATYPE_CENTRAL_USERNAME`/`SONATYPE_CENTRAL_PASSWORD`.

## License

Scala JS Ember is available under the [MIT License](LICENSE). `ember-markdown` contains a ported rule structure from
commonmark.js (BSD-2-Clause, Copyright (c) 2014 John MacFarlane); the full license text is in
[`ember-markdown/NOTICE`](ember-markdown/NOTICE).
