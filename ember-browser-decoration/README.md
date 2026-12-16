# scala-ee-ui-ember-browser-decoration

Paints a [`DecorationLayer`](../ember-decoration/README.md) in the browser without writing the editor's DOM:
inline decorations through the CSS Custom Highlight API, node decorations through a scoped stylesheet.

| | |
| --- | --- |
| sbt ID | `ember-browser-decoration` |
| Artifact | `com.anjunar:scala-ee-ui-ember-browser-decoration` |
| Platforms | Scala.js (`_sjs1_3`) |
| Scala package | `ember.editor.browserdecoration` |
| Production dependencies | `scala-ee-ui-ember-core`, `-decoration`, `-ui` |

This is part of phase WL4 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.8).

## Overview

| Type | Role |
| --- | --- |
| `BrowserDecorations`, `BrowserDecorations.attach(layer, view, scope)` | The painter: `paint`, `repaint`, `paintedRuns`, `dispose`; `isSupported(window)` |
| `DecorationCss` | The CSS a `DecorationStyle` becomes, every value through a custom property named after the style |
| `HighlightApi` | The few calls of the Custom Highlight API the painter makes, behind a feature test |

A run's text node stays one text node: a `Highlight` is a set of `Range`s the browser paints over text that is
already there, so the position map, recovery and composition see nothing. Highlight names are global per
document; every painter adds and removes exactly its own ranges, so two editors on a page never erase each other.
A run is painted only while its DOM text is the model's text, and only while the view shows the session's revision.

A page restyles a decoration by its name: `--ember-spelling-underline: blue` turns the spelling line blue,
`--ember-search-match` colours the matches of a search, `--ember-table-selection` selected cells.

## Installation

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-browser-decoration" % "3.0.0"
```

## Tests

In Chromium, Firefox and WebKit through the harness: `code-highlighting.spec.mjs` (code tokens on this painter),
`table-editing.spec.mjs` (the cell selection) and `document-editor.spec.mjs` (search matches and spelling lines).

## Related modules

- [`ember-decoration`](../ember-decoration/README.md) — the layer.
- [`ember-fx-decoration`](../ember-fx-decoration/README.md) — the same on JavaFX.
