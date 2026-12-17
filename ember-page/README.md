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
| Production dependencies | `scala-ee-ui-ember-ui`, `-document`, the JS rows of `-core`, `-rich-text`, `-format`, `-section`, `-layout`, `-document-formats` |

This is part of phase WL5 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.7.3 and 5.7.4, option
P3; spike S-WL2 in appendix I).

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

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-page" % "3.0.0"
```

## Tests

`PageSpecsSpec` (8: the ranges of runs a part of a paragraph takes, empty runs and breaks at an edge, the shells
of a list around the leaves a part shows). The browser suite `page-view.spec.mjs` of `ember-integration` (10 in
Chromium, Firefox and WebKit: prose over pages, typing and Enter and deleting across an edge, undo, a list, a
table with repeated header rows and a quote over pages, sections that start a new page) ends every test with the
check that the pages equal the pages a new view lays out for the same document.

## Related modules

- [`ember-layout`](../ember-layout/README.md) — the composer.
- [`ember-section`](../ember-section/README.md) — sections and page setup.
- [`ember-ui`](../ember-ui/README.md) — the continuous view, `ProjectedView`, the node views.
- [`ember-fx-page`](../ember-fx-page/README.md) — the page view on JavaFX.
