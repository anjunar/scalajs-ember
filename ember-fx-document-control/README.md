# scala-ee-ui-ember-fx-document-control

The editor of the Word profile on JavaFX: the twin of [`ember-document-control`](../ember-document-control/README.md),
with the same actions ([`ember-actions`](../ember-actions/README.md)) drawn by
[`ember-fx-toolbar`](../ember-fx-toolbar/README.md) over the editable view of
[`ember-fx-document`](../ember-fx-document/README.md). Its value is Ember JSON.

| | |
| --- | --- |
| sbt ID | `ember-fx-document-control` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-document-control` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxdocumentcontrol` |
| Production dependencies | `scala-ee-ui-ember-fx`, `-fx-document`, `-fx-input`, `-fx-toolbar`, `-fx-decoration`, the JVM rows of `actions`, `input-support`, `document-formats`, `decoration`, `search`, and `com.anjunar:scala-ee-ui-javafx-controls` |

## Overview

`FxDocumentEditor` is a Scala EE UI `VBox`: the toolbar, the editable view and a status line that shows why an action
was refused. Make one with `FxDocumentEditor.create(document, options)` (an `Either`) or, in the DSL, with
`FxDocumentEditor.documentEditor(document, options)`. `document` is Ember JSON, or `None` for an empty document with
the default template. `FxDocumentEditorOptions` hold the labels, the view, the profile, a dictionary, the page
module's view (`pages = Some(FxPageViews.pages())` of [`ember-fx-page`](../ember-fx-page/README.md)) and toolbar
groups an application adds (`additions`, such as `PageActions` of
[`ember-page-actions`](../ember-page-actions/README.md), Word's Layout group and the ruler). Above the pages
stands the ruler (`FxDocumentRuler`), as the browser's does, and below the view a status bar
(`FxDocumentStatusBar`) shows the page of the selection and the number of pages, the words, the language at the caret,
the view buttons and the zoom, as the browser's does.

| Member | Role |
| --- | --- |
| `json` | The document as Ember JSON |
| `onChange(listener)` | Called with the JSON after every change of the document |
| `editable`, `editable_=` | Read-only switches the view's input and the toolbar off |
| `focus()` | Puts the focus into the document |
| `session`, `history`, `actions`, `toolbar`, `editor` | The parts, for an application's own menus and commands |
| `decorations`, `find`, `spelling`, `spellingMenu` | The decoration layer, the search of the Find and Replace dialog, the spell check if the options give a dictionary, its menu while it shows |
| `status` | The status line's text |
| `pages`, `showsPages`, `canShowPages`, `showPages(on)`, `onViewSwitch` | Pages or the continuous view, switched with the selection, the focus and the history kept |
| `zoom`, `setZoom(value)`, `documentStatus`, `statusBarComponent` | The pages' scale (10 % to 500 %, kept over a switch), what the status bar shows, the bar |
| `ruler` | The ruler, where an addition gives one: it shows while the editor shows pages |

The keys are the browser editor's: Word's keys of `DocumentInput`, Tab as a tab character or a list's indent with
`TabPolicy.IndentsUntilEscape`, the standard and table keys. The clipboard codec uses the profile's HTML policy, the
composition gate keeps the toolbar off while an input method composes. On the JavaFX application thread only.

Ctrl+F and Ctrl+H open the Find and Replace dialog, which stays open beside the document; F3 and Shift+F3 find
again. JavaFX has no spell checker of its own: with a dictionary (`FxDocumentEditorOptions(spelling = Some(checker))`,
Hunspell's through [`ember-fx-spelling`](../ember-fx-spelling/README.md)) misspelt words get a wavy line, and the context menu over one offers its
suggestions and Ignore All.

## Example

```scala
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.ActionText
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}

final class Writer extends VBox {
  override def compose(): Unit = DslLayer.render(this) {
    FxDocumentEditor.documentEditor(None, FxDocumentEditorOptions(text = ActionText.German)) {}
  }
}
```

## Installation

Not released yet (WL2 of the word-processor plan).

## Tests

`FxDocumentEditorSpec` (9, in a shown window): the toolbar's groups and fields with the state of the selection, a tab
and bold, the size box, the gallery and alignment, the font dialog applied and refused, the paragraph dialog with a
hanging indent, Word's keys, undo, the JSON and read-only, a table, Find and Replace, spelling with a word list. Cancelled where there is no display.

## Related modules

- [`ember-document-control`](../ember-document-control/README.md) — the same editor in the browser.
- [`ember-fx-control`](../ember-fx-control/README.md) — the Markdown control on JavaFX.
