# scala-ee-ui-ember-document-formats

The Word profile, its headless half (docs/WORD-LEVEL-PLAN.md, section 7): the formats of
`ember-format`'s marks, properties and styles, and the set of extensions a session of the profile is
built from. The twin of `ember-standard-formats`; the views come with `ember-document` (browser) and
`ember-fx-document` (JavaFX).

| | |
| --- | --- |
| sbt ID | `ember-document-formats` (JVM row `ember-document-formatsJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-document-formats` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`), from 3.5.0 |
| Scala package | `ember.editor.document` |
| Production dependencies | `scala-ee-ui-ember-format`, `scala-ee-ui-ember-standard-formats`, `scala-ee-ui-ember-decoration` |

## Overview

* **`DocumentProfile`**: the extensions of a session (the rich text with styles and Enter's following
  style, lists, code, links, images, tables), a new document with the default template in its head, and
  the profile's JSON, HTML and HTML import. One instance shares one `FormatMarkResolver` between the
  style-aware toggle and the HTML shapes.
* **JSON**: `FormatJsonCodecs` has a codec for every mark and every block property of `ember-format`,
  `StyleJsonCodecs` for the style sheet and its styles; `DocumentJsonSupport.everything` is the whole
  profile. Lengths are EMU, colours `"auto"`, `"#rrggbb"` or an object with the theme slot.
* **HTML**: `DocumentSemantics` gives paragraphs, headings and runs their resolved formatting as typed
  CSS through `HtmlSemantics.shapeIn` (`FormatCss`); `HtmlExport.render` writes it inline, as a mail body
  needs. Bold, italic, a plain underline, strike-through and code stay `strong`, `em`, `u`, `s` and
  `code`. `lang` says the language: on the editor's root the document's, on a block where it differs
  from the document's, on a run where it differs from its block's.
* **HTML import**: `DocumentHtmlImport` reads an element's `style` into marks and paragraph
  properties, and Word's dialect: its `Mso` classes as styles of the default template, its `o:p`
  elements unwrapped, its `mso-` declarations left out. What the export writes comes back with the same
  resolved formatting.
* **The look**: `DocumentLook` works out from the model alone how a block and a run look, in CSS pixels:
  margins, padding, borders, shading, first line, line pitch; font, size, colour, decorations, position,
  capitals. Both views are tested against it, the browser's and JavaFX's, on `DocumentSample`, a document
  with a property or two per paragraph and fixed ids: so a document formatted on one platform shows the
  same formatting on the other (WL2).
* **Spelling**: `DocumentSpelling.decorations(checker, resolver)` is the spell check of the profile on the
  decoration layer of [`ember-decoration`](../ember-decoration/README.md): each run in the language its
  formatting resolves to, the runs marked `NoProof` and code blocks left out (WL4).

## Installation

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-document-formats" % "3.5.0"
```

## Quick start

```scala
val profile   = new DocumentProfile()
val generator = NodeIdGenerator.sequential("n")
val resolved  = ExtensionResolver.resolve(profile.extensions(generator)).toOption.get
val document  = profile.emptyDocument(resolved.schema, generator).toOption.get

val json = DocumentJson.encodeToString(document, profile.json)
val html = HtmlExport.render(document, profile.html)
```

## Losses

HTML carries a paragraph style only as Word's class name (`class="MsoQuote"`), which the import
reads back for the styles of the default template; any other style comes back as the formatting it
gave. What a paragraph's style gives its text through a tag (`em` for the italic of Quote) comes back
as direct formatting of the same look. What CSS has no form for is not written: keep with next, keep lines together, widow control, contextual spacing, the border between
paragraphs, tab stops, the outline level and the numbering. "At least" line spacing comes back as
"exactly"; Word's border styles become the nearest of CSS's four, its underline kinds the nearest of
CSS's five.
