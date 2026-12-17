# scala-ee-ui-ember-page

The page view of the Word profile in the browser: the document laid out in pages of its sections' size, as a
word processor shows it, inside one editable host, so that the selection, the input, the history and the
clipboard of the continuous view work across pages unchanged.

| | |
| --- | --- |
| sbt ID | `ember-page` |
| Artifact | `com.anjunar:scala-ee-ui-ember-page` |
| Platforms | JS (`_sjs1_3`) |
| Scala package | `ember.editor.page` |
| Production dependencies | `scala-ee-ui-ember-ui`, `-document`, the JS rows of `-core`, `-rich-text`, `-format`, `-section`, `-note`, `-field`, `-layout`, `-document-formats` |

This is part of phases WL5 and WL6 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.7.3, 5.7.4 and
5.7.6, option P3; spike S-WL2 in appendix I).

## Overview

| Type | Role |
| --- | --- |
| `PageView` | The page view: a projection of its own onto Scala EE UI's runtime. It measures the blocks, asks `PageComposer` for the pages and places the parts of the blocks in them; a `ProjectedView`, so the selection, the input and the decorations of `ember-browser` find their places in it |
| `PageViews` | The views: `paged(profile)` with a hidden piece for a section break, `flow(profile, language)` that draws section breaks in the continuous view as a dashed line with their name |
| `PageOptions` | The gap between pages and the colour of the desk |
| `PageStyle` | The page view's stylesheet: pages, bodies, columns, the parts of a divided block, the measuring box, print |

A page is an element with a body and a column per region and column of the composer's page; the column holds the
parts of the blocks the composer put there, in document order. The pages stand inside the editable host, so that
the native selection runs over page edges.

A paragraph that crosses a page edge is two elements, one per page, built by the profile's own node views. Its runs
are pieces in each part, each showing its range of the run's text (`TextRunElement.showRange`); the parts are cut at
the line starts the view measured. A list, quote or table that crosses an edge is a shell on each page around the
items, rows and paragraphs that page shows; a table breaks between rows, and its leading `RepeatHeaderRow` rows
repeat on later pages as copies that cannot be edited and belong to no node (D-WL90). The part that continues and the
part that is continued lose their space, indent and label on the edge between them (`data-ember-continues`,
`data-ember-continued`).

A component is kept by its node and its place among the node's parts: a block that moves to the next page is moved,
in one step that keeps the selection in it, never built again; a paragraph that splits keeps its first part. A
component is brought up to date when its node changed or when a style or label it shows changed
(`Commit.invalidated`), as in the continuous view.

### Measuring

A block is measured where it stands when it stands whole on a page the browser renders, otherwise as a twin in a
measuring box outside the editable host: the block whole, at the column's width, built by the same views. A block
that stands in more than one part keeps its twin, brought up to date the same way, so that typing in a divided
paragraph or table costs one changed element there. Lines and where each begins are read from range rectangles.
The widths of the labels are given before a block is measured. A `ResizeObserver` watches every measured block: a
block whose height the browser changes without a commit (a font that arrives, an image that loads, Firefox laying
text out again once its system fonts are known) is measured again and the pages composed again in the next frame
(D-WL92). The observer sees nothing on pages the browser skips (`content-visibility: auto`), nor a divided block
the first layout measured on the first page, which has no twin; so a drift on a rendered page sends a sweep, in
idle time, through every block measured before it that the observer does not see. Each is measured in the measuring
box and compared with what the pages were composed from, its height and where its lines begin; those that differ are
measured again and keep their twins, watched, for a second, as Firefox lays a new element out once more after its
first frames. A drift seen while a sweep runs asks for one more (F-WL5P-1, D-WL115, F-WL5P-5). The pages stand right
before the reader scrolls there.

