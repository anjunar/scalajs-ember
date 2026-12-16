# scala-ee-ui-ember-format

Character and paragraph formatting, styles and their resolution: the formatting of the Word profile
(docs/WORD-LEVEL-PLAN.md, 5.3). Headless and optional; the content profile (Markdown, HTML, forms)
does not link it.

| | |
| --- | --- |
| sbt ID | `ember-format` (JVM row `ember-formatJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-format` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`), from 3.0.0 |
| Scala package | `ember.editor.format` |
| Production dependencies | `scala-ee-ui-ember-core`, `scala-ee-ui-ember-rich-text` |

## Overview

* **Typed values**: `Color` (RGB with its theme slot, or `Auto`), `FontName`, `LanguageTag`, `StyleId`,
  `NumberingId`; lengths are the core's `Length` in EMU (D-WL3).
* **Marks with values** beside the rich-text profile's bold, italic, underline and strike:
  `FontFamily`, `FontSize`, `TextColor`, `Highlight`, `VerticalPosition`, `CharacterSpacing`, `Language`,
  `UnderlineStyle`, `CharacterStyle`; presence marks `AllCaps`, `SmallCaps`, `Hidden` (toggles) and
  `NoProof`. Each has a descriptor (`FormatMarks.descriptors`).
* **The paragraph vocabulary** of 5.3.2 as `FormatProperty` values whose companions are their
  descriptors and keys (`format.get(Alignment)`): alignment, direction, indents, spacing, line spacing,
  pagination, tab stops, borders, shading, the paragraph style, the outline level and the numbering;
  `CellShading` and `CellVerticalAlignment` for cells.
* **Styles in the head**: `StyleSheetNode` (a head part under the fixed id `ember.format.styles`, with the
  document defaults) holds `StyleNode`s, whose node ids are made from their keys
  (`ember.style.<id>`), so that a copy carries the styles its content names.
* **`FormatResolver`**: the pure resolution of 5.3.5 (ECMA-376 part 1, 17.7.2) over a `StyleSheet`, with
  toggle properties combined, tab stops that add up, table style regions and the two places of numbering.
  The nine points where the standard and Word part follow `Readings`; the default is
  `Readings.recommended` (D-WL28, D-WL160). It returns `ResolvedBlockFormat`, `ResolvedRunFormat` and
  `ResolvedCellFormat`, typed accessors over the open sets, and memoizes by value.

* **`TabLayout`**: where a tab goes, as Word decides it: the next custom stop, then the default stops behind the
  last one, bar stops passed over; and how far it advances for a start, centre, end or decimal stop. Both
  platforms' views lay their tabs out with it.

The 83 resolution cases of spike S-WL5 (plan appendix H.3) are this module's fixtures: each runs under
all 512 combinations of readings, on Scala.js and on the JVM.

## Installation

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-format" % "3.0.0"
```

## Quick start

```scala
val normal = StyleNode.of(StyleId("Normal"), StyleKind.Paragraph, name = "Normal", isDefault = true,
  format = StyleFormat(marks = MarkSet.of(FontSize.points(11))))
val resolver = FormatResolver(StyleSheet(styles = Vector(normal)))

val block = resolver.paragraph(ParagraphInput(FormatSet.of(Alignment(Align.Center))))
block.alignment // Align.Center
block.style     // Some(StyleId("Normal"))
resolver.run(ParagraphInput(), RunInput(MarkSet.of(StandardMarks.Strong))).size // Some(11 pt)
```
