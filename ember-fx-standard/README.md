# scala-ee-ui-ember-fx-standard

The JavaFX views of Ember's standard nodes, for [`ember-fx`](../ember-fx/README.md)'s document view: the JavaFX
counterpart of the browser renderers in `ember-standard`.

| | |
| --- | --- |
| sbt ID | `ember-fx-standard` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-standard` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxstandard` |
| Production dependencies | `scala-ee-ui-ember-fx`, and the JVM rows of `core`, `rich-text`, `list`, `link`, `image`, `code`, `table` |

## Overview

| Node | View |
| --- | --- |
| Paragraph | `FxParagraphView`: a text block |
| Heading | `FxHeadingView`: a text block, bold, 2.0 to 0.9 times the body size by level |
| Quote | `FxQuoteView`: its blocks behind a rule on the left |
| Line break | `FxBreakView`: a newline in its block's flow |
| Thematic break | `FxThematicBreakView`: a rule |
| List, list item | `FxListView`, `FxListItemView`: markers in a column, numbered from the list's start |
| Link | `FxLinkView`: its runs underlined in the link colour |
| Image | `FxImageView`: the picture at its width and height, its alternative text while loading or on failure |
| Code block | `FxCodeBlockView`: a monospace text block on the code background, the language as a caption |
| Table, row, cell | `FxTableView`, `FxTableRowView`, `FxTableCellView`: columns of equal width or as wide as stated (`FxTableGrid.setColumnWidths`), merged cells over the columns and rows they span (`FxCellSpan`), header cells shaded |
| Column drag | `FxTableColumnResize`: a column edge dragged sets the table's column widths |
| Cell selection | `FxTableSelectionView`: the selected rectangle highlighted |
| Marks | `FxStandardMarks`: strong, emphasis, underline, strike, inline code |

`FxStandardViews.support` is all of them; `richText`, `lists`, `links`, `images`, `code` and `tables` are the groups.
An application adds its own views with `++`, and replaces a standard view by putting its own first: the first view
registered for a node type wins.

A paragraph that becomes a heading, or a heading that changes level, keeps its `TextFlow`; a paragraph that becomes a
code block gets a new one, since a code block's frame differs.

## Example

```scala
import ember.editor.fx.*
import ember.editor.fxstandard.FxStandardViews

val view = FxDocumentView.create(session, FxStandardViews.support ++ myViews)
```

## Installation

Available from 2.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-standard" % "3.0.0"
```

Plus the platform's OpenJFX native jars, as for [`ember-fx`](../ember-fx/README.md#installation).

## Tests

```bash
sbt --server "ember-fx-standard/Test/testOnly *"
sbt --server "ember-fx-standard/Test/runMain ember.editor.fxstandard.FxSnapshot target/fx-snapshot.png"
```

On the JavaFX application thread, in a forked JVM; cancelled without a display.

- `FxProjectionSpec` reruns the intents of the browser's projection suite (`projection.spec.mjs`) against the JavaFX
  view: semantic structure, model and view in step, the same `Text` kept while typing and written once, the
  neighbour untouched, no write for an equal value, a move that keeps the `TextFlow`, removal, order, one `Text` per
  run, the revision reported after the views show it, nothing held after `dispose`.
- `FxStandardViewsSpec`: each node view, and what an update keeps.
- `FxGeometrySpec`: the position map's round trips and hit tests, caret and selection overlay, a trailing line
  break, an inline composition, the accessibility attributes, the viewport cull at several scroll positions with the
  F-FX1-8 rules, revealing the caret.

`FxSnapshot` writes a picture of a document with every standard node, for a look without a person at the screen.

## Related modules

- [`ember-fx`](../ember-fx/README.md) — the document view.
- [`ember-standard`](../ember-standard/README.md) — the browser's renderers of the same nodes.
