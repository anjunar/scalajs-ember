# scala-ee-ui-ember-fx

Ember's document view on JavaFX, for Scala EE UI's JavaFX runtime: the same `EditorSession` as in the browser,
projected onto JavaFX nodes. One `TextFlow` per text block, the caret and the selection as an overlay, a position map
between model points and the flows, a viewport cull for long documents, and the accessibility attributes of a text
area. No node type but the root: the views of the standard nodes are in
[`ember-fx-standard`](../ember-fx-standard/README.md).

| | |
| --- | --- |
| sbt ID | `ember-fx` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fx` |
| Production dependencies | `scala-ee-ui-ember-core`, `scala-ee-ui-ember-view`, `scala-ee-ui-javafx` 1.1, `javafx-controls` 25 |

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
| `FxPositionMap`, `FxLocation`, `FxTextFragment` | Model points to flow indices and back, shapes for caret and ranges, hit tests; the picture or field under a point (`atomAt`) and where it is drawn (`atomBoundsOf`), a page view's floating pictures among them |
| `FxViewportCull`, `FxBlockCull`, `FxBand` | Which blocks are visible: only those near the viewport |
| `FxTheme`, `FxTextStyle`, `FxTextColor`, `FxBlockStyle` | Fonts, colours and spacing, without CSS. A theme whose text is lighter than its background is a dark one (`isDark`, 3.5): on it a colour the document names is shown lighter (`ink`, for text and lines) or darker (`fill`, for shadings and highlights) in its hue where it could not be read, with a contrast of 4.5 to 1 at least; the document keeps its colours. Labels in a document keep the theme's colour over a `.label` rule of the application |
| `FxImages` | The image cache of inline images |
| `FxLoading` | A node that shows a stand-in until what it shows has loaded, and says when it is there: a view that keeps measures, as the page view does, measures its block again (3.5, F-WL11-2) |

### How a document is drawn

The projection is [`ember-view`](../ember-view/README.md)'s engine, the one the browser uses. Every element node
with a block view gets one view, kept across commits. A text block draws its whole inline subtree into one
`TextFlow`: one `Text` per run (kept while the run lives, its text written only when it changed), inline elements
such as links as styles of their runs, inline atoms (line breaks, images) as one character or one node each. A
keystroke in a paragraph writes one `Text`'s text, and nothing else in the scene.

A view whose look depends on more than its node – a paragraph whose style is in the head – overrides
`FxNodeView`'s `create`, `accepts` and `update` with the document; the projection calls those, and they fall back to
the ones without it. Such a view sets its runs' styles with `FxTextBlock.setRunStyle` and redraws after a style
change with `invalidate()`.

A decorated text block (`decorated = true`) draws what JavaFX has no property for, from section 8 of the
word-processor plan: a run's background and an underline of a kind or colour as paths behind and over the text, laid
out again after every layout, a raised or lowered run (`FxTextStyle.shift`), capitals and synthetic small capitals
(`FxCaps`), a first line indented or hanging (`FxBlockStyle.firstLine`), tab stops (`tabs`, `tabInterval`), a margin
and a border. A block with centre, end or decimal stops or with leaders (`FxBlockStyle.drawnTabs`, `FxTabStop`) lays
its tabs out itself, as spacers sized after a first layout, and draws the leaders; left stops stay with JavaFX's
`TabStopPolicy`. [`ember-fx-document`](../ember-fx-document/README.md) uses them for the Word profile.

### Positions

`FxPositionMap` translates between model points (`Point.Text`, `Point.Children`) and `FxLocation(block, index)`,
an index into a text block's model text. A point between blocks goes to the start of the next text block or the
end of the last one. `caretShape`, `rangeShape` and `hit` delegate to the block's fragments, keyed by node and
fragment (XT-WL1): one per block in the continuous view; in the page view of `ember-fx-page` a block across a page
edge has one `FxTextFragment` per page, the first its own `TextFlow`, the others mirror flows with the same
content, each in a frame of its own where the block has a border or shading. A paragraph in a list or table whose
lines all stand on a later page leaves its first fragment empty (`isEmpty`), and `copy()` gives a flow with its
content that cannot be edited, for a repeated header row. A root view that places fragments (`FxFragmentRoot`)
finds the nearest one for a point between them and says where a node is shown (`shownAt`); node and cell
highlights and block decorations are drawn there (`shownBoundsOf`).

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

Available from 2.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-standard" % "3.0.0"
```

The OpenJFX artifacts this module names are the platform-neutral ones, as in Scala EE UI's JavaFX modules: an
application adds its platform's native jars (`"org.openjfx" % "javafx-graphics" % "25.0.5.1" classifier "win"`, and
the same for `javafx-base` and `javafx-controls`), or runs on a JDK that bundles JavaFX.

## Tests

```bash
sbt --server "ember-fx/Test/testOnly *"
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

- [`ember-view`](../ember-view/README.md) â the projection engine.
- [`ember-fx-standard`](../ember-fx-standard/README.md) â the views of the standard nodes.
- [`ember-fx-input`](../ember-fx-input/README.md) â keyboard, mouse, input methods, clipboard and drag and drop.
- [`ember-ui`](../ember-ui/README.md) â the browser view.
