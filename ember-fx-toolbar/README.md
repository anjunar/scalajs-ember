# scala-ee-ui-ember-fx-toolbar

Ember's command toolbar and its link and image dialogs on JavaFX, built from Scala EE UI's JavaFX controls
(`ToolBar`, `Button`, `ToggleButton`, `Dialog`). The model is the browser toolbar's
([`ember-toolbar-core`](../ember-toolbar-core/README.md)): the same actions, states and dialog service.

| | |
| --- | --- |
| sbt ID | `ember-fx-toolbar` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-toolbar` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxtoolbar` |
| Production dependencies | `scala-ee-ui-ember-core`, `-link`, `-toolbar-core` (JVM rows), `com.anjunar:scala-ee-ui-javafx-controls` 1.1 |

This is part of phase FX5 of [the JavaFX plan](../docs/JAVAFX-PLAN.md). The editor control
([`ember-fx-control`](../ember-fx-control/README.md)) assembles it with the browser control's commands; use this
module directly for a toolbar of your own.

## Overview

| Type | Role |
| --- | --- |
| `FxEditorToolbar`, `FxEditorToolbar.editorToolbar(...)` | One button per `ToolbarAction`, a field or buttons per other item, a separator between groups; `refresh`, `buttons`, `button(id)`, `field(id)`, `openDialog` |
| `FxFormDialog` | A `DialogForm` as a window-modal dialog: a grid per section; `values`, `control(key)`, `error`, `applyNow`, `cancelNow` |
| `FxValueBox`, `FxListBox`, `FxGlyphs` | The toolbar's fields over Scala EE UI's `ComboBox`, and the drawn glyphs of alignment |
| `FxDialogHost` | Opens a window-modal dialog with text fields over a captured `DialogTarget`; one at a time |
| `FxOpenDialog` | The open dialog: its fields, its error, Apply, Cancel and the further button |
| `FxLinkDialog`, `FxImageDialog` | The browser's `LinkDialog` and `ImageDialog` on an `FxDialogHost` |
| `FxDialogTexts`, `FxEditorDialogTexts` | The dialogs' texts, in the application's language |

### Toolbar

An action whose state has a pressed value becomes a `ToggleButton`: selected for `"true"`, the pseudo-class
`:mixed` for `"mixed"`. Every button is enabled by its action's state, after every commit of the session and on
`refresh()`. A button shows the action's short label, or its label; the label is its tooltip and its accessible
text, and its node's properties hold the action ID under `FxEditorToolbar.CommandKey`. Style classes:
`ember-toolbar` and `ember-toolbar-button`.

The keyboard reaches the toolbar at one button (Tab): the arrows, Home and End move over the enabled buttons, Enter
and Space activate one, Escape calls `focusEditor`. A click runs the action and gives the focus back to the editor.
A failed action goes to `report`.

### The other items

The other item kinds of [`ember-toolbar-core`](../ember-toolbar-core/README.md) are drawn as the browser draws them,
with JavaFX's controls: a `ToolbarChoice` whose options have icons as `ToggleButton`s with drawn glyphs (their
properties hold the option's index under `FxEditorToolbar.ValueKey`), one without as a non-editable `ComboBox`; a font
family or size as an editable `ComboBox` of the suggestions; a colour as a `ComboBox` with swatches; a gallery as a
`ComboBox` whose cells show the entries' previews; a `ToolbarDialog` as a button that opens an `FxFormDialog`. A
field is a focus stop of its own: the toolbar's keys leave it alone. A refused form stays open with its reason; the
dialog closes with the toolbar.

### Dialogs

`open(title, fields)(submit, extra)` captures the selection and shows the dialog. Apply runs `submit` with the
fields' values: the dialog closes when it succeeds and shows the reason and stays open when it fails. `extra` is a
further button that works the same (remove the link). Cancel, Escape, `close()` and unmounting the owner component
close it; then the focus goes back to the editor. The target is the dialog service's, so a change of the document
in between is mapped, or the dialog's action is refused.

## Example

```scala
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.fxtoolbar.*
import ember.editor.toolbar.*

final class Editing(session: ember.editor.core.EditorSession, service: EditorDialogService) extends VBox {
  override def compose(): Unit = DslLayer.render(this) {
    val host = new FxDialogHost(service, this)
    val link = new FxLinkDialog(service, host)
    FxEditorToolbar.editorToolbar(
      session,
      Vector(ToolbarGroup("Insert", Vector(ToolbarAction("link", "Link", () => CommandState(true), () => link.open()))))
    )()
  }
}
```

## Installation

Available from 2.1.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-toolbar" % "3.5.0"
```

## Tests

On the JavaFX application thread, in a shown window: `FxEditorToolbarSpec` (5: buttons and separators, states,
pointer, keyboard, unmount), `FxToolbarItemsSpec` (2: choices, values, a gallery, the disabled state; a form dialog
refused, then applied) and `FxDialogHostSpec` (5: link set and removed, a failing Apply, Cancel, image inserted
and edited, one dialog at a time, read-only, the owner unmounted). Cancelled where there is no display.

## Related modules

- [`ember-toolbar-core`](../ember-toolbar-core/README.md) — the model.
- [`ember-toolbar`](../ember-toolbar/README.md) — the browser's toolbar and dialogs.
- [`ember-fx-control`](../ember-fx-control/README.md) — the editor control that uses them.
