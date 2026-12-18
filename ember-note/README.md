# scala-ee-ui-ember-note

Footnotes and endnotes of the Word profile: the note as a story under its reference in the text, the numbers the
notes show, the commands that insert, convert and visit them, and their JSON and HTML.

| | |
| --- | --- |
| sbt ID | `ember-note` (JVM row `ember-noteJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-note` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.note` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-json`, `-html` (`-history` and `-document-formats` for tests) |

This is part of phase WL6 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.2.4, D-WL165).

## Overview

| Type | Role |
| --- | --- |
| `NoteNode`, `NoteKind` | A footnote or an endnote: an opaque inline element in the body's text, its reference mark, whose children are the note's blocks |
| `NoteIndex`, `NoteValue` | The numbers of the notes, derived and never stored: footnotes 1, 2, 3 and endnotes i, ii, iii in the order of the body |
| `NoteLabels` | Where views find the numbers: a session's index, or computed from the document |
| `NoteCommands` | Insert a footnote or an endnote at the caret, convert one into the other, go to a note and back |
| `NoteExtension` | The node, the rule that keeps a block in every note, the index and the commands as an extension |
| `NoteJsonCodecs`, `NoteHtml` | Their JSON (`"kind":"footnote"`) and HTML (the number raised, `<sup>1</sup>`) |

A note stands where its reference stands: in the text of a paragraph or a heading of the body, not in another note,
a header or a footer. To its paragraph it is one unit, as a picture is; copying the paragraph copies the note,
Backspace after the reference deletes it, and undo brings it back. Its text has the style `FootnoteText`
(`EndnoteText` for an endnote where the document has it). Where the notes are laid out, at the foot of the column or
after the last block, is `ember-layout`'s; the views draw the reference with its number.

The index answers a commit that touches no note, as typing does, with the value it had, the same object; a test
holds its incremental update equal to the count from scratch over random edits.

## The profile's addition

The page modules add the notes to the Word profile with the sections; `ember-document-formats` and the editors do not
depend on this module, so the mail profile pays nothing for notes:

```scala
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.note.*

val notes = ProfileAddition(
  "notes",
  generator => Vector(NoteExtension(generator)),
  NoteJsonCodecs.json,
  NoteHtml.html
)
val profile = new DocumentProfile(additions = Vector(notes))
```

## Example

```scala
session.dispatch(NoteCommands.InsertNote, NoteKind.Footnote)   // the caret is now in the note
session.dispatch(RichText.InsertText, "See the appendix.")
NoteIndex.compute(session.document).footnotes                  // Vector(the note's id)
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-note" % "3.5.0"
```

## Tests

On both platforms: `NoteSpec` (14: inserting a footnote, one undo step, none in a note, numbers of both kinds, the
notes the index invalidates, the same index while typing, deleting a reference and undoing it, converting, going
to a note and back, going in right after a reference, where a note may stand, a JSON round trip, the HTML, the index
over random edits).

## Related modules

- [`ember-section`](../ember-section/README.md) — sections, headers and footers, the other stories of the Word profile.
- [`ember-layout`](../ember-layout/README.md) — lays the notes out on pages.
