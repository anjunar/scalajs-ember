# scala-ee-ui-ember-merge

Word's Finish & Merge for the Word profile: the main document of a mail merge with the values of its recipients,
every record on pages of its own or one document a record, and recipients read from CSV or tab-separated text. The
mail merge's model, the recipients in the head and the preview of a record, is
[`ember-field`](../ember-field/README.md)'s; Word's Mailings group is
[`ember-page-actions`](../ember-page-actions/README.md)'s.

| | |
| --- | --- |
| sbt ID | `ember-merge` (JVM row `ember-mergeJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-merge` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.merge` |
| Production dependencies | `scala-ee-ui-ember-core`, `-field`, `-section` (`-history` and `-document-formats` for tests) |

This is part of phase WL10 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.13, D-WL228 and D-WL229).

## Overview

| Type | Role |
| --- | --- |
| `MailMerge` | `merge`: every record in one document; `letters`: one document a record; `letter`: the main document with one record's values |
| `MergeError` | Why a merge did not come about: no recipients, no record, or a rule of the schema the result broke |
| `MergeTable` | `parse`: recipients from text whose first line names the columns; `render`: recipients as CSV |
| `MergeTableError` | The line a list could not be read at, and why |

A merge field becomes a run with the field's formatting and the record's value, joined to the runs beside it; an
empty value leaves nothing. Every other field stays a field, so page numbers count on the merged pages. In one
document every record after the first begins with a section break to a new page that carries the first section's
page setup in full, copies of its headers and footers and page numbers from 1, as Word's "Edit Individual
Documents" puts each letter on pages of its own. The first record keeps the main document's node ids, the later ones
get new ones, and a cross-reference in a record points into that record. The recipients leave the head.

`MergeTable` takes the separator from the header line: the first tab, semicolon or comma outside quotes, so a list
from a German spreadsheet reads as one from an English one. Values follow RFC 4180: in double quotes a value may
hold the separator, line breaks and `""` for a quote. Blank lines are skipped; a line with more values than columns
is an error that names it.

## Example

```scala
import ember.editor.field.FieldCommands
import ember.editor.merge.{MailMerge, MergeTable}

MergeTable.parse("Vorname;Name\nAda;Lovelace\nGrace;Hopper") match
  case Right(recipients) => session.dispatch(FieldCommands.SetMergeData, recipients)
  case Left(error)       => println(s"line ${error.line}: ${error.message}")

MailMerge.merge(session.document)    // Right(one document, a record on pages of its own)
MailMerge.letters(session.document)  // Right(a document for each record)
```

## Installation

Available from 3.4.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-merge" % "3.4.0"
```

## Tests

On both platforms: `MailMergeSpec` (9: every record on pages of its own after a section break, with the first
section's page setup, its headers and page 1; a cross-reference into its own record; a merged document the editor
opens and JSON keeps; one letter per record; a merge without records; recipients from CSV, semicolons and tabs with
quotes; the line of what cannot be read; writing back what was read). The JavaFX page view's `FxMailMergeSpec` and
the browser's `page-mailings.spec.mjs` show the merged pages.

## Related modules

- [`ember-field`](../ember-field/README.md) — merge fields and the mail merge in the head.
- [`ember-section`](../ember-section/README.md) — the sections each record begins.
- [`ember-page-actions`](../ember-page-actions/README.md) — Word's Mailings group.
