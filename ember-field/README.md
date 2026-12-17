# scala-ee-ui-ember-field

Fields of the Word profile: page numbers, page counts, dates, document properties, running titles, sequences for
captions and cross-references as inline atoms whose text is computed; the table of contents as a block whose entries
are derived; the commands that insert them, and their JSON and HTML.

| | |
| --- | --- |
| sbt ID | `ember-field` (JVM row `ember-fieldJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-field` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.field` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-list`, `-note`, `-json`, `-html` (`-history` and `-document-formats` for tests) |

This is part of phase WL6 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.6, D-WL167 to D-WL169).

## Overview

| Type | Role |
| --- | --- |
| `FieldNode`, `FieldKind`, `ReferenceShow` | A field: an inline atom with its kind and the marks of its result; `cached` holds a result for readers that do not compute |
| `FieldValues`, `FieldContext`, `DateParts`, `DatePattern` | What a field shows, pure: from the document and what the context knows (the page, the pages, a clock, merge values) |
| `SequenceIndex`, `SequenceLabels` | The numbers of the sequences, per name in the order of the body, derived and never stored |
| `TocNode`, `TocSpec`, `TocEntries`, `TocEntry` | The table of contents: a block atom; its entries are the headings and outline levels up to its levels, with their numbers and pages |
| `FieldCommands`, `CaptionSpec` | Insert a field at the caret, a table of contents, a caption |
| `FieldExtension` | The nodes, the sequence index and the commands as an extension |
| `FieldJsonCodecs`, `FieldHtml` | Their JSON (`{"kind":"dateTime","pattern":"dd.MM.yyyy"}`) and HTML |

The kinds are Word's most used ones: `PageNumber` (`PAGE`), `PageCount` (`NUMPAGES`), `SectionPages`,
`DateTime(pattern)` in Word's patterns (`DATE`, `TIME`), `DocumentProperty(name)` from the metadata, `StyleRef(style)`
for running titles, `Sequence(name)` for captions (`SEQ`), `CrossReference(target, show)` to a heading, a caption or
a note (`REF`, `PAGEREF`, `NOTEREF`), `MergeField(name)`, and `Raw(instruction)` for a field code Ember does not
compute, which shows its cached result and is carried unchanged.

What a field shows is never written into the document while editing. A field that depends on the pages
(`FieldKind.onPages`) is computed from the layout in the page view, where each page gives its own `FieldContext`; the
flow view and the HTML export know no page and show its `cached` result or `#`. A date needs a clock, which the
platform gives (`FieldContext.now`); `FieldHtml.withContext` exports with one. A cross-reference whose target is gone
shows Word's "Error! Reference source not found." (German where the context's language is).

A caption is a paragraph in the `Caption` style: the label, a `Sequence` field named like it, and the text, as Word's
Insert Caption makes it (D-WL169). A cross-reference with `ReferenceShow.Number` to it shows its label and number
("Figure 2"); to a numbered heading its number, to a note the note's number. The table of contents lists headings and
paragraphs with an outline level in their resolved format (Word's Heading styles have one); the views draw its
entries, and the HTML export writes it as an empty `nav`.

## The profile's addition

The page modules add fields with notes and sections; `ember-document-formats` and the editors do not depend on this
module, so the mail profile pays nothing for it:

```scala
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.field.*
import ember.editor.note.*

val references = ProfileAddition(
  "references",
  generator => Vector(NoteExtension(generator), FieldExtension(generator)),
  NoteJsonCodecs.json ++ FieldJsonCodecs.json,
  NoteHtml.html ++ FieldHtml.html
)
val profile = new DocumentProfile(additions = Vector(references))
```

## Example

```scala
session.dispatch(FieldCommands.InsertField, FieldKind.PageNumber)
session.dispatch(RichText.InsertText, " of ")
session.dispatch(FieldCommands.InsertField, FieldKind.PageCount)
FieldValues.valueOf(document, field, FieldContext(page = Some("3"), pageCount = Some(12)))   // "3", then "12"
DatePattern.format(DateParts(2026, 12, 17), "d. MMMM yyyy", "de")                            // "17. Dezember 2026"
```

## Installation

Available from 3.1.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-field" % "3.1.0"
```

## Tests

On both platforms: `FieldSpec` (16: inserting a field, one undo step, after a field or a note between two atoms, the cached result without pages, dates in
English and German, document properties, running titles, merge fields, captions per label, cross-references of each
kind and a missing target, the table of contents and where it goes, where fields may stand, a JSON round trip of every
kind, the HTML with and without a clock, the sequence index over random edits).

## Related modules

- [`ember-note`](../ember-note/README.md) — footnotes and endnotes, whose numbers cross-references show.
- [`ember-section`](../ember-section/README.md) — headers and footers, where page fields live.
- [`ember-layout`](../ember-layout/README.md) — the pages the page fields count.
