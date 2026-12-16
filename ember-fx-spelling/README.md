# scala-ee-ui-ember-fx-spelling

Hunspell dictionaries for Ember's spell check, over the pure-Java `Hunspell` of Apache Lucene. JavaFX has no spell
checker of its own: with this module the JavaFX editor underlines what a dictionary does not know and offers its
suggestions. An application that wants the same dictionaries in the browser hands the same checker to the browser
editor.

| | |
| --- | --- |
| sbt ID | `ember-fx-spelling` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-spelling` |
| Platforms | JVM (`_3`) |
| Scala package | `ember.editor.fxspelling` |
| Production dependencies | `scala-ee-ui-ember-decoration` (JVM row), `org.apache.lucene:lucene-analysis-common` 10.6.1 with `lucene-core` |

This is part of phase WL4 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.8, Q-WL7). It is the only
module of Ember with a third-party dependency; the build keeps Lucene out of every other module.

## Overview

| Type | Role |
| --- | --- |
| `HunspellDictionary` | One dictionary, an affix file and its word lists: `read(affix, words)` from streams, `load(affix, words)` from files; `spell`, `suggest` |
| `HunspellSpellChecker` | The `SpellChecker` of [`ember-decoration`](../ember-decoration/README.md) over dictionaries by language tag; `dictionaryFor` |
| `DictionaryProblem` | Why a dictionary could not be read |

The dictionaries are the application's: Ember ships none. The LibreOffice dictionaries (`de_DE_frami.aff`,
`en_US.aff` and their `.dic` files, under their own licences) are the usual source.

A run's language, as its formatting resolves it, finds its dictionary by its BCP 47 tag, case and `_` ignored: the
dictionary of the whole tag (`de-AT`), else that of its primary language (`de`), else another of the same primary
language (`de-DE`). A language without a dictionary is not checked. Capitalisation and the case of suggestions are
Hunspell's. A suggestion stops after 250 ms with what it has found, so a menu never waits long.

## Example

```scala
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxspelling.{HunspellDictionary, HunspellSpellChecker}
import java.nio.file.Path

val dictionaries = Path.of("dictionaries")
val german  = HunspellDictionary.load(dictionaries.resolve("de_DE.aff"), Seq(dictionaries.resolve("de_DE.dic")))
val english = HunspellDictionary.load(dictionaries.resolve("en_US.aff"), Seq(dictionaries.resolve("en_US.dic")))

for de <- german; en <- english do
  val checker = new HunspellSpellChecker(Map("de" -> de, "en" -> en), default = Some("de"))
  FxDocumentEditor.create(None, FxDocumentEditorOptions(spelling = Some(checker)))
```

## Installation

Available from 3.0.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-spelling" % "3.0.0"
```

## Tests

`HunspellSpellCheckerSpec` (7: words with affixes, capitals, suggestions in the word's case, a language's dictionary
by tag, primary language or neighbour, no dictionary, files on disk, broken dictionaries) and `FxHunspellEditorSpec`
(1, in a shown window: an English and a German sentence, each checked with its dictionary, a German word corrected
from the context menu). Two small dictionaries written for the tests, in `src/test/resources`.

## Related modules

- [`ember-decoration`](../ember-decoration/README.md) — the SPI and the spelling source.
- [`ember-fx-document-control`](../ember-fx-document-control/README.md) — the editor that takes the checker.
