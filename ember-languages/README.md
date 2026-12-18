# scala-ee-ui-ember-languages

Ember's words in the languages beside English: the labels of the document editor, its ribbon, its dialogs and its
additions, and the messages of the Markdown control. A module of its own, so that an application that needs English and
German alone does not carry the others.

| | |
| --- | --- |
| sbt ID | `ember-languages` (JVM row `ember-languagesJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-languages` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.languages` |
| Production dependencies | `scala-ee-ui-ember-actions`, `-control-core` and what they depend on, `com.anjunar:scala-ee-ui-core` |

## Overview

| Type | Role |
| --- | --- |
| `EditorLanguage` | One language: its `tag`, `labels` by key, the Markdown control's `messages`, and `text`, the `ActionText` a document editor takes |
| `EditorLanguage.all` | Every language: German, Spanish, French, Italian, Dutch, Polish, Portuguese (Brazil), Swedish, Turkish, Czech, Russian, Ukrainian, Japanese, Korean, Chinese (simplified) |
| `EditorLanguage.of`, `EditorLanguage.text` | The language of a tag such as `fr-CA`; the labels for it, in English where there is no such language |

The words follow Microsoft Word's of the same language. They were not read by native speakers; a better word is
welcome, and an application lays its own over them: `new ActionText(Map("bold" -> "..."), "fr").orElse(French.labels)`.

A key without a label shows in English. Key tips (`keytip.*`) and soft hyphens (`hyphen.*`) are fixed for English and
German only; elsewhere the ribbon gives its key tips itself.

Not here, since the document shows them and not the editor alone: the names of months and weekdays
([`ember-field`](../ember-field/README.md)), the labels of section breaks and of headers
([`ember-section`](../ember-section/README.md)) and the date patterns
([`ember-page-actions`](../ember-page-actions/README.md)) know the same languages by the editor's language tag. Ember's
own templates are in English and German.

## Use

```scala
import ember.editor.languages.EditorLanguage

// The document editor
FxDocumentEditorOptions(text = EditorLanguage.text("fr"))

// The Markdown control, through the application's catalog
val catalog = MessageCatalog.translations(
  EditorLanguage.all.map(language => I18nLocale(language.tag) -> language.messages)*
)
```

A catalog refuses a message it is given twice for one language: an application that has "Undo" among its own messages
leaves Ember's out.

## Tests

`EditorLanguageSpec` (59 tests), on both rows: every label the modules have is there in every language, none is empty or
left over, and the places for values agree; every message of the Markdown control is there once and takes its values.

## Related modules

- [`ember-actions`](../ember-actions/README.md): `ActionText` and the ribbon's words in English and German.
- [`ember-control-core`](../ember-control-core/README.md): `EditorMessages`.
