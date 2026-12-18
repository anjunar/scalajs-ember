# scala-ee-ui-ember-autocorrect

Word's AutoCorrect and AutoFormat As You Type for the document editors: what typing a space, a punctuation mark, a
quote or Enter corrects in the text before it, each correction a step of the history of its own that undo takes back
while the typing stays, as in Word. With tracked changes on, the corrections go through the review's commands and
are tracked. The options dialog is an editor addition, drawn by the browser's and the JavaFX toolbar alike; in an
editor with a ribbon it stands on the File tab, in a group Options, where Word has it under File, Options, Proofing.

| | |
| --- | --- |
| sbt ID | `ember-autocorrect` (JVM row `ember-autocorrectJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-autocorrect` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.autocorrect` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-format`, `-list`, `-link`, `-table`, `-document-formats`, `-actions`, `-toolbar-core` |

This is part of phase WL10 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.13, D-WL238 to D-WL241).

## Overview

| Type | Role |
| --- | --- |
| `AutoCorrect` | The options of an application and their holder: `addition`, the profile addition; `extension`, the same for any profile with rich text and formatting; `settings`, read and set |
| `AutoCorrectSettings` | Word's options: Replace text as you type with `entries`, TWo INitial CApitals, sentence and cell capitals with `exceptions`, smart quotes, dashes, fractions, ordinals, automatic lists and links, and the language where the text says none |
| `AutoCorrectEntry` | One entry: what is typed and what it becomes |
| `AutoCorrectText` | The rules on text alone: `corrections(line, trigger, context, settings)`, `smartQuote`, `isTrigger` |
| `AutoCorrection` | What a trigger corrects: `Replace`, `Raise` (superscript), `Link`, `List` |
| `AutoCorrectAddition`, `AutoCorrectActions` | The Proofing group with the AutoCorrect Options dialog |
| `AutoCorrectLabels` | The dialog's labels in English and German, under the editor's `ActionText` |

A correction happens when a word ends: after a space, a tab, Enter, a line break or a punctuation mark. Entries
that end with a punctuation mark, such as `(c)`, are replaced as it is typed. Quotes take the form of the text's
language (German „…“ and ‚…‘, otherwise English “…” and ‘…’). A paragraph that begins with `*`, `-` or `1.` and a
space becomes an item of a bulleted or numbered list of the default template.

## Installation

Available from 3.4.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-autocorrect" % "3.4.0"
```

## Usage

```scala
import ember.editor.autocorrect.*
import ember.editor.document.DocumentProfile

// One for the application: the options dialog changes it for every editor.
val autoCorrect = new AutoCorrect(
  AutoCorrectSettings(entries = AutoCorrectSettings.symbols :+ AutoCorrectEntry("mfg", "Mit freundlichen Grüßen"))
)
val profile = new DocumentProfile(additions = Vector(autoCorrect.addition))
// The editor's toolbar or ribbon: `additions = Vector(new AutoCorrectAddition(autoCorrect))` in its options.
```

## What it leaves out, by decision

No correction of accidental cAPS LOCK, which needs the keyboard's state that the model does not have; no
correction while an input method composes; no automatic tables, borders or headings; and no AutoCorrect Options
button beside a correction: undo right after it takes it back.
