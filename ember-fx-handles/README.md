# scala-ee-ui-ember-fx-handles

The handles of pictures and tables in the JavaFX document editor
([`ember-fx-document-control`](../ember-fx-document-control/README.md)), the twin of
[`ember-browser-handles`](../ember-browser-handles/README.md): a selected picture's frame with eight handles and a
rotate handle above it, crop mode with crop handles and the whole picture faintly around the part shown, a floating
picture dragged over the pages, a table's move handle, resize handle, row edges and "+" to insert a row or a column,
and the context menus of a picture and a table. What they do is [`ember-handles`](../ember-handles/README.md)'s.

| | |
| --- | --- |
| sbt ID | `ember-fx-handles` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-handles` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxhandles` |
| Production dependencies | `scala-ee-ui-ember-handles`, `-fx`, `-fx-document-control`, `-fx-page`, `-fx-input`, `-actions`, `-toolbar-core`, `-table`, `-image`, `-layout`, `-section` |

This is part of phase WL11 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.14, appendix X).

## Overview

| Type | Role |
| --- | --- |
| `FxHandles` | The `EditorAddition` and `FxDocumentViewAddition` an application hands to `FxDocumentEditorOptions.additions`: its commands as a toolbar group, and on the editor's view the handles |
| `FxMenuHost` | Where a context menu shows: `FxMenuHost.native`, JavaFX's own `ContextMenu`, by default; an application may pass its own, a menu of its UI library, to `FxHandles` |

The handles are drawn in the view's overlay, in the content's coordinates, so that the zoom scales them with the
page. The overlay takes no pointer: the layer's event filters on the view's content find a handle under the pointer
by its geometry, before the editor's input and the page view see the press, and leave every other press to them. A
click on a picture selects it; a dragged handle shows the frame it makes as a dashed outline, and letting go makes
the edit, one step of the history. The handles have names a screen reader reads, and every gesture has its keys
([`HandleKeys`](../ember-handles/README.md)); Shift+F10 and the menu key open the context menu at the picture or the
caret. A context menu shows where the spelling menu did not take the event.

## Example

```scala
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxhandles.FxHandles
import ember.editor.fxpage.FxPageViews
import ember.editor.pageactions.PageActions

FxDocumentEditor.create(
  None,
  FxDocumentEditorOptions(
    pages = Some(FxPageViews.pages()),
    additions = Vector(PageActions, new FxHandles())
  )
)
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-handles" % "3.5.0"
```
