# scalajs-ember-standard-formats

The format adapters of Ember's standard node types: HTML import, JSON codecs and Markdown rules. Headless and
cross-built: the same code runs on Scala.js and on the JVM. No DOM, no UI runtime, no renderer.

| | |
| --- | --- |
| sbt ID / artifact | `scalajs-ember-standard-formats` (JVM row: sbt ID `scalajs-ember-standard-formatsJVM`) |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.standard` |
| Production dependencies | `scalajs-ember-core`, `scalajs-ember-rich-text`, `scalajs-ember-list`, `scalajs-ember-link`, `scalajs-ember-code`, `scalajs-ember-image`, `scalajs-ember-markdown`, `scalajs-ember-json`, `scalajs-ember-html` |

## Overview

Until 2.0 these files were part of [`ember-standard`](../ember-standard/README.md). 2.1 moved the 14 files that know
no view into this module, in the same package, so that a JVM application (a JavaFX editor, a server that converts
documents) can read and write Ember's standard formats without the browser view. `ember-standard` depends on this
module, so code that uses `scalajs-ember-standard` compiles unchanged.

| | |
| --- | --- |
| `MarkdownRules` / `MarkdownSupports` | Markdown syntax → node types and back |
| `StandardJsonCodecs` / `StandardJsonSupport`, `ImageJsonSupport` | the built-in JSON codecs |
| `StandardHtmlImport` and `ParagraphHtmlImport`, `RichTextHtmlImport`, `ListHtmlImport`, `LinkHtmlImport`, `CodeHtmlImport`, `ImageHtmlImport` | HTML fragment import rules |
| `StandardMarkTags` | the table that turns the five built-in marks into HTML tags |

The 14th file, `Identity`, is internal (`private[standard]`): whether a node carries its ID into the HTML output. It
knows only `ember-html`'s `RenderProfile`; today the HTML semantics in `ember-standard` use it.

Every adapter is still its own value; nothing is registered as one bundle (see the reasons in
[`ember-standard`](../ember-standard/README.md#why-this-is-a-separate-module)).

Not here yet: the HTML semantics (`ParagraphSupport.semantics` and the other `*Support` objects) and the table
formats (`TableSupport.json`, `.markdownRules`, `.htmlImport`) sit in objects that also hold the browser views, and
stay in `ember-standard` for now.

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
`StandardJsonRoundTripSpec` moved here with the code and run on both platforms.
