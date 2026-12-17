# scala-ee-ui-ember-page-actions

Word's Layout, Header & Footer and References groups for the document editors: margins, orientation, size,
columns, breaks and the Page Setup dialog over the sections of [`ember-section`](../ember-section/README.md);
headers, footers, page numbers and dates with Word's Header & Footer tools; the table of contents, footnotes and
endnotes of [`ember-note`](../ember-note/README.md), captions and cross-references of
[`ember-field`](../ember-field/README.md); Word's Mailings group over the mail merge of `ember-field` and
[`ember-merge`](../ember-merge/README.md). Each is described once in the action model of
[`ember-actions`](../ember-actions/README.md) and drawn by the browser's and the JavaFX toolbar alike.

| | |
| --- | --- |
| sbt ID | `ember-page-actions` (JVM row `ember-page-actionsJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-page-actions` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.pageactions` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-section`, `-note`, `-field`, `-merge`, `-image`, `-actions`, `-toolbar-core` |

This is part of phases WL5, WL6 and WL10 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.12).

## Overview

| Type | Role |
| --- | --- |
| `PageActions` (object) | The `EditorAddition` an application hands to `DocumentEditorOptions` or `FxDocumentEditorOptions` (`additions`); its groups need pages, so an editor without them leaves it out; its ruler (`ruler`, `pageOf`) stands over the page of the caret's section |
| `PageActions` (class) | The group over one session: `group`, `form` (the Page Setup dialog), `insertBreak`, `sections`, `common` |
| `PageBreak` | What the Breaks list inserts: a page or column break, or a section break of each kind |
| `PageText` | The labels in English and German, under the editor's `ActionText`, whose own entries win |
| `HeaderFooterActions` (object, 3.1) | The addition with Word's Header & Footer group (Header, Footer, the Page Number list, the Date & Time list) and its Header & Footer tools (Different First Page, Different Odd & Even Pages, Link to Previous, Remove, Close) |
| `HeaderFooterActions` (class) | The groups over one session, `group` and `tools`: `edit`, `pageNumber`, `dateTime`, `setTitlePage`, `setOddEven`, `link`, `remove`, `close` |
| `PageNumberPlace` | Where the Page Number list puts the number: top, bottom, at the caret, "Page X of Y", the number of pages |
| `ReferenceActions` (object, 3.1) | The addition with Word's References group: Table of Contents, Insert Footnote and Endnote, the Next Footnote list, Convert, the Insert Caption and Cross-reference dialogs |
| `ReferenceActions` (class) | The group over one session, `group`: `tableOfContents`, `insertNote`, `goTo`, `convert`, `targets`, `captionForm`, `crossReferenceForm` |
| `NoteStep`, `ReferenceTarget` | A step of the Next Footnote list; a heading, caption or note a cross-reference can point to |
| `StoryText` | The labels of both groups in English and German, under the editor's `ActionText` |
| `MailingsActions` (object, 3.4) | The addition with Word's Mailings group: Select Recipients, Insert Merge Field, Preview Results with the record list, Finish & Merge, Normal Document |
| `MailingsActions` (class) | The group over one session, `group`: `selectRecipients`, `recipientsForm`, `insertMergeField`, `mergeFieldForm`, `togglePreview`, `goTo`, `finish`, `endMailMerge` |
| `RecordStep`, `MailingsText` | A step of the record list (first, previous, next, last); the group's labels in English and German |

The lists show what every section the selection touches shares, and nothing where the sections differ. A choice
sets its value in each of them and leaves the rest of each section's setup as it is; a section after them keeps
what it showed. The dialog shows lengths in the editor's unit (centimetres in German, inches in English), empty
fields where the sections differ, and changes only what the user changed, unless it applies to the whole document,
which takes every value it shows, as Word's does. It refuses margins that leave less than a centimetre for the text.
Every change is one step of the history.

The ruler of the editors stands over the page of the section the caret is in: its width, and its body between the
margins (the gutter on the start side); in a section of several columns the body is the first column.

The Layout group has, besides the page setup (3.3), Word's Line Numbers list with "Suppress for Current Paragraph",
the Hyphenation list, the Text Box button, and for a selected picture the Wrap Text and Position lists. Each choice
is one step of the history.

Header puts the caret into the header the caret's page shows, made where the section has none; Close puts it
back where it was in the body. The tools act on the section the header was opened for. A page number in the header
or footer is one step of the history with the header it makes. Insert Footnote puts the reference at the caret and
the caret into the new note; the Next Footnote list goes from reference to reference in document order, and from a
note to the next after its own reference. Insert Caption writes a paragraph in the Caption style with the label and
a sequence field; a cross-reference points to a heading, a caption or a note and shows its text, its number or its
page. Every command is one step of the history.

Select Recipients takes a list typed or pasted into a text area, the first line the columns, separated by commas,
semicolons or tabs, and says which line it cannot read; it shows the recipients there are. Insert Merge Field offers
their columns. Preview Results shows the first record in the merge fields, the record list goes through them; looking
at records is no step of the history, as in Word (D-WL227). Finish & Merge makes the editor's document every record
on pages of its own, as one step undo takes back (D-WL230); Normal Document ends the mail merge.

The four additions are `RibbonAddition`s too: in an editor with a ribbon ([`ember-ribbon`](../ember-ribbon/README.md),
[`ember-fx-ribbon`](../ember-fx-ribbon/README.md)) their items stand on the Insert, Layout, References and Mailings tabs, with a
contextual tab for the header and footer, and `PageText` and `StoryText` hold the words of those places.

## Example

```scala
import ember.editor.page.PageViews
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}

DocumentEditor.mount(
  container,
  None,
  DocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(PageViews.pages()),
    additions = Vector(PageActions, HeaderFooterActions, ReferenceActions, MailingsActions)
  )
)
```

On JavaFX the same with `FxPageViews.pages()` of [`ember-fx-page`](../ember-fx-page/README.md) and
`FxDocumentEditorOptions`.

## Installation

Available from 3.0.0; the Header & Footer and References groups from 3.1.0, the Mailings group from 3.4.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-page-actions" % "3.1.0"
```

## Tests

On both platforms: `PageActionsSpec` (10: the group in German or English, the lists over the selected sections, one
step of the history per choice, the breaks, the dialog's shared values and what it changes, typed lengths and
margins refused, the whole document, a dialog left alone, the ruler) and
`StoryActionsSpec` (8: the labels in both languages; Header and Close; the Page Number list; Different First Page
and Odd & Even; Link to Previous; Remove; notes, Next Footnote and Convert; the table of contents, a caption and a
cross-reference) and `MailingsActionsSpec` (7: the labels in both languages; only Select Recipients without
recipients; the list read and its wrong line named; Insert Merge Field; the preview and the record list outside the
history; Finish & Merge and its undo; Normal Document). The browser suite `document-editor-pages.spec.mjs` of `ember-integration` drives the groups in
the editor.

## Related modules

- [`ember-section`](../ember-section/README.md) — sections, page setup, headers and footers.
- [`ember-note`](../ember-note/README.md) — footnotes and endnotes.
- [`ember-merge`](../ember-merge/README.md) — Finish & Merge and recipients from CSV.
- [`ember-field`](../ember-field/README.md) — fields, the table of contents, captions and cross-references.
- [`ember-actions`](../ember-actions/README.md) — the action model both toolbars draw.
