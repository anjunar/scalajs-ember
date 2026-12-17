# scala-ee-ui-ember-toolbar-core

The toolbar model of [`ember-toolbar`](../ember-toolbar/README.md) without its components: actions and the other
item kinds, groups and their states, and the document side of the link and image dialogs. Headless and
cross-built, so the browser's toolbar and the JavaFX one ([`ember-fx-toolbar`](../ember-fx-toolbar/README.md)) draw the same model.

| | |
| --- | --- |
| sbt ID | `ember-toolbar-core` (JVM row `ember-toolbar-coreJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-toolbar-core` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.toolbar` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-link`, `-image`, `-clipboard-core` (`scala-ee-ui-ember-history` for tests) |

## Overview

Until 2.0 these files were part of `ember-toolbar`. 2.1 moved them (the word-processor plan's XT-WL4); the package
stays `ember.editor.toolbar`, and `ember-toolbar` depends on this module, so code that uses
`scala-ee-ui-ember-toolbar` compiles unchanged (TASTy-checked against 2.0.0).

| Type | Role |
| --- | --- |
| `ToolbarItem` | Anything a toolbar shows; the kinds below |
| `ToolbarAction` | One command: ID, label, optional short label and icon, its state, what it does |
| `ToolbarChoice` | One of a fixed set of values (`ToolbarOption`s), such as a paragraph's alignment |
| `ToolbarValue` | A value of an open range the user may type: a font, a size, a colour (`ValueKind`) |
| `ToolbarGallery` | Entries that show what they do (`GalleryEntry` with a `Preview`), such as a document's styles |
| `ToolbarNumber`, `ToolbarGrid` | A number with its unit and steps, and rows by columns picked in a grid: for a ribbon; the toolbars leave them out |
| `IconSet`, `IconShape` | Drawings by name, as path data with a view box ([`ember-icons`](../ember-icons/README.md) has the ribbon's) |
| `ToolbarDialog` | Opens a dialog whose form it builds when it opens (`DialogForm`) |
| `DialogForm`, `FormSection`, `FormField`, `FormOption` | A dialog described without a platform: sections of text fields (with suggestions), text of several lines (`Lines`, 3.4), passwords (`Secret`, 3.4), choices (with a colour swatch) and check boxes (`"true"`, `"false"`, or `""` for mixed), and what applying the values does |
| `ValueState` | Enabled, and the current value of a choice, value or gallery (`None` where the selection holds several) |
| `ToolbarGroup` | A labelled group of items; `actions` are its commands, `mapActions` changes them |
| `CommandState` | Enabled, and the pressed state (`"true"`, `"false"`, `"mixed"`) of a toggle |
| `ToolbarState` | A mark's state at the selection, read as the formatting commands read it |
| `ToolbarFailure` | Why an action or a dialog could not run |
| `EditorDialogService`, `DialogTarget` | The selection a dialog was opened for, kept across changes; set or remove a link, insert or edit an image there |

## Installation

Available from 2.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-toolbar-core" % "3.0.0"
```

## Tests

`ToolbarStateSpec` (14 tests), on both rows.

## Related modules

- [`ember-toolbar`](../ember-toolbar/README.md) — the toolbar and dialogs in the browser.
- [`ember-fx-toolbar`](../ember-fx-toolbar/README.md) — the toolbar and dialogs on JavaFX.
