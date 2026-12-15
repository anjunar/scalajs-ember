# scalajs-ember-standard-formats

The format adapters of Ember's standard node types: HTML import, JSON codecs and Markdown rules. Headless and
cross-built: the same code runs on Scala.js and on the JVM. No DOM, no UI runtime, no renderer.

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-standard-formats` (JVM row: sbt ID `scalajs-ember-standard-formatsJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.standard` |
| Production dependencies | `scalajs-ember-core`, `scalajs-ember-rich-text`, `scalajs-ember-list`, `scalajs-ember-link`, `scalajs-ember-code`, `scalajs-ember-image`, `scalajs-ember-table`, `scalajs-ember-markdown`, `scalajs-ember-json`, `scalajs-ember-html` |

## Overview

Until 2.0 these files were part of [`ember-standard`](../ember-standard/README.md). 2.1 moved everything that knows
no view into this module, in the same package, so that a JVM application (a JavaFX editor, a server that converts
documents) can read and write Ember's standard formats without the browser view. `ember-standard` depends on this
module, so code that uses `scalajs-ember-standard` compiles unchanged.

| | |
| --- | --- |
| `MarkdownRules` / `MarkdownSupports` | Markdown syntax → node types and back |
| `StandardJsonCodecs` / `StandardJsonSupport`, `ImageJsonSupport` | the built-in JSON codecs |
| `StandardHtmlImport` and `ParagraphHtmlImport`, `RichTextHtmlImport`, `ListHtmlImport`, `LinkHtmlImport`, `CodeHtmlImport`, `ImageHtmlImport` | HTML fragment import rules |
| `StandardMarkTags` | the table that turns the five built-in marks into HTML tags |
| `ParagraphSemantics`, `RichTextSemantics`, `ListSemantics`, `LinkSemantics`, `CodeSemantics`, `ImageSemantics` | the semantic HTML of the standard node types (`article`, `p`, `h1`, `ul`, `a`, `pre`, `img`, ...) |
| `TableFormats` | tables in every format: semantic HTML, JSON codecs, the GFM Markdown rule, HTML import rules |

`Identity` is internal (`private[standard]`): whether a node carries its ID into the HTML output.

The `*Support` objects of `ember-standard` keep their 2.0 members: they forward to the objects here (the same
instances) and add the views for `ember-ui`. Since this module has no renderer, a JVM application gets each node's
`HtmlShape` from the semantics but writes the HTML itself.

Every adapter is still its own value; nothing is registered as one bundle (see the reasons in
[`ember-standard`](../ember-standard/README.md#why-this-is-a-separate-module)).

Tables are opt-in, as before: no bundle includes them, so add `TableFormats.json`, `.markdownRules` and
`.htmlImport` to what you use. The module depends on `ember-table` for them; on Scala.js the linker leaves their code
out unless `TableFormats` is reached.

## Installation

The module exists from 2.1.0, which is not released yet; until then `sbt publishLocal` in this repository provides
`2.1.0-SNAPSHOT`.

```scala
libraryDependencies += "com.anjunar" %% "scalajs-ember-standard-formats" % "2.1.0"
```

In sbt 2, `%%` picks the row by the project's platform: `_sjs1_3` in a Scala.js project, `_3` on the JVM.

## Tests

```bash
sbt --server "scalajs-ember-standard-formats/Test/testOnly *" "scalajs-ember-standard-formatsJVM/Test/testOnly *"
```

`HtmlImportSpec`, `HtmlSecuritySpec`, `MarkdownDocumentSpec`, `ReviewFormatProbeSpec` and
`StandardJsonRoundTripSpec` moved here with the code and run on both platforms. `TableFormatsSpec` (2.1) runs the table
formats on both and writes a document as HTML from the semantics alone, then imports it again: Markdown, JSON and HTML
round-trip on the JVM as in the browser.
