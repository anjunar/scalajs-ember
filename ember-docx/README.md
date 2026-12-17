# scala-ee-ui-ember-docx

DOCX import and export of the Word profile: the ZIP container, the package with its content types and
relationships, a bounded XML reader, the mapping of WordprocessingML to Ember's model and back, and the
preservation of everything Ember does not map, where it stands. The same code runs in the browser, on JavaFX and
on a server.

| | |
| --- | --- |
| sbt ID | `ember-docx` (JVM row `ember-docxJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-docx` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.docx` |
| Production dependencies | `scala-ee-ui-ember-document-formats`, `-section`, `-note`, `-field` and what they depend on (`-history` for tests) |

This is DX1 to DX3 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.10, appendix B; the evidence in
appendices P, Q and T).

## Overview

| Type | Role |
| --- | --- |
| `DocxImport.read` | A DOCX file to a `Document` of the Word profile, with the losses |
| `DocxExport.write` | A document to a DOCX file, with the losses |
| `DocxImported`, `DocxExported`, `DocxLoss`, `DocxLossKind` | The results: what could neither be carried over nor kept is named by kind and in WordprocessingML's own words, never with text of the document |
| `DocxError` | Why a file was refused: a ZIP, package, XML or limit fault, a password, an OpenDocument file, a namespace that must be understood |
| `DocxLimits` | The limits a reader of untrusted files works under: archive, entries, sizes, compression ratio, XML depth |
| `DocxMediaStore` | Where pictures and embedded files go: the application's media service; `DocxMediaStore.inMemory` for tests |
| `DocxFormat.addition` | The carriers as an addition of the Word profile: their extension and JSON |
| `PreservedPartNode`, `DocxPartContent`, `DocxRelationship`, `DocxIncoming` | A part Ember carries without interpreting it: settings, fonts, headers, notes, pictures, with its relationships and their ids |
| `DocxRunExtras`, `DocxParagraphExtras`, `DocxTableExtras` | A run, paragraph, table, row or cell as the file wrote it: what Ember does not model of its properties |
| `DocxWrap`, `DocxBlockWrap`, `DocxWrapper` | The elements around mapped content: content controls, smart tags, simple fields, revisions |
| `DocxDrawing` | A picture's drawing as the file wrote it: crop, rotation, effects, a floating picture's anchor |
| `DocxSectionExtras` | A section as the file wrote it: what Ember does not model of its `w:sectPr`, with the references of its headers and footers |
| `DocxFieldCode` | A field's code as the file wrote it, written back while the field is of the kind it was read as |

## Use

```scala
import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.document.DocumentProfile

val profile = new DocumentProfile(additions = Vector(DocxFormat.addition(media = mediaPolicy)))
val schema  = ExtensionResolver.resolve(profile.extensions(generator)).toOption.get.schema

DocxImport.read(bytes, schema, store, generator).map {
  case Right(DocxImported(document, losses)) => // open it; show the losses
  case Left(error)                            => // error.kind names the fault
}
DocxExport.write(document, store) // Future[Either[DocxError, DocxExported]]
```

The store is the application's. The import hands it every binary part and keeps the reference it gets; the export
asks it for the bytes again. A reference must pass the profile's media policy, and its address must be one the
application's views can load: the in-memory store's `media/n.png` resolves against nothing in a browser.

Given the pages' `FieldContext` (`DocxExport.write(document, store, fields, limits)`), the export writes the page
numbers of a table of contents and of page references, and the values of the page fields made in Ember; without
it, it marks those fields for Word to update.

## What is mapped

Text, run and paragraph formatting, styles with the theme's fonts and colours, hyperlinks, document properties,
tables with merged cells and table styles, numbering with lists where numbered paragraphs nest cleanly, and
pictures in the line and floating ones (shown in the line until floating objects come). Equations, charts,
diagrams, shapes, text boxes, VML, embedded objects and alternative content are foreign objects: kept where they
stand, written back as they came, and shown by the picture the file has for them or as a box with their name.

Since DX3, sections with their page setup and breaks, headers and footers with their first-page and even
variants, footnotes and endnotes, the fields Ember computes (page numbers and counts, dates, document properties,
running titles, sequences, merge fields), cross-references to bookmarks, other plain fields with their result, and
Word's table of contents are nodes of `ember-section`, `ember-note` and `ember-field`, where the profile has them
(`Pages.profile()` of `ember-layout`); a profile without them keeps them as DX1 did. Bookmarks stay where they
stand and are the targets of references; a nested field, a form field, an index and a link field stay as Word
wrote them. Comments and revisions come with DX4. Appendix B of the plan has every element.

What Ember maps is written back into the elements the file had: a value Ember does not change is written as the
file wrote it, so that a document read and written again is the same file in everything Ember did not touch.

## Security

Part names are never file paths, external relationships are never fetched, macros are neither run nor carried,
an embedded document is bytes and is never opened, and `altChunk` content is reported, not imported. The limits
are checked before the work they bound. The container, the XML reader and the mapping, sections, fields and notes
included, are fuzz-tested on both platforms.

## Tests and tools

The specs run on both rows. Three programs of the JVM test sources read folders outside the repository, with
Ember's own reader only, and print counts, never a name or a word of a file:

| Program | What it does |
| --- | --- |
| `CorpusRun` | Import, export, import again: whether the model and the carriers stay the same, the losses, the times; `--write` and `--dx3` write exports for the LibreOffice check (`tools/libreoffice`) |
| `SchemaCheck` | The exports against the transitional schemas of ECMA-376, against the originals' own errors |
| `NumberingCensus`, `DrawingCensus` | Counts of the numbering and of the drawings of a corpus |

```
sbt "ember-docxJVM/Test/runMain ember.editor.docx.CorpusRun --threads 8 <folder>"
```
