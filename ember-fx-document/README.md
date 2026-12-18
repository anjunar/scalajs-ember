# scala-ee-ui-ember-fx-document

The Word profile on JavaFX: paragraphs, headings and table cells with the formatting
[`ember-format`](../ember-format/README.md) resolves for them, for [`ember-fx`](../ember-fx/README.md)'s document view.
The JavaFX twin of `ember-document-formats`' HTML, which shows the same formatting in the browser.

| | |
| --- | --- |
| sbt ID | `ember-fx-document` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-document` |
| Platforms | JVM (`_3`), JavaFX 25 |
| Scala package | `ember.editor.fxdocument` |
| Production dependencies | `scala-ee-ui-ember-fx`, `scala-ee-ui-ember-fx-standard`, and the JVM rows of `core`, `rich-text`, `format`, `table`, `document-formats` |

## Overview

| Node | View |
| --- | --- |
| Root | A column whose blocks space themselves: no space of the theme between them |
| Paragraph, heading | A decorated `FxTextBlock` with the block's style ([`FxFormatting.block`](src/main/scala-3/ember/editor/fxdocument/FxFormatting.scala)) and each run's ([`FxFormatting.text`](src/main/scala-3/ember/editor/fxdocument/FxFormatting.scala)) |
| Table cell | `ember-fx-standard`'s cell with its shading and the vertical alignment of its content |
| Everything else | As `ember-fx-standard` shows it |

`FxDocumentViews.of(profile).support` is the lot, `FxDocumentViews.theme` the theme of a Word document (Calibri 11,
black text).

A paragraph's look comes from the styles in the head, so its view reads the document. When a style changes, the
session's indexes name every paragraph it reaches (`StyleUsage`) and every neighbour whose shared border or contextual
spacing changes with it (`BlockNeighbours`); the projection updates their views, which resolve again.

### Units

JavaFX measures in CSS pixels, 96 to the inch, like the browser: a length of the model is the same number of pixels on
both, a font of 11 points is 14.67 pixels on both.

### What is native, what is emulated

Section 8 of [docs/WORD-LEVEL-PLAN.md](../docs/WORD-LEVEL-PLAN.md):

| Property | On JavaFX |
| --- | --- |
| Font, size, colour, bold, italic, strike-through, plain underline | The `Text`'s own |
| Alignment (distributed as justified), padding, shading, border | The flow's and its frame's own; a double or a wave border is drawn single |
| Space before and after | The block's margin in the column; they add up, as in Word |
| Indents | The margin; a border stands its width and its space outside the indent |
| First line | A spacer ahead of the text; a hanging line a node of negative width, the hang in the padding unless a border or a shading shows it |
| Line spacing | `TextFlow.lineSpacing`, from the font's single line; the bottom padding gives the last line the rest of its height, which a `TextFlow` leaves out |
| Tab stops | Left stops through `TabStopPolicy`, the hanging indent's too; Word's default stops every half inch from the column's edge |
| Highlight | A path behind the run |
| Underline of a kind or colour | Paths over the run: single, thick, double, dotted, dashed, wavy |
| Superscript, subscript | Two thirds of the size, shifted |
| All capitals | Mapped where they are shown; the model keeps its text |
| Small capitals | Synthetic: lower case as capitals at 80 % |
| Hidden text | Dotted underline, as Word shows it with formatting marks |

Waiting: character spacing (JavaFX has no API for it), centre, right and decimal stops and leaders (they need a
measured spacer, as the browser does), a larger font on the last line ends short by its own leading.

## Example

```scala
import ember.editor.document.DocumentProfile
import ember.editor.fx.*
import ember.editor.fxdocument.FxDocumentViews

val profile = new DocumentProfile()
val view    = FxDocumentView.create(session, FxDocumentViews.of(profile).support, FxDocumentViews.theme)
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-document" % "3.5.0"
```

## Tests

```bash
sbt --server "ember-fx-document/Test/testOnly *"
```

On the JavaFX application thread, in a forked JVM, in a window; cancelled without a display.

`FxDocumentViewsSpec` checks each property the flow view shows: alignment, indents, space before and after, first
line and hanging indent, line spacing, borders and shading, tab stops, contextual spacing and border groups between
neighbours, every character property, a table cell, a dark page, and a style change that redraws every paragraph it reaches. The
emulations are checked by their geometry and by the pixels of a snapshot.

## Related modules

- [`ember-document-formats`](../ember-document-formats/README.md) — the same profile as JSON and HTML.
- [`ember-fx-standard`](../ember-fx-standard/README.md) — the views of the standard nodes.
