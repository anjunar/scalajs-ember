# scala-ee-ui-ember-section

Sections and the page vocabulary of the Word profile: section breaks among the body's blocks, the page setup of
each section (size, margins, columns, how it starts, page numbers, a title page, vertical alignment), its headers and
footers, the commands that change them, and their JSON and HTML.

| | |
| --- | --- |
| sbt ID | `ember-section` (JVM row `ember-sectionJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-section` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.section` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-json`, `-html` (`-history` and `-document-formats` for tests) |

This is part of phases WL5 and WL6 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.2.3 and 5.7;
headers and footers D-WL161 to D-WL163, from 3.1.0).

## Overview

| Type | Role |
| --- | --- |
| `SectionNode` | A section break: an opaque block among the root's children that begins a new section with its setup |
| `FirstSectionNode` | The first section's setup, a part of the head under a fixed id |
| `PageSize`, `PageMargins`, `SectionColumns`, `SectionBreak`, `PageNumbering`, `TitlePage`, `PageVerticalAlignment` | The page vocabulary, as `FormatSet` properties of a section node |
| `PageSetup`, `Sections`, `Section` | The sections of a body with every property resolved |
| `SectionCarrier` | What a format keeps on a section beside the page vocabulary, as the DOCX import keeps the rest of `w:sectPr`: passed by the composer, the views and the commands |
| `SectionCommands`, `PageSetupChange`, `SectionScope` | Insert a break, change the page setup of the selected sections or of all, set how a section starts, remove a break |
| `HeaderFooterNode`, `HeaderFooterRole`, `HeaderFooterVariant` | A header or a footer: a story under a section node, for the default, the first or the even pages |
| `HeaderFooters`, `HeaderFooterTarget`, `OddEvenPages` | Which story a page shows: its section's own or the nearest earlier section's; different odd and even pages for the whole document |
| `EditHeaderFooter`, `LinkHeaderFooter`, `RemoveHeaderFooter`, `SetOddEvenPages` | Edit a header or footer (made where there is none), link it to the previous section or give the section its own, remove it, switch odd and even pages |
| `LineNumbering`, `LineNumberRestart`, `SuppressLineNumbers` (3.3) | A section's line numbers, inherited by the sections after it as the page setup is, and a paragraph that leaves itself out |
| `Hyphenation` (3.3) | Automatic hyphenation of the document, on the first section's setup; `SectionCommands.SetHyphenation` switches it |
| `Floating`, `FloatAxis`, `FloatFrom`, `FloatAlign`, `FloatWrap`, `FloatDistances` (3.3) | Where a picture or a text box floats and how the text goes around it, in its format |
| `TextBoxNode`, `TextBoxInsert` (3.3) | A text box: an opaque atom of the paragraph that anchors it, whose blocks are a story of its own; `SectionCommands.InsertTextBox` puts one in |
| `SectionExtension` | The nodes, properties and commands as an extension |
| `SectionJsonCodecs`, `SectionHtml`, `SectionLabels` | Their JSON and HTML, and the labels of breaks and of headers in the languages of [`ember-languages`](../ember-languages/README.md) |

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

## Headers and footers

A section's headers and footers are stories under its node: `HeaderFooterNode`s, at most one for each role (header,
footer) and variant (default, first page, even pages). The first section's are under its setup in the head. A page
shows the variant its number asks for, the first-page one on the first page of a section with a title page and the
even one on even pages where `OddEvenPages` is on, and takes it from the nearest earlier section that has it: Word's
"Link to Previous". `LinkHeaderFooter` with `linked = false` gives a section a copy of what it showed; with
`linked = true` it removes the section's own. A new story has a paragraph in the style `Header` or `Footer` where the
document has it. Backspace in a header does not reach the section break it hangs on; deleting a break with its
stories and undoing it brings them back. In the views, a section break is an opaque element: its stories are drawn on
the pages, not in the text.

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

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-section" % "3.5.0"
```

## Tests

On both platforms: `SectionEditingSpec` (21: the default setup, inserting each kind of break, one undo step, none
in a table, Backspace and Delete next to a break, removing a break, inheritance, the first section in the head,
taking a property back, the whole document, a selection over three sections, no break on the first section, how a
section starts, where a break may stand, columns), `HeaderFooterSpec` (13: making one with the caret in it, one undo
step, linking and unlinking, removing, the variant of a page, odd and even pages, deleting a break with its stories,
Backspace in a header, validation, a JSON round trip) and `SectionFormatsSpec` (5: every property has a codec, a JSON
round trip with every property, the setups read back, the profile without the addition, the HTML's page breaks).

## Related modules

- [`ember-format`](../ember-format/README.md) — the formatting whose head holds the first section.
- [`ember-document-formats`](../ember-document-formats/README.md) — the Word profile that takes the addition.
