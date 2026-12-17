# scala-ee-ui-ember-page-actions

Word's Layout group for the document editors: margins, orientation, size, columns, breaks and the Page Setup
dialog, over the sections of [`ember-section`](../ember-section/README.md), described once in the action model of
[`ember-actions`](../ember-actions/README.md) and drawn by the browser's and the JavaFX toolbar alike.

| | |
| --- | --- |
| sbt ID | `ember-page-actions` (JVM row `ember-page-actionsJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-page-actions` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.pageactions` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-section`, `-actions`, `-toolbar-core` |

This is part of phase WL5 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.12).

## Overview

| Type | Role |
| --- | --- |
| `PageActions` (object) | The `EditorAddition` an application hands to `DocumentEditorOptions` or `FxDocumentEditorOptions` (`additions`); its groups need pages, so an editor without them leaves it out; its ruler (`ruler`, `pageOf`) stands over the page of the caret's section |
| `PageActions` (class) | The group over one session: `group`, `form` (the Page Setup dialog), `insertBreak`, `sections`, `common` |
| `PageBreak` | What the Breaks list inserts: a page or column break, or a section break of each kind |
| `PageText` | The labels in English and German, under the editor's `ActionText`, whose own entries win |

The lists show what every section the selection touches shares, and nothing where the sections differ. A choice
sets its value in each of them and leaves the rest of each section's setup as it is; a section after them keeps
what it showed. The dialog shows lengths in the editor's unit (centimetres in German, inches in English), empty
fields where the sections differ, and changes only what the user changed, unless it applies to the whole document,
which takes every value it shows, as Word's does. It refuses margins that leave less than a centimetre for the text.
Every change is one step of the history.

The ruler of the editors stands over the page of the section the caret is in: its width, and its body between the
margins (the gutter on the start side); in a section of several columns the body is the first column.

## Example

```scala
import ember.editor.page.PageViews
import ember.editor.pageactions.PageActions

DocumentEditor.mount(
  container,
  None,
  DocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(PageViews.pages()),
    additions = Vector(PageActions)
  )
)
```

On JavaFX the same with `FxPageViews.pages()` of [`ember-fx-page`](../ember-fx-page/README.md) and
`FxDocumentEditorOptions`.

## Installation

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-page-actions" % "3.0.0"
```
