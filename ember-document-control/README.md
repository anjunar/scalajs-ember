# scala-ee-ui-ember-document-control

The editor of the Word profile in the browser: the toolbar of [`ember-actions`](../ember-actions/README.md) over the
editable document of [`ember-document`](../ember-document/README.md), with the history, the clipboard and Word's keys.
Its value is Ember JSON. The Markdown control ([`ember-control`](../ember-control/README.md)) stays beside it.

| | |
| --- | --- |
| sbt ID | `ember-document-control` |
| Artifact | `com.anjunar:scala-ee-ui-ember-document-control` |
| Platforms | Scala.js (`_sjs1_3`) |
| Scala package | `ember.editor.documentcontrol` |
| Production dependencies | `scala-ee-ui-ember-document`, `-actions`, `-toolbar`, `-browser-support`, `-clipboard`, `-history`, `-decoration`, `-browser-decoration`, `-search` |

## Overview

`DocumentEditor.mount(container, document, options)` puts an editor into a container and owns it until `dispose()`:
a toolbar of Word's Home tab (styles, font, paragraph, the font and paragraph dialogs) and the document surface,
which shows what [`ember-format`](../ember-format/README.md) resolves, tab stops included. `document` is Ember JSON,
or `None` for an empty document with the default template. `DocumentEditorOptions` hold the labels (`ActionText`), the
view (`DocumentViewOption`), the surface's accessible name and the profile, a dictionary (`spelling`), the page
module's view (`pages = Some(PageViews.pages())` of [`ember-page`](../ember-page/README.md)) and toolbar groups
an application adds (`additions`, such as `PageActions` of [`ember-page-actions`](../ember-page-actions/README.md),
Word's Layout group and the ruler).

| Member | Role |
| --- | --- |
| `json` | The document as Ember JSON |
| `onChange(listener)`, `flushChanges()` | Called with the JSON after the document changed, once typing pauses (300 ms), and when the editor is disposed; `flushChanges` tells a waiting change now. Writing a long document as JSON takes longer than a keystroke may (D-WL116) |
| `editable`, `editable_=` | Read-only switches the surface and the toolbar off |
| `focus()` | Puts the focus into the document |
| `session`, `selection`, `history`, `actions` | The parts, for an application's own menus and commands |
| `decorations`, `find`, `spelling` | The decoration layer, the search of the Find and Replace dialog, the spell check if the options give a dictionary |
| `view`, `pages`, `showsPages`, `canShowPages`, `showPages(on)`, `onViewSwitch` | The view shown now; pages or the continuous surface, switched with the selection, the focus and the history kept |
| `zoom`, `setZoom(value)`, `documentStatus` | The pages' scale (10 % to 500 %, kept over a switch) and what the status bar shows |
| `dispose()` | Takes everything out of the container and ends the session |

Typing follows Word: Tab types a tab character, or moves a list item; Escape, then Tab, leaves the editor. Pasted
HTML keeps Word's styles as the profile's import reads them (`ClipboardCodec` with the profile's `htmlPolicy`).

Ctrl+F and Ctrl+H open the Find and Replace dialog beside the document ([`ember-search`](../ember-search/README.md));
F3 and Shift+F3 find again. Without a dictionary the browser checks spelling itself, in the language that `lang` on
the surface and its blocks says, and its corrections are taken into the document. With one
(`DocumentEditorOptions(spelling = Some(checker))`) the browser's check is off: misspelt words get the
`ember-spelling` line, and a right click on one opens a menu of suggestions and Ignore All.

Below the surface a status bar shows the page of the selection and the number of pages, the words, the language at
the caret, the view buttons and the zoom (Word's steps on its buttons, any value on its slider); with
`DocumentViewOption.FlowOnly`, or without the page module, there are no pages, no switch and no Layout group, and
the profile has no sections, as the mail profile wants.

Above the pages a ruler shows the page of the caret's paragraph, lined up with it and scaled with the zoom, where an
addition gives one (`PageActions` does): the margins, the paragraph's indents as Word's markers and its tab stops.
The pointer drags a marker or a stop onto the grid (Alt drops it anywhere), a click on the body adds a tab stop and a
stop dragged off the ruler goes away; each drop is one step of the history. The continuous surface has no ruler: it
follows the window, not a page. Keyboard users set the same in the Paragraph dialog.

### Another command surface

An addition may bring the editor's command surface: an `EditorChromeAddition`, such as the ribbon of
[`ember-ribbon`](../ember-ribbon/README.md). Its `EditorChrome` then stands where the toolbar would be, and no toolbar is made. The
editor drives it as it drives the toolbar: the dialog of Ctrl+F, a refused command, a refresh after a switch of the view.
`EditorChromeHost` hands it what it needs: the toolbar's groups, the items' parts, the dialogs, the keys from wherever the
focus is, a chord it does not use itself, the walk through the editor's regions (`Ctrl+F6`), a click on a picture that
selects it, and the selection painted while a text field has the focus.

| Member of `DocumentEditor` | Role |
| --- | --- |
| `chrome` | What an addition brought in the toolbar's place, if one did. `toolbar` is then made on demand and stands nowhere |
| `shell` | The editor around the document: its clipboard for buttons, pages and zoom to fit, the ruler, printing, a picture file |
| `showDialog(id)`, `announce(message)`, `refreshCommands()` | Whichever surface has the commands |
| `rulerShown`, `showRuler(on)` | The ruler above the pages, shown or not |

This is the plan's `DocumentEditor` (section 5.12 of the [word-processor plan](../docs/WORD-LEVEL-PLAN.md)): the
toolbar and the continuous surface since WL2, pages, the switch, the status bar, the Layout group and the ruler since WL5.

## Example

```scala
import ember.editor.actions.ActionText
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}

DocumentEditor.mount(container, None, DocumentEditorOptions(text = ActionText.German)) match
  case Right(editor) => editor.onChange(json => save(json))
  case Left(error)   => show(error)
```

Include `ember-toolbar.css` of [`ember-toolbar`](../ember-toolbar/README.md) and an icon font named
`Material Icons` for the toolbar's icons.

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-document-control" % "3.5.0"
```

## Tests

`ember-integration/browser/test/document-editor.spec.mjs` (12 tests in Chromium, Firefox and WebKit, through
`DocumentEditorFixtures`): the groups and their state, a tab and bold from the toolbar, the size and font boxes, the
gallery, alignment and line spacing, both dialogs, Word's keys, undo and the JSON, read-only, a table, Find and
Replace, spelling with a dictionary and the browser's own correction.

## Related modules

- [`ember-fx-document-control`](../ember-fx-document-control/README.md) — the same editor on JavaFX.
- [`ember-actions`](../ember-actions/README.md) — its toolbar's actions, forms and keys.
