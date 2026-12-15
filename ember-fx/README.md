# scalajs-ember-fx

Ember's document view on JavaFX, for Scala EE UI's JavaFX runtime: the same `EditorSession` as in the browser,
projected onto JavaFX nodes. One `TextFlow` per text block, the caret and the selection as an overlay, a position map
between model points and the flows, a viewport cull for long documents, and the accessibility attributes of a text
area. No node type but the root: the views of the standard nodes are in
[`ember-fx-standard`](../ember-fx-standard/README.md).

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-fx` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fx` |
| Production dependencies | `scalajs-ember-core`, `scalajs-ember-view`, `scala-ee-ui-javafx` 1.1, `javafx-controls` 25 |

This is phase FX3 of [the JavaFX plan](../docs/JAVAFX-PLAN.md): the view. Keyboard, mouse, input methods, the
clipboard and drag and drop are in [`ember-fx-input`](../ember-fx-input/README.md) (FX4); without it the view shows a
session that something else edits. For that module the view also draws a drop caret (`showDropCaret`) and names its
text blocks' order (`textBlockIndex`).

## Overview

| Type | Role |
| --- | --- |
| `FxDocumentView` | Mounts a session: `node` (a `ScrollPane`), `positions`, `viewFor`, `textBlock`, `onProjected`, `revealCaret`, `dispose` |
| `FxEditorComponent`, `documentView(...)` | The view as a Scala EE UI component, for the JavaFX DSL |
| `FxViewSupport` | Which view draws which node: block views, inline styles and atoms, mark styles, selection views |
| `FxNodeView`, `FxInlineView`, `FxMarkStyle`, `FxSelectionView` | What a node module provides |
| `FxTextBlock` | A block whose content is text: one `TextFlow` for its whole inline subtree |
| `FxBlocks`, `FxPaneView`, `FxLeafView` | Containers of blocks, a container with its own layout, a block without children |
| `FxPositionMap`, `FxLocation`, `FxTextFragment` | Model points to flow indices and back, shapes for caret and ranges, hit tests |
| `FxViewportCull`, `FxBlockCull`, `FxBand` | Which blocks are visible: only those near the viewport |
| `FxTheme`, `FxTextStyle`, `FxTextColor`, `FxBlockStyle` | Fonts, colours and spacing, without CSS |
| `FxImages` | The image cache of inline images |

### How a document is drawn

The projection is [`ember-view`](../ember-view/README.md)'s engine, the one the browser uses. Every element node
with a block view gets one view, kept across commits. A text block draws its whole inline subtree into one
`TextFlow`: one `Text` per run (kept while the run lives, its text written only when it changed), inline elements
such as links as styles of their runs, inline atoms (line breaks, images) as one character or one node each. A
keystroke in a paragraph writes one `Text`'s text, and nothing else in the scene.

### Positions

`FxPositionMap` translates between model points (`Point.Text`, `Point.Children`) and `FxLocation(block, index)`,
an index into a text block's model text. A point between blocks goes to the start of the next text block or the
end of the last one. `caretShape`, `rangeShape` and `hit` delegate to the block's fragments: today one per block,
keyed by node and fragment so that a block split across pages later keeps the same API (XT-WL1).

### Large documents

Layout covers the whole document; rendering does not. JavaFX's Prism visits every visible node on every frame, so
the cull keeps only the blocks near the viewport visible (10,000 paragraphs: 112 ms per frame without, 16 ms with,
spike S-FX1). The scroll pane follows the rules found in that spike (F-FX1-8): no content bias on the content,
an exact preferred height, the band read from the scroll pane's viewport, a cull before every layout pass the
viewport moved for. `FxViewOptions(cull = false)` turns the cull off; a root view that is not a column of blocks
brings its own cull (`FxCullingRoot`).

### Accessibility

The content region has the role `TEXT_AREA` and answers `TEXT` (the text blocks' text, one line each),
`SELECTION_START`, `SELECTION_END`, `CARET_OFFSET` and `EDITABLE`.

## Example

```scala
import ember.editor.fx.*
import ember.editor.fxstandard.FxStandardViews

val view = FxDocumentView.create(session, FxStandardViews.support)
stage.setScene(new Scene(view.node, 800, 600))
// ...
view.dispose()
```

In Scala EE UI's JavaFX DSL, `documentView(session, FxStandardViews.support) {}` adds the view as a child component that
is disposed with its parent.

## Installation

From 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides `2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-fx-standard" % "2.1.0"
```

The OpenJFX artifacts this module names are the platform-neutral ones, as in Scala EE UI's JavaFX modules: an
application adds its platform's native jars (`"org.openjfx" % "javafx-graphics" % "25.0.5.1" classifier "win"`, and
the same for `javafx-base` and `javafx-controls`), or runs on a JDK that bundles JavaFX.

## Tests

```bash
sbt --server "scalajs-ember-fx/Test/testOnly *"
```

The suites fork their own JVM and run on the JavaFX application thread through the test runtime of
`ember-fx-testkit` (a copy of Scala EE UI's). JavaFX 25 has no headless platform: without a display they are
cancelled, not failed. The projection, view and geometry suites against real documents are in
[`ember-fx-standard`](../ember-fx-standard/README.md).

## Boundaries

The boundary lint keeps Scala.js out (`org.scalajs`, `scala.scalajs`, every `_sjs1` and `scalajs-library` artifact),
and with it every browser module of Ember and Scala EE UI, `ember.editor.html` and `ember.editor.standard`. The cross
modules below it ban `javafx` imports in turn.

## Related modules

- [`ember-view`](../ember-view/README.md) — the projection engine.
- [`ember-fx-standard`](../ember-fx-standard/README.md) — the views of the standard nodes.
- [`ember-fx-input`](../ember-fx-input/README.md) — keyboard, mouse, input methods, clipboard and drag and drop.
- [`ember-ui`](../ember-ui/README.md) — the browser view.
