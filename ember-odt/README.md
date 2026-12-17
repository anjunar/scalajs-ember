# scala-ee-ui-ember-odt

ODT import and export of the Word profile: OpenDocument text 1.3, as LibreOffice and other office programs read
and write it, mapped to Ember's model and back. It stands on the ZIP and XML layer of `ember-docx` and shares its
errors, limits, media store and loss report, so that an application handles both formats alike. The same code runs
in the browser, on JavaFX and on a server.

| | |
| --- | --- |
| sbt ID | `ember-odt` (JVM row `ember-odtJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-odt` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.odt` |
| Production dependencies | `scala-ee-ui-ember-docx` and what it depends on (`-history` for tests) |

This is the ODT of WL10 in [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.13, decisions D-WL248 to
D-WL256; the evidence in appendix W).

## Overview

| Type | Role |
| --- | --- |
| `OdtImport.read` | An ODT file (or an `.ott` template) to a `Document` of the Word profile, with the losses |
| `OdtExport.write` | A document to an ODT file, with the losses |
| `OdtImported`, `OdtExported` | The results; the losses are `ember-docx`'s `DocxLoss`, named by kind and in OpenDocument's own words, never with text of the document |

Errors, limits and the media store are `ember-docx`'s: `DocxError` (an encrypted file is `Protected`, a package of
another kind `BadPackage`), `DocxLimits` and `DocxMediaStore`.

## Use

```scala
import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.odt.*

OdtImport.read(bytes, schema, store, generator).map {
  case Right(OdtImported(document, losses)) => // open it; show the losses
  case Left(error)                           => // error.kind names the fault
}
OdtExport.write(document, store) // Future[Either[DocxError, OdtExported]]
```

The schema is the Word profile's, with pages where the application has them (`Pages.profile()` of `ember-layout`);
a profile without sections, notes or fields reads a file without them and reports what it leaves out.

## What is mapped

Text with its run and paragraph formatting; paragraph and character styles, with Word's Normal and Heading 1 to 6
as LibreOffice's `Standard` and `Heading_20_1` to `Heading_20_6`; lists with their numbering definitions as list
styles; tables with merged cells, borders, shading, column widths, row heights and repeated header rows, and what a
table style gives them written on the cells and their text; hyperlinks; footnotes and endnotes; sections as page
styles with their size, margins, columns, page numbers and headers and footers with their first-page and even
variants; line numbers and hyphenation; page numbers, page counts, dates with Word's pictures, document properties
and sequences as fields; the table of contents; pictures and text boxes in the line; document properties.

OpenDocument has no break inside a paragraph, measures default tab stops from the margin only when told to, and
lets each page style stand alone where Word's sections carry headers over: the mapping writes and reads these as
LibreOffice does (D-WL249, D-WL250, D-WL255). A DOCX file read into Ember and written as ODT reports what DOCX's
import kept and ODT cannot carry.

What it does not carry, reported each time: comments; tracked changes (written and read as accepted); document
protection; mail merge data; table and list styles as styles; LibreOffice's numbered headings (chapter numbering);
the places of floating pictures and text boxes; bookmarks; embedded objects and drawings, but a shape with text,
which is read as a text box.

## Security

Part names are never file paths, a picture outside the package is never fetched, macros and scripts are neither
run nor carried, an encrypted file is refused, and the limits of `ember-docx` hold. The import is fuzz-tested on
both platforms: damaged content and styles are read or refused, never with an exception.

## Tests and tools

The specs run on both rows: a document of the profile written and read back, a file as LibreOffice writes it, the
cases LibreOffice reads otherwise, and the fuzz test. A program of the JVM test sources writes the check files of
appendix W:

| Program | What it does |
| --- | --- |
| `OdtHandcheck --write <folder> [<docx folder>]` | Writes the tests' sample and every DOCX of the folder (`target/word-handcheck`, made in Ember) as ODT, prints the losses by kind and whether the text reads back the same |
| `OdtHandcheck --read <folder>` | Reads every ODT of the folder, prints counts and losses, and compares a file LibreOffice wrote (`<name>.lo.odt`) with Ember's reading of the file it came from |

```
sbt "ember-odtJVM/Test/runMain ember.editor.odt.OdtHandcheck --write <folder>"
```

`tools/libreoffice/lo_check.py --odt` has LibreOffice read the exports and write them again as ODT, PDF and page
pictures; `tools/libreoffice/ember-pages.mjs` draws an ODT with Ember's page view (`documentEditor.mountOdt` of the
browser harness).
