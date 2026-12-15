# scalajs-ember-toolbar-core

The toolbar model of [`ember-toolbar`](../ember-toolbar/README.md) without its components: actions, groups and
their states, and the document side of the link and image dialogs. Headless and cross-built, so the browser's
toolbar and the JavaFX one ([`ember-fx-toolbar`](../ember-fx-toolbar/README.md)) draw the same model.

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-toolbar-core` (JVM row: sbt ID `scalajs-ember-toolbar-coreJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.toolbar` |
| Production dependencies | `scalajs-ember-core`, `-rich-text`, `-link`, `-image`, `-clipboard-core` (`scalajs-ember-history` for tests) |

## Overview

Until 2.0 these files were part of `ember-toolbar`. 2.1 moved them (the word-processor plan's XT-WL4); the package
stays `ember.editor.toolbar`, and `ember-toolbar` depends on this module, so code that uses
`scalajs-ember-toolbar` compiles unchanged (TASTy-checked against 2.0.0).

| Type | Role |
| --- | --- |
| `ToolbarAction` | One command: ID, label, optional short label and icon, its state, what it does |
| `ToolbarGroup` | A labelled group of actions |
| `CommandState` | Enabled, and the pressed state (`"true"`, `"false"`, `"mixed"`) of a toggle |
| `ToolbarState` | A mark's state at the selection, read as the formatting commands read it |
| `ToolbarFailure` | Why an action or a dialog could not run |
| `EditorDialogService`, `DialogTarget` | The selection a dialog was opened for, kept across changes; set or remove a link, insert or edit an image there |

## Installation

From 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides `2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-toolbar-core" % "2.1.0"
```

## Tests

`ToolbarStateSpec` (14 tests), on both rows.

## Related modules

- [`ember-toolbar`](../ember-toolbar/README.md) — the toolbar and dialogs in the browser.
- [`ember-fx-toolbar`](../ember-fx-toolbar/README.md) — the toolbar and dialogs on JavaFX.
