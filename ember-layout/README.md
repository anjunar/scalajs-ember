# scala-ee-ui-ember-layout

The page composer of the Word profile: the blocks of a body and its sections in, pages out, with their
columns and the parts of blocks that stand in each. Pure and deterministic for given measurements, the same on
Scala.js and the JVM; the platforms measure their views through the `BlockMeasurer` SPI.

| | |
| --- | --- |
| sbt ID | `ember-layout` (JVM row `ember-layoutJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-layout` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.layout` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-section`, `-note`, `-field`, `-document-formats` |

This is part of phases WL5 and WL6 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.7.2, 5.7.3 and 5.7.6).

## Overview

| Type | Role |
| --- | --- |
| `BlockMeasurer`, `BlockExtent`, `BreakPoint`, `ForcedBreak` | The SPI: a block's height with its space before and after, and its lines or rows where they are needed |
| `LayoutInput`, `LayoutSection`, `LayoutBlock`, `BlockRules`, `BlockKind`, `PageGeometry`, `ColumnBox` | What is composed, read from a document by `LayoutInput.of` |
| `PageComposer`, `Composition` | Compose at once, or page by page from an earlier layout |
| `PageLayout`, `Page`, `Region`, `Column`, `Fragment`, `PageStart` | The pages |
| `Px` | Lengths in CSS pixels, as both platforms measure them |
| `Pages` | The Word profile with pages: `Pages.profile()` adds the nodes, JSON and HTML of `ember-section`, `ember-note` and `ember-field` to a `DocumentProfile` |
| `PageStories`, `SectionStories`, `LayoutNote` (3.1) | The headers, footers and notes of an input: which story each page shows, the blocks of each note |
| `StoryMeasurer` (3.1) | What a measurer adds for stories: the height of a header or footer at a width, the line of a block that holds a note's reference |
| `PageFields` (3.1) | The page fields of a layout: the label of each page, the page of a node, the `FieldContext` on a page, running titles |
| `NoteArea` | The gap above the notes of a column |
| `LineNumbers`, `LineLabel` (3.3) | The numbered lines of each page, beside the composer, for a section's `LineNumbering` |
| `Floats`, `FloatBox`, `FloatBand`, `FloatingObject`, `FloatMeasurer` (3.3) | Where each floating picture and text box stands on its page, and the bands of a block it keeps free; a measurer that is a `FloatMeasurer` composes around them |
| `RowBands` (3.3) | The bands between the lines of a row's cells, where a row that may break is cut across pages |

The composer breaks between lines and rows and where the text asks for a page or column break. It keeps a chain
of keep-with-next blocks with the start of the block after it, unless the chain would not fit on an empty page;
keeps the lines of a paragraph together; leaves no widow or orphan (two lines each, unless widow control is off);
begins a page before a paragraph that asks for it. Tables break between rows and repeat their header rows. The
space before a block is left out at the top of a page that a natural break began, and the space after may hang
over the bottom. It fills a section's columns in turn and balances them before a continuous section break; it
begins sections on the next, the next odd or the next even page (with a blank page where needed) or below what
stands on the page; it numbers the pages and restarts where a section says so; and it aligns a page vertically.

With 3.1 the composer lays out the stories of a page too. A header or footer taller than its margin moves the body
down or its foot up (`Page.geometry` is the page's own body). A footnote stands at the foot of the column whose line
holds its reference, below a gap; a line whose notes do not fit goes on to the next column with them, unless the
column holds nothing else, where the notes are divided and their rest goes first on the next. The notes' blocks are
fragments of the column after its body. Endnotes follow the last block of the last section.

A composition that starts from the layout before a change restarts one page before the first changed block and
stops as soon as a page begins as before with nothing changed behind it; the result is the same as composing
everything again. `Composition.advance(pages)` lets the platform compose in slices.

## Example

```scala
import ember.editor.layout.*

val input  = LayoutInput.of(document, FormatContext.of(document))
val layout = PageComposer.compose(input, measurer)
layout.pages.length
layout.pagesOf(block)

// after a commit
val next = PageComposer.start(LayoutInput.of(changed, context), measurer, Some(layout), touchedBlocks)
while !next.advance(4) do ()   // or a few pages per idle slice
```

## Installation

Available from 3.0.0; headers, footers and notes on pages from 3.1.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-layout" % "3.1.0"
```

## Tests

On both platforms: `PageComposerSpec` (32 rules with a fixed-metric measurer, one as a golden layout),
`IncrementalSpec` (4: 300 random documents and changes composed from the layout before equal a fresh composition,
composing only near the change, a new first block only it touched, a changed section), `LayoutInputSpec` (2:
sections in pixels, rules from resolved formats), `PageStoriesSpec` (8: a tall header and footer, a page without a
header, a footnote at the foot of its column, moving on with its line, divided in a column that holds nothing else,
the vertical alignment of the body, incremental compositions with notes and headers) and `StoryInputSpec` (5:
endnotes after the last block, the footnotes of each block and the headers of each section, a kept input read again
where its notes changed).

## Related modules

- [`ember-section`](../ember-section/README.md) — the sections and their page setup.
- [`ember-note`](../ember-note/README.md), [`ember-field`](../ember-field/README.md) — the notes and page fields it lays out.
- [`ember-format`](../ember-format/README.md) — the resolved formats the rules come from.
