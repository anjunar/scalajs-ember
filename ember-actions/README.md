# scala-ee-ui-ember-actions

The actions of the Word profile's toolbar, described once: what each shows, read from the selection's resolved
formatting, and what it does, as commands of [`ember-format`](../ember-format/README.md). The browser's toolbar
([`ember-toolbar`](../ember-toolbar/README.md)) and the JavaFX one ([`ember-fx-toolbar`](../ember-fx-toolbar/README.md))
draw the same actions with the item kinds of [`ember-toolbar-core`](../ember-toolbar-core/README.md).

| | |
| --- | --- |
| sbt ID | `ember-actions` (JVM row `ember-actionsJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-actions` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.actions` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-history`, `-toolbar-core` |

## Overview

`DocumentActions(session, resolver, text, history, available)` gives the groups of Word's Home tab, as far as the
word-processor plan's WL2 has them:

| Group | Items |
| --- | --- |
| History | Undo, redo (only with a `History`) |
| Styles | A gallery of the styles the document marks for it (`StyleNode.gallery`), by priority and name, each drawn in its own font, size and colour |
| Font | Font family and size (values the user may type), bold, italic, underline, strikethrough, superscript, subscript, font colour, highlight, clear formatting, the font dialog |
| Paragraph | Alignment and line spacing (choices), decrease and increase indent (half an inch, as Word's buttons), the paragraph dialog |

A toggle is pressed `"true"`, `"false"` or `"mixed"` over the selection's runs; at a caret it shows what typing
would get. A value or choice shows nothing where the selection holds more than one.

`font` and `paragraph` are the dialogs' fields for the selection (`FontSettings`, `ParagraphSettings`), each `None`
where the selection holds more than one value. `applyFont(before, after)` and `applyParagraph(before, after)` set only
the fields the user changed, as one step of the history. The dialogs themselves are the platforms':
`DocumentDialogs.Font` and `DocumentDialogs.Paragraph` are their kinds.

`ActionText` holds the labels by key, in English and German; an application lays its own words over them with `++`.

## Example

```scala
import ember.editor.actions.{ActionText, DocumentActions}

val actions = new DocumentActions(session, profile.resolver, ActionText.German, Some(history))
val groups  = actions.groups
```

## Installation

Not released yet (WL2 of the word-processor plan).

## Tests

`DocumentActionsSpec` (11 tests), on both rows.

## Related modules

- [`ember-toolbar-core`](../ember-toolbar-core/README.md) — the item kinds these actions are made of.
- [`ember-document-control`](../ember-document-control/README.md) and
  [`ember-fx-document-control`](../ember-fx-document-control/README.md) — the editors that show them.
