# scala-ee-ui-ember-fx-decoration

Paints a [`DecorationLayer`](../ember-decoration/README.md) on JavaFX: `Path`s in the view's overlay, over the text
and under the selection.

| | |
| --- | --- |
| sbt ID | `ember-fx-decoration` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-decoration` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxdecoration` |
| Production dependencies | `scala-ee-ui-ember-fx`, `scala-ee-ui-ember-core`, `-decoration` (JVM rows) |

This is part of phase WL4 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.8).

## Overview

`FxDecorations.attach(layer, view, resolve)` draws an inline decoration's background over the range's shape
(`TextFlow.getRangeShape`), its underline as a line of its kind over each line's underline rectangle
(`getUnderlineShape`), drawn as `ember-fx` draws run underlines, and its strike over the strike-through rectangles.
A node decoration is a rectangle over the node's bounds. A text colour is not drawn: the text is the projection's.

It draws again whenever the view draws its overlay (after a layout, a scroll, a change of the selection) and when
the layer changes; only the blocks near the viewport, and only while the view shows the session's revision.
`resolve` restyles a style by its name, as a page's custom properties do in the browser. `drawn` lists the nodes,
`dispose` takes them away.

## Installation

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-decoration" % "3.0.0"
```

## Tests

On the JavaFX application thread, in a shown window: `FxDecorationsSpec` (5: a background over the range, moved by
typing; a wavy underline under its word; a node rectangle; clearing and disposing). Cancelled where there is no
display.

## Related modules

- [`ember-decoration`](../ember-decoration/README.md) — the layer.
- [`ember-browser-decoration`](../ember-browser-decoration/README.md) — the same in the browser.
- [`ember-fx-document-control`](../ember-fx-document-control/README.md) — the editor that uses it.
