# scala-ee-ui-ember-search

Find and replace over every story of a document: the body, then notes and the head's stories, in reading order.
Matches are decorations on the [decoration layer](../ember-decoration/README.md), so they stay in place through
edits and are painted by the platform's painter.

| | |
| --- | --- |
| sbt ID | `ember-search` (JVM row `ember-searchJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-search` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.search` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-decoration` (`-history` for tests) |

This is part of phase WL4 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.8).

## Overview

| Type | Role |
| --- | --- |
| `SearchQuery`, `SearchProblem` | What to find: text or a regular expression, match case, whole words |
| `Search`, `SearchMatch` | Every match of a query in a document, at most `Search.DefaultLimit` |
| `FindReplace` | The search of one session: its matches, the current one, next and previous, Replace, Replace All |

A match stays inside one block, and one that starts or ends at an atom or a note is skipped. A whole word has no
letter, digit or `_` next to it. In regex mode a replacement expands `$0` to `$9` and `$$`. `FindReplace` keeps its
matches per block and searches again only the blocks a commit touched. Replace and Replace All are each one step
of the history; Replace All keeps the selection where it was. While `highlighted` is on, the matches are painted
under `ember-search-match` and the current one under `ember-search-current`.

The Word profile's editors open it as the "Find and Replace" dialog (Ctrl+F, Ctrl+H, F3); see
[`ember-actions`](../ember-actions/README.md).

## Example

```scala
import ember.editor.search.*

val find = FindReplace.attach(session, layer)
find.search(SearchQuery("colour", wholeWord = true))   // Right(number of matches)
find.next()                                            // selects the next match
find.replaceAll("color")                               // Right(number replaced)
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-search" % "3.5.0"
```

## Tests

On both platforms: `FindReplaceSpec` (12: Word's options, every story in order, a match across runs, the limit,
next and previous round the end, matches kept through edits, Replace with the marks of the match, Replace All in
one step with the selection kept, regular expression groups, deleting, the matches as decorations).

## Related modules

- [`ember-decoration`](../ember-decoration/README.md) — the layer its matches stand on.
- [`ember-actions`](../ember-actions/README.md) — the dialog and its keys.
