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
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-section`, `-document-formats` |

This is part of phase WL5 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.7.2 and 5.7.3).

## Overview

| Type | Role |
| --- | --- |
| `BlockMeasurer`, `BlockExtent`, `BreakPoint`, `ForcedBreak` | The SPI: a block's height with its space before and after, and its lines or rows where they are needed |
| `LayoutInput`, `LayoutSection`, `LayoutBlock`, `BlockRules`, `BlockKind`, `PageGeometry`, `ColumnBox` | What is composed, read from a document by `LayoutInput.of` |
| `PageComposer`, `Composition` | Compose at once, or page by page from an earlier layout |
| `PageLayout`, `Page`, `Region`, `Column`, `Fragment`, `PageStart` | The pages |
| `Px` | Lengths in CSS pixels, as both platforms measure them |
| `Pages` | The Word profile with sections: `Pages.profile()` adds `ember-section`'s nodes, JSON and HTML to a `DocumentProfile` |

The composer breaks between lines and rows and where the text asks for a page or column break. It keeps a chain
of keep-with-next blocks with the start of the block after it, unless the chain would not fit on an empty page;
keeps the lines of a paragraph together; leaves no widow or orphan (two lines each, unless widow control is off);
begins a page before a paragraph that asks for it. Tables break between rows and repeat their header rows. The
space before a block is left out at the top of a page that a natural break began, and the space after may hang
over the bottom. It fills a section's columns in turn and balances them before a continuous section break; it
begins sections on the next, the next odd or the next even page (with a blank page where needed) or below what
stands on the page; it numbers the pages and restarts where a section says so; and it aligns a page vertically.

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

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-layout" % "3.0.0"
```

## Tests

On both platforms: `PageComposerSpec` (31 rules with a fixed-metric measurer, one as a golden layout),
`IncrementalSpec` (3: 300 random documents and changes composed from the layout before equal a fresh composition,
composing only near the change, a changed section) and `LayoutInputSpec` (2: sections in pixels, rules from
resolved formats).

## Related modules

- [`ember-section`](../ember-section/README.md) — the sections and their page setup.
- [`ember-format`](../ember-format/README.md) — the resolved formats the rules come from.
