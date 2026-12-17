# scala-ee-ui-ember-section

Sections and the page vocabulary of the Word profile: section breaks among the body's blocks, the page setup of
each section (size, margins, columns, how it starts, page numbers, a title page, vertical alignment), the commands
that change them, and their JSON and HTML.

| | |
| --- | --- |
| sbt ID | `ember-section` (JVM row `ember-sectionJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-section` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.section` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-json`, `-html` (`-history` and `-document-formats` for tests) |

This is part of phase WL5 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.2.3 and 5.7).

## Overview

| Type | Role |
| --- | --- |
| `SectionNode` | A section break: an opaque block among the root's children that begins a new section with its setup |
| `FirstSectionNode` | The first section's setup, a part of the head under a fixed id |
| `PageSize`, `PageMargins`, `SectionColumns`, `SectionBreak`, `PageNumbering`, `TitlePage`, `PageVerticalAlignment` | The page vocabulary, as `FormatSet` properties of a section node |
| `PageSetup`, `Sections`, `Section` | The sections of a body with every property resolved |
| `SectionCommands`, `PageSetupChange`, `SectionScope` | Insert a break, change the page setup of the selected sections or of all, set how a section starts, remove a break |
| `SectionExtension` | The nodes, properties and commands as an extension |
| `SectionJsonCodecs`, `SectionHtml`, `SectionLabels` | Their JSON and HTML, and the labels of breaks in German and English |

A section runs from its break to the next one. What a break leaves out is the section's before it; the first
section falls back to `PageSetup.default`, which is A4 with Word's German "Normal" margins. How a section starts is
its break's own and is not inherited. A break stands only among the body's blocks, as in Word: in a table, a list
or a story the command does nothing. At the start of a block the break goes before it; elsewhere the block is
split as Enter splits it. Backspace at the start of a section and Delete at the end of the block before a break
take the break away as one unit, and its section joins the one before.

A change of the page setup applies to the sections the selection touches (`Sections.touchedBy`) or to all; besides
the properties to set or take back, `PageSetupChange.each` gives properties from each section's own setup, as when only
the top margin of sections with different margins changes. A section after a changed one that is not changed itself
keeps what it showed: where it took a property from the section before, it now holds it.

Page and column breaks inside a section are the rich text's: `RichText.InsertBreak` with `BreakKind.Page` or
`BreakKind.Column`.

## The profile's addition

`ember-document-formats` and the editors do not depend on this module, so that an editor without pages (the mail
profile) pays nothing for them. An application that wants pages hands the Word profile an addition:

```scala
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.section.*

val pages = ProfileAddition(
  "pages",
  generator => Vector(SectionExtension(generator)),
  SectionJsonCodecs.json,
  SectionHtml.html
)
val profile = new DocumentProfile(additions = Vector(pages))
```

## Example

```scala
session.dispatch(SectionCommands.InsertSectionBreak, SectionStart.NextPage)
session.dispatch(SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(PageSize.A4.turned)))
Sections.of(session.document).map(_.setup.size.landscape)   // Vector(false, true)
```

## Installation

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-section" % "3.0.0"
```

## Tests

On both platforms: `SectionEditingSpec` (21: the default setup, inserting each kind of break, one undo step, none
in a table, Backspace and Delete next to a break, removing a break, inheritance, the first section in the head,
taking a property back, the whole document, a selection over three sections, no break on the first section, how a
section starts, where a break may stand, columns) and `SectionFormatsSpec` (5: every property has a codec, a JSON
round trip with every property, the setups read back, the profile without the addition, the HTML's page breaks).

## Related modules

- [`ember-format`](../ember-format/README.md) — the formatting whose head holds the first section.
- [`ember-document-formats`](../ember-document-formats/README.md) — the Word profile that takes the addition.
