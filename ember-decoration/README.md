# scala-ee-ui-ember-decoration

Decorations: what an editor paints over the text without changing the document. A misspelt word's wavy line, the
matches of a search, a highlighted code token, selected table cells. Positions in the model, carried through every
edit, painted by [`ember-browser-decoration`](../ember-browser-decoration/README.md) in the browser and by
[`ember-fx-decoration`](../ember-fx-decoration/README.md) on JavaFX. Spelling lives here too: the SPI a dictionary
implements and the decoration source that checks a document's words against it.

| | |
| --- | --- |
| sbt ID | `ember-decoration` (JVM row `ember-decorationJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-decoration` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.decoration` |
| Production dependencies | `scala-ee-ui-ember-core` (`-rich-text` and `-history` for tests) |

This is part of phase WL4 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.8).

## Overview

| Type | Role |
| --- | --- |
| `Decoration` (`Inline`, `Block`) | A range of text with a `DecorationStyle`, or a whole node |
| `DecorationStyle`, `DecorationUnderline`, `DecorationColor` | How it looks, by a name a page can restyle: `Spelling`, `SearchMatch`, `SearchCurrent` |
| `DecorationSet` | A source's decorations, grouped by node; `map` carries them through a commit's mapping, `segments` cuts them per run |
| `DecorationSource`, `ManualDecorations` | What produces a set at each commit; one an application sets by hand |
| `DecorationLayer` | The session's sources, each one's current set, and the painters' change signal |
| `BlockScheduler`, `BlockDecorations` | Work per text block, a budget per flush, stale answers thrown away |
| `BlockText` | A text block's text over its runs (an atom or a note is `U+FFFC`), offsets to points and back |
| `SpellChecker` | The SPI of a dictionary; `SpellChecker.ofWords` for word lists |
| `SpellingDecorations`, `Misspelling` | The spell check as a source: misspelt words, `misspeltAt`, `suggestions`, `ignore` |
| `Words`, `SpellingOptions` | Word boundaries, and what Word ignores by default (capitals, digits, addresses) |

### The layer

At every commit each source's set is carried through the commit's mapping and handed to the source, which answers
its set at the new revision. A source that listens to the session itself may hear of a commit first; the layer then
catches every set up through `EditorSession.mappingSince`. Nothing here writes a transaction: the layer is derived
view state, and all of it can be thrown away and rebuilt.

### Spelling

`SpellingDecorations(checker, language, skip, proofed, options, schedule, budget)` checks text blocks a few at a
time, in the language `language` says for each run, and leaves out what `skip` and `proofed` exclude. A word in a
language without a dictionary is not marked. The Word profile builds it with `DocumentSpelling` from
[`ember-document-formats`](../ember-document-formats/README.md); [`ember-fx-spelling`](../ember-fx-spelling/README.md) brings Hunspell dictionaries
to JavaFX.

## Example

```scala
import ember.editor.decoration.*

val layer    = DecorationLayer.attach(session)
val checker  = SpellChecker.ofWords(Map(None -> Set("the", "house")))
val spelling = new SpellingDecorations(checker)
layer.add(spelling)

layer.current.inline                       // the misspelt words, as decorations
spelling.misspeltAt(point).map(spelling.suggestions(_))
```

## Installation

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-decoration" % "3.0.0"
```

## Tests

On both platforms: `DecorationLayerSpec` (7), `DecorationMappingSpec` (10: decorations in place through typing, deleting,
splitting and merging runs, removed nodes, and random edits), `SpellingDecorationsSpec` (14) and `WordsSpec` (6).

## Related modules

- [`ember-browser-decoration`](../ember-browser-decoration/README.md) and
  [`ember-fx-decoration`](../ember-fx-decoration/README.md) — the painters.
- [`ember-search`](../ember-search/README.md) — find and replace, a source on this layer.
- [`ember-code-highlighting`](../ember-code-highlighting/README.md) — code tokens, a source on this layer.
