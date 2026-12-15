# scalajs-ember-input-support

Which input intent and which key becomes which feature command, on every surface: the binding tables of
[`ember-browser-support`](../ember-browser-support/README.md) without the browser. Also the caret motion of the
keyboard over a geometry seam, and the selection shapes a feature brings along (a table's cell rectangle).
Headless and cross-built: the browser and the JavaFX editor ([`ember-fx-input`](../ember-fx-input/README.md)) read
the same tables.

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-input-support` (JVM row: sbt ID `scalajs-ember-input-supportJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.inputsupport` |
| Production dependencies | `scalajs-ember-core`, `-input`, `-rich-text`, `-list`, `-link`, `-code`, `-table`, `-history` |

## Overview

Until 2.0 the tables lived in `ember-browser-support`, keyed by `Shortcut`, whose companion reads a
`dom.KeyboardEvent`. 2.1 keys them by [`ember-input`](../ember-input/README.md)'s `KeyChord` (key, primary, shift,
alt) instead, and moves them here. `ember-browser-support`'s values (`RichTextBindings.keyboard`,
`TableBindings.tabNavigation`, ...) keep their names and types and forward to these tables through
`KeyboardBindings.fromChords`, so the browser's behaviour is the one it had.

| Area | Types |
| --- | --- |
| Feature tables | `RichTextInput`, `HistoryInput`, `ListInput`, `CodeInput`, `LinkInput`, `TableInput`: each `input` (intents) and `keys` (chords), with `tabIndentation`, `tabNavigation` and `keysWith(ask)` where the browser has them |
| Assembled | `StandardInput`: `richText`, `richTextKeys`, `everything`, `everythingKeys`, `tabIndentation`, in the order `EditorBindings` has |
| Composition groups | `HistoryInput.compositionGroups(history)`: one undo step per composition, for a surface's composition events |
| Caret motion | `CaretMotion.move(geometry, from, move, goal)`, `CaretMove`, `CaretPlace`, `VisualLine`, `CaretGeometry` (what a surface provides: blocks, text, visual lines, x positions, hit tests); `CaretMotion.wordAt` |
| Selection shapes | `SelectionShape` (`promote` a range to a feature's own selection, `represent` it as a range again); `TableInput.cells` for tables |

`CaretMotion` holds the rules: grapheme and word steps across block edges, up and down at a kept column (the goal),
the end of a wrapped line that stays on that line (`atLineEnd`), the document's edges. A surface answers geometry
questions only; the JavaFX one is `FxCaretGeometry`. A paginated surface later answers them per page, and the rules
stay.

## Installation

The module exists from 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides
`2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-input-support" % "2.1.0"
```

## Tests

```bash
sbt --server "scalajs-ember-input-support/Test/testOnly *" "scalajs-ember-input-supportJVM/Test/testOnly *"
```

`FeatureInputSpec` checks the tables against a session (order, Tab only with an exit, the composition group);
`CaretMotionSpec` drives `CaretMotion` over a grid geometry with fixed line breaks. Both run on both platforms.

## Boundaries

The lint keeps `javafx`, the DOM modules, HTML, Markdown and JSON out. `ember.editor.browser` is allowed: it is also
the package of `ember-input`'s neutral types.

## Related modules

- [`ember-input`](../ember-input/README.md) — intents, `KeyChord`, `ChordBindings`, the composition protocol.
- [`ember-browser-support`](../ember-browser-support/README.md) — the same tables as `KeyboardBindings`, in the browser.
- [`ember-fx-input`](../ember-fx-input/README.md) — the JavaFX input that reads them.
