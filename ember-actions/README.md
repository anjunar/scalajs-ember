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
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-history`, `-input`, `-list`, `-table`, `-toolbar-core`, `-decoration`, `-search` |

## Overview

`DocumentActions(session, resolver, text, history, available, find)` gives the groups of Word's Home tab, as far as
the word-processor plan's WL4 has them:

| Group | Items |
| --- | --- |
| History | Undo, redo (only with a `History`) |
| Styles | A gallery of the styles the document marks for it (`StyleNode.gallery`), by priority and name, each drawn in its own font, size and colour |
| Font | Font family and size (values the user may type), bold, italic, underline, strikethrough, superscript, subscript, font colour, highlight, clear formatting, the font dialog |
| Paragraph | Alignment and line spacing (choices), bullets, numbering, a multilevel list, numbered headings, restart and continue numbering, decrease and increase indent (half an inch, as Word's buttons), the paragraph dialog |
| Table | A new table of three rows and three columns in Table Grid, insert rows above and below and columns left and right, delete rows, columns and the table, merge and split cells, the table style (a choice of the sheet's table styles) |
| Editing | Find and Replace (only with a `FindReplace` of [`ember-search`](../ember-search/README.md)): a modeless dialog with Find Next, Replace and Replace All |

A toggle is pressed `"true"`, `"false"` or `"mixed"` over the selection's runs; at a caret it shows what typing
would get. A value or choice shows nothing where the selection holds more than one.

`font` and `paragraph` are the dialogs' fields for the selection (`FontSettings`, `ParagraphSettings`), each `None`
where the selection holds more than one value. `applyFont(before, after)` and `applyParagraph(before, after)` set only
the fields the user changed, as one step of the history. The two dialog items carry their forms (`DocumentForms.font`
and `DocumentForms.paragraph`, a `DialogForm` of `ember-toolbar-core`), which each platform draws as it draws any
form: the fields Word's dialogs have as far as WL2 has their properties, the selection's values in them, an empty
field or a mixed check box where the selection holds several. What the user leaves alone stays as it is; a value that
cannot be read keeps the dialog open with the reason (`not-a-size`, `not-a-length`, ...).

`findNext`, `replaceNext`, `replaceAll` and `findAgain` are the dialog's actions; the dialog opens with the last query,
or the selection within one paragraph. `correct(misspelling, word)` puts a suggestion of the spell check in place of a
misspelt word, as one step of the history.

`ActionText` holds the labels by key, in English and German, and names its language (`language`); an application lays
its own words over them with `++`, and an addition puts its own labels beneath them with `orElse`.

`Measures` shows and reads lengths as the language does: German in centimetres with a decimal comma, English in
inches with a point, spacing in points. Typed values may name `cm`, `mm`, `in`, `"` or `pt` and use either separator.

`DocumentInput.keys` are Word's keys in the neutral chord tables both platforms read: `Ctrl+L`, `E`, `R`, `J` align,
`Ctrl+Shift+N` sets Normal, `Ctrl+Alt+1` to `3` the headings. Placed before the standard tables they win where both
answer, so `Ctrl+E` centres and is no longer inline code. `DocumentInput.tab` is Word's Tab: in a list it moves the
item (Shift+Tab back), elsewhere it types a tab character; use it with `TabPolicy.IndentsUntilEscape`.
`DocumentInput.find(open, again, report)` are the search keys: `Ctrl+F` and `Ctrl+H` open the dialog, `F3` and
`Shift+F4` find the next match, `Shift+F3` the one before.

`DocumentViewOption` says how an editor shows the document: `Flow` and `Page` with a switch between them, or
`FlowOnly`, the continuous surface of a mail composer without pages. Pages need the page module's view, which the
application hands to the editor (WL5).

`DocumentStatus` is what the editors' status bars show: the words of the body (counted again only in the blocks that
changed), the language at the caret, and the labels of the page, the words and the zoom ("Seite 3 von 12", "1 Wort",
"125 %"); `DocumentStatus.nextZoom` goes by Word's zoom steps.

`EditorAddition` is what an application adds to an editor: toolbar groups after its own, and a ruler, as the Layout
group of [`ember-page-actions`](../ember-page-actions/README.md) does; one that `needsPages` is left out of an editor
without pages.

