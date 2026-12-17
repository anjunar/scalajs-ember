# Moving from scala-ee-ui-ember 3.0 to 3.1

3.1 is phase WL6 of [WORD-LEVEL-PLAN.md](WORD-LEVEL-PLAN.md) with stage DX3: headers and footers with their
variants, footnotes and endnotes, fields, the table of contents, captions, cross-references and lines between
columns, on the pages of both platforms and in Word's Header & Footer and References groups, and all of them, with
sections, in DOCX files. It adds to 3.0 and breaks nothing an application calls (section 4): code that compiles
against 3.0 compiles against 3.1 unchanged.

To move, change the version of every Ember artifact to 3.1.0 at once. To give users the new features, do what
section 1 says; nothing else is needed.

## 1. What an application adds

**The profile.** `Pages.profile()` of `ember-layout` now adds the nodes, JSON and HTML of `ember-note` and
`ember-field` to those of `ember-section`. An application that builds its Word profile with `Pages.profile()` or
`Pages.addition` gets them without a change. One that adds `SectionExtension` by hand adds `NoteExtension` and
`FieldExtension` too, or its documents cannot hold notes and fields.

**The toolbar.** The Header & Footer group, its contextual tools and the References group are additions of
`ember-page-actions`, beside the Layout group:

```scala
import ember.editor.pageactions.{HeaderFooterActions, PageActions, ReferenceActions}

additions = Vector(PageActions, HeaderFooterActions, ReferenceActions)
```

Their labels are English and German (`StoryText`), under the editor's `ActionText`, whose own entries win.

**The views.** The page views of `ember-page` and `ember-fx-page` show the headers, footers, notes, fields and the
table of contents of a document without a change. `DocumentEditor` and `FxDocumentEditor` call
`DocumentPages.attachFlow` and `FxDocumentPages.attachFlow` for the continuous view, which the page modules use to
list the notes after the body; an application that mounts the views itself without those editors calls them as
well.

**DOCX.** `ember-docx` reads and writes sections, headers and footers, notes, fields and the table of contents
as these nodes where the profile has them, as one from `Pages.profile()` does; an application that reads DOCX into
such a profile gets them without a change. A profile without the nodes of `ember-section`, `ember-note` and
`ember-field` keeps them in the file's own form, as 3.0 did. A document written by 3.1 has a `w:sectPr` with A4
and Word's Normal margins where it has no section, so that every reader shows the page Ember shows.

## 2. New modules and dependencies

| Artifact | What it is |
| --- | --- |
| `scala-ee-ui-ember-note` | Footnotes and endnotes as stories under their reference, numbered by a derived index |
| `scala-ee-ui-ember-field` | Fields (page numbers, page counts, dates, properties, running titles, sequences, cross-references, merge fields), the table of contents and captions |

`ember-layout`, `ember-page`, `ember-fx-page` and `ember-page-actions` depend on both now, and `ember-docx` on both
and on `ember-section`. The controls and `ember-document-formats` do not: the mail and text profiles pull no page
module and pay nothing for them (5.12 of the plan).

## 3. Documents

A document of 3.1 can hold node types 3.0 does not know: `HeaderFooterNode` under a section,
`NoteNode` in the text, `FieldNode` and `TocNode`, the property `OddEvenPages` on the first section's setup, and
DOCX's carriers of sections and field codes (`ember.docx.section-extras/1`, `ember.docx.field-code/1`).
3.0 refuses such a document under `UnknownNodePolicy.Strict` (`DecodeError.UnknownNodeType`,
`DecodeError.UnknownProperty`) and keeps those parts as unsupported ones under `UnknownNodePolicy.Preserve`. A
document without them is read by both, as before. An outline level of body text, which a style based on a heading
can give (`"level":0`, `OutlineLevel.BodyText`), is an invalid value to 3.0.

The HTML export writes no header or footer, since a section break's stories are not written with it, a note's
reference as its number raised (`<sup>1</sup>`) without the note's text (D-WL170 of the plan), a field as what it
shows in a `span`, and a table of contents as an empty `nav`, as HTML has no pages.

Applications that style the pages themselves meet new attributes: `data-ember-header-copy` on the copies of a
header or footer on the pages where it is not edited (they are `aria-hidden` as well),
`data-ember-story-active` on every area of the story the selection is in, `data-ember-column-line` on a column
with a line before it, and the box `.ember-page-probes` in the view's measuring host. On JavaFX the lines between
columns have the style class `ember-fx-column-line`.

## 4. API

TASTy-MiMa compared every 3.0.0 artifact with its 3.1.0-SNAPSHOT counterpart at `3e98fd7`, 41 Scala.js and 38 JVM
artifacts (appendix T.6 of the plan). It found no problem in 77 of them, and in the two rows of `ember-docx` the
same nine, all of them members of package-private types (`private[docx]`), which no application can name: the
constructors of `BodyWriter`, `ReadContext` and `PictureWriter`, `apply`, `copy` and the constructor of
`Inline.Foreign`, `BodyReader.blocks`, `Blocks.build` and `Fields.hyperlinks`. 3.1 has new types, objects and
concrete methods only; no field of an existing case class and no abstract member of a trait an application
implements is new. A measurer of `ember-layout` of its own mixes in `StoryMeasurer` to give headers and footers
their heights and a note's reference its line; one that does not gives pages no header or footer height and puts
every reference on the last line of its block, as in 3.0. The measurers of both page views mix it in.
