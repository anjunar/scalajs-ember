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
| Production dependencies | `scala-ee-ui-ember-document`, `-actions`, `-toolbar`, `-browser-support`, `-clipboard`, `-history` |

## Overview

`DocumentEditor.mount(container, document, options)` puts an editor into a container and owns it until `dispose()`:
a toolbar of Word's Home tab (styles, font, paragraph, the font and paragraph dialogs) and the document surface,
which shows what [`ember-format`](../ember-format/README.md) resolves, tab stops included. `document` is Ember JSON,
or `None` for an empty document with the default template. `DocumentEditorOptions` hold the labels (`ActionText`), the
view (`DocumentViewOption`), the surface's accessible name and the profile.

| Member | Role |
| --- | --- |
| `json` | The document as Ember JSON |
| `onChange(listener)` | Called with the JSON after every change of the document |
| `editable`, `editable_=` | Read-only switches the surface and the toolbar off |
| `focus()` | Puts the focus into the document |
| `session`, `selection`, `history`, `actions` | The parts, for an application's own menus and commands |
| `dispose()` | Takes everything out of the container and ends the session |

Typing follows Word: Tab types a tab character, or moves a list item; Escape, then Tab, leaves the editor. Pasted
HTML keeps Word's styles as the profile's import reads them (`ClipboardCodec` with the profile's `htmlPolicy`).

This is where the plan's `DocumentEditor` begins (section 5.12 of the
[word-processor plan](../docs/WORD-LEVEL-PLAN.md)): in WL2 it is the toolbar and the continuous surface. Pages, the
ruler and print come with WL5.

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

Not released yet (WL2 of the word-processor plan).

## Tests

`ember-integration/browser/test/document-editor.spec.mjs` (8 tests in Chromium, Firefox and WebKit, through
`DocumentEditorFixtures`): the groups and their state, a tab and bold from the toolbar, the size and font boxes, the
gallery, alignment and line spacing, both dialogs, Word's keys, undo and the JSON, read-only.

## Related modules

- [`ember-fx-document-control`](../ember-fx-document-control/README.md) — the same editor on JavaFX.
- [`ember-actions`](../ember-actions/README.md) — its toolbar's actions, forms and keys.