`ParagraphRuler` is the model of Word's ruler: the page of the caret's paragraph (`RulerPage`), its indents and tab
stops (`RulerState`), and what the pointer does to them. `drag(marker, to)` moves a `RulerMarker` (the first line's
indent, the hanging indent, the start indent with the first line, the end indent) as Word's markers move, on the
page and with half a centimetre left for the text; `addTab`, `moveTab` and `removeTab` change the first selected
paragraph's stops and give them to every selected paragraph. Each change is one step of the history. `step` is the
grid the editors snap to (a quarter centimetre, or an eighth of an inch in English), `RulerState.snap` the snapping.

## The ribbon

What a ribbon needs of the Word profile is here too, for both platforms ([the ribbon's plan](../docs/RIBBON-PLAN.md),
sections 5, 6 and 16); [`ember-ribbon`](../ember-ribbon/README.md) and
[`ember-fx-ribbon`](../ember-fx-ribbon/README.md) draw it. An application that mounts no ribbon links none of it.

| Type | Role |
| --- | --- |
| `DocumentRibbon.word`, `.mail` | The definition: Word's seven tabs and the contextual ones as far as the editor's own items go, and the one tab of a mail composer |
| `DocumentRibbon.FileTab`, `.onFileTab` | The File tab, which Word has before Home and the editor's own definition has not: the first module or application that puts a group on it makes it (the templates and the AutoCorrect options do), the others join by its id, `file` |
| `RibbonAddition` | What an `EditorAddition` adds to a ribbon: items of its own, their words, a fragment that places items. The page module's and the review's additions are such |
| `EditorParts` | What such items are made from: the session, the actions, the words, the shell, the profile's link and media policies |
| `RibbonOptions` | What an application says of its ribbon: icons, fragments, a last word over the definition, the state to start with and to store, the theme, the mode (`Auto`, the classic ribbon from 960 px of its own width, the single line below; or fixed) and the density |
| `DocumentActions.ribbonItems` | The 22 items a ribbon has and the toolbar does not, such as Format Painter, Link and Symbol; an application may put one into a toolbar's group of its own. Five open a dialog, a `DialogForm` as the font dialog is: `link` (Insert Link or Edit Link: the address as one types it, `www.` and a mail address get their scheme; at a caret also the text to show, behind which the caret then stands), `picture-url`, `alt-text` (a text of several lines), `insert-table-dialog` and `table-properties` |
| `EditorShell`, `ShellActions` | The editor around the document as 13 more items see it: its clipboard, pages and zoom, the ruler, printing, choosing a picture file |
| `RibbonText` | The ribbon's words in English and German: labels, one line of help for each control, fixed key tips |
| `ShortcutHints` | Which keys do what an item does, as the platform writes them |
| `RibbonSetup.model` | The `RibbonModel` of one editor from all of these |

An application's own tab is a fragment with items of its own:

```scala
object FileTab extends EditorAddition with RibbonAddition:
  override def ribbonItems(parts: EditorParts): Vector[ToolbarItem] =
    Vector(ToolbarAction("save", "Save", () => CommandState(true), () => { save(); Right(()) }))
  def ribbon(parts: EditorParts): RibbonFragment =
    new RibbonFragment().withTabs(
      new RibbonTab(
        "file",
        "File",
        Vector(
          new RibbonGroup(
            "document",
            "Document",
            Vector(GroupLayout.of(Column.Tall(new Control.Button("save", ControlSize.Large))))
          )
        )
      ) -> Place.First
    )
```

## Example

```scala
import ember.editor.actions.{ActionText, DocumentActions}

val actions = new DocumentActions(session, profile.resolver, ActionText.German, Some(history))
val groups  = actions.groups
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-actions" % "3.5.0"
```

## Tests

`DocumentActionsSpec` (15 tests: the groups, toggles, values, the gallery, both forms with a mixed selection and in
centimetres, `Measures`), on both rows.

## Related modules

- [`ember-toolbar-core`](../ember-toolbar-core/README.md) — the item kinds these actions are made of.
- [`ember-document-control`](../ember-document-control/README.md) and
  [`ember-fx-document-control`](../ember-fx-document-control/README.md) — the editors that show them.