A font can arrive after the first layout without any block on a rendered page changing height: Firefox loads a
system font such as Calibri Light the first time a text asks for it and lays that text out again a moment later,
while the body text is in a font it had. So the view sets a probe per font of its first layout in the measuring box,
a line of the document's text in that font, watched by the same observer; a probe that changes width counts as a
drift and sends a sweep (F-WL5P-15).

### Stories on pages (3.1)

Every page shows the header and footer its section gives it (first page, even pages, the default, or those of the
section before, D-WL163). A story is edited on one page, where it stands live; the other pages show copies, built by
the same views, that cannot be edited and that assistive technology does not read (`data-ember-header-copy`,
`aria-hidden`). A double click on a copy, or a press on it while the selection is in the story, makes the story live
on that page; while the selection is outside it, headers and footers are drawn faint (`data-ember-story-active`
marks every area of the story the selection is in). Page fields in a header show the number of each page.

A footnote stands at the foot of the column its reference is on, after a short line, with its number; it moves with
the reference from page to page. Endnotes follow the last block. In the continuous view (`PageViews.flow`) the notes
are listed after the body, where they are edited too. A table of contents shows the headings with the pages they
stand on, and follows them. A section whose columns have `separator` gets a line in the middle of each gap between
its columns, as long as the region (`data-ember-column-line`).

### Line numbers, floating objects and rows across pages (3.3)

A section that numbers its lines gets the numbers beside them, in a layer of each page that is no part of the text
(`.ember-page-line-numbers`), counted as `LineNumbers` of `ember-layout` says. Where the document hyphenates, the
pages tell the browser so in the document's language (`data-ember-hyphenate`), a paragraph that leaves itself out
is marked (`data-ember-no-hyphens`), and a part of a paragraph that ends inside a word shows the hyphen its line had
(`data-ember-hyphen`). A floating picture stands in a layer over or under the text of its page (`data-ember-float`,
`data-ember-float-behind`), its place in the line empty, and the text it wraps keeps above and below it
(`.ember-float-gap`). A text box stands on its page as a frame of its own text (`.ember-text-box`) and is edited
there; the continuous view shows it as a framed box in its line. A table row that may break is cut between the
lines of its cells, with every cell in each part.

## Example

```scala
import ember.editor.layout.Pages
import ember.editor.page.PageView

val profile = Pages.profile()                      // the Word profile with sections
val view    = PageView.mount(session, surface, profile)
// attach SelectionPort, BrowserInputController, DocumentLabels … to `view` as to a DocumentView
view.pageCount
view.dispose()
```

## Installation

Available from 3.0.0; stories on pages from 3.1.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-page" % "3.1.0"
```

## Tests

`PageSpecsSpec` (8: the ranges of runs a part of a paragraph takes, empty runs and breaks at an edge, the shells
of a list around the leaves a part shows). The browser suites of `ember-integration` in Chromium, Firefox and
WebKit: `page-view.spec.mjs` (12: prose over pages, typing and Enter and deleting across an edge, undo, a list, a
table with repeated header rows and a quote over pages, sections that start a new page, a drift that sweeps the
skipped pages, a font that arrives after the first layout), `page-stories.spec.mjs` (9: a footnote at the foot of
its page and moving with its reference, a header with each page's number, made live on another page by a double
click, a header taller than the margin, an endnote, the notes in the continuous view, a table of contents with its
pages, lines between columns), with `page-input`, `page-keys` and `page-print` for input, keys, zoom and print.
Every test ends with the check that the pages equal the pages a new view lays out for the same document.

## Related modules

- [`ember-layout`](../ember-layout/README.md) — the composer.
- [`ember-section`](../ember-section/README.md) — sections, page setup, headers and footers.
- [`ember-note`](../ember-note/README.md), [`ember-field`](../ember-field/README.md) — notes, fields and the table of contents.
- [`ember-ui`](../ember-ui/README.md) — the continuous view, `ProjectedView`, the node views.
- [`ember-fx-page`](../ember-fx-page/README.md) — the page view on JavaFX.
