# scala-ee-ui-ember-fx-page

The page view of the Word profile on JavaFX: the document laid out in pages of its sections' size, as a word
processor shows it, editable with the same input, selection, history and clipboard as the continuous view.
Pages are printed through `PrinterJob`.

| | |
| --- | --- |
| sbt ID | `ember-fx-page` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-page` |
| Platforms | JVM (`_3`) |
| Scala package | `ember.editor.fxpage` |
| Production dependencies | `scala-ee-ui-ember-fx`, `-fx-document`, the JVM rows of `-core`, `-rich-text`, `-format`, `-section`, `-note`, `-field`, `-layout`, `-document-formats` |

This is part of phases WL5 and WL6 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.7.5, 5.7.6 and
5.7.7, spike S-WL3 in appendix I).

## Overview

| Type | Role |
| --- | --- |
| `FxPageViews` | The views: `paged(support)` lays the root out in pages, `flow(support)` draws section breaks in the continuous view; `attach(view)` lets the pages follow the session |
| `FxPageColumn` | The page root: measures the blocks, asks `PageComposer` for the pages and places the parts of the blocks in them; the viewport cull over pages; the nearest fragment for a hit in a gap or a margin |
| `FxPageBox`, `FxFragmentBox`, `FxPagesPane` | A page, a part of a block on it, the desk the pages stand on |
| `FxContainerMirror` | A later part of a list, quote or table: a copy of the laid-out container, its paragraphs as mirror flows |
| `FxPageOptions` | The gap between pages and the colours of the desk, the sheet and its edge |
| `FxSectionLine` | A section break in the continuous view: a dashed line with the break's name |
| `FxPagePrinter` | Prints the pages, one sheet each, of the page's paper; to a file through Windows' PDF printer |

A paragraph that crosses a page edge stays one view: its `TextFlow` lays the whole paragraph out on the first page
and a mirror flow with the same content on the next, each clipped and shifted to its lines, so that every line is
the same in both (F-WL3-3). A paragraph with a border or shading gets its frame on each page. Caret, hit and
selection go through the position map by fragment; the input of `ember-fx-input` needs nothing new. Fragments
stand on whole pixels (F-WL3-7).

A list, quote or table that crosses a page edge is laid out once, on the page it begins on, and shown in parts: the
first part is the container itself, clipped; every later part is an `FxContainerMirror`, a copy of the laid-out
container's boxes, backgrounds and markers in which its paragraphs stand as mirror flows of their own lines. So the
column widths, the numbering and the indents are the same on every page. A table breaks between rows; rows marked
`RepeatHeaderRow` are repeated at the top of each later part as copies that cannot be edited (a click there goes to
the header row itself). Caret, hit, selection and node highlights work in every part. A row taller than a page is
not split (WL9), and a control or picture in a later part is a snapshot.

### Stories on pages (3.1)

Every page shows the header and footer its section gives it. A story is mounted once (`FxDocumentView.mountStory`)
and stands live on one page; the other pages show `FxContainerMirror` copies whose page fields show their own page's
number. A double click on a copy makes the story live there; while the selection is outside it, it is drawn faint. A
press on the live story stays in it, and a press beside it goes to the body, as in the browser.
The chrome of a page (`FxPageBox.showChrome`) holds these areas, the short line above the notes of a column and the
lines between columns where a section wants them; assistive technology reads the live areas only. A footnote stands
at the foot of the column its reference is on, numbered, and moves with it; endnotes follow the last block; the
continuous view lists the notes after the body (`FxDocumentPages.attachFlow`). A table of contents shows the pages
of its headings and follows them.

### Line numbers, floating objects and rows across pages (3.3)

The chrome of a page holds the numbers of a section that numbers its lines (`ember-fx-line-number`). A floating
picture stands over or under the text of its page (`FxFloatingPicture`, `ember-fx-floating-picture`), its place in
the line empty and the text it wraps above and below it; the mouse passes through it, so it is selected through its
place in the line or the keyboard. A text box stands on its page as a frame of its story (`FxTextBoxStory`,
`ember-fx-text-box`) and is edited there; the continuous view shows it as a framed label (`FxTextBoxLabel`). A row
that breaks across pages shows each part as a window over the table. JavaFX does not hyphenate.

## Example

```scala
import ember.editor.fx.*
import ember.editor.fxdocument.FxDocumentViews
import ember.editor.fxpage.*
import ember.editor.layout.Pages

val profile = Pages.profile()             // the Word profile with sections
val views   = FxDocumentViews.of(profile)
val pages   = FxPageViews.of(profile, "de")
val view    = FxDocumentView.create(session, pages.paged(views.support), FxDocumentViews.theme)
val follow  = FxPageViews.attach(view)    // the pages follow the session's commits

FxPageViews.column(view).foreach(column => FxPagePrinter.toFile(column, "pages.pdf"))
```

A session whose document has section breaks needs `pages.flow(views.support)` for the continuous view, so that
the breaks are drawn there too.

## Installation

Available from 3.0.0; stories on pages from 3.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-page" % "3.1.0"
```

## Tests

`FxPageLayoutSpec` (8: A4 pages, a paragraph as two flows, the edge in pixels, edits at the edge, justified text
and line spacing, a shaded paragraph, the cull over 25 pages, odd-page and landscape sections),
`FxPageGeometrySpec` (9: caret, hit, selection and decorations across the edge), `FxPageInputSpec` (5: typing,
keys, a composition, mouse and copy across the edge), `FxPageSwapSpec` (1: page view and flow view over one
session), `FxSectionLineSpec` (1), `FxPagePrintSpec` (2: three pages to PDF; paper), `FxPageContainerSpec` (8: lists,
quotes and tables over pages) and `FxStorySpec` (9: a footnote at the foot of its page, moving with its reference;
a header with each page's number, read once by assistive technology; made live on another page by a double click;
a header taller than the margin; the notes in the flow view; a table of contents with its pages; an endnote; lines
between columns). Every test that edits ends with the check that the pages equal a fresh layout of the same
document in a scene of its own (F-WL3-8). They open JavaFX windows; without a display they are cancelled.
`FxPagePrintSpec` needs "Microsoft Print to PDF".

## Related modules

- [`ember-layout`](../ember-layout/README.md) — the composer.
- [`ember-section`](../ember-section/README.md) — sections, page setup, headers and footers.
- [`ember-note`](../ember-note/README.md), [`ember-field`](../ember-field/README.md) — notes, fields and the table of contents.
- [`ember-fx`](../ember-fx/README.md) — the document view, text blocks and their fragments.
