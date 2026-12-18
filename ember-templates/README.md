# scala-ee-ui-ember-templates

The template gallery of the Word profile: a template is a document; a new document is made from one, and a
document takes the styles of one. Ember brings four templates of its own, in English and German, and an
application adds its own. The Templates group puts both in the toolbar of the browser and of JavaFX, and in an editor
with a ribbon on its File tab: New from Template as a button, Styles from Template as a gallery.

| | |
| --- | --- |
| sbt ID | `ember-templates` (JVM row `ember-templatesJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-templates` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.templates` |
| Production dependencies | `scala-ee-ui-ember-format`, `-list`, `-table`, `-actions`, `-toolbar-core` and what they depend on |

This is the template gallery of WL10 in [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.13,
decisions D-WL257 to D-WL261; the evidence in appendix W).

## Overview

| Type | Role |
| --- | --- |
| `DocumentTemplate` | A template: its id, name, description, and the document, built for the editor's schema when it is used; `DocumentTemplate.of` takes a document the application holds |
| `TemplateGallery` | Where the templates come from: `builtIn`, `of(...)`, `withBuiltIn(own)` |
| `BuiltInTemplates` | Ember's four: a blank document, a letter, a report and meeting minutes, in English or German |
| `Templates.applyStyles` | A document with a template's styles and document defaults, its own styles kept, its body as it was |
| `TemplateAddition` | The Templates group: New from Template and Styles from Template |
| `NewDocument` | What New from Template does with the new document: by default it becomes the editor's, as one step undo takes back |

## Use

```scala
import ember.editor.templates.*

// Ember's templates, then the application's: `dotx` is a document DocxImport read from a .dotx file.
val house   = DocumentTemplate.of("house", "House style", "Our letterhead", DocxTemplates.asDocument(dotx))
val gallery = TemplateGallery.withBuiltIn(TemplateGallery.of(house))
val options = DocumentEditorOptions(additions = Vector(new TemplateAddition(gallery)))
```

An application with several editors passes its own `NewDocument` and opens the new document in another editor,
as Word opens a new window.

## What it does not do

No online templates and no pictures of pages in the gallery; no template attached to a document and kept in step
with it; no Organizer that copies single styles; no themes or building blocks. Placeholders are text in square
brackets.

## Tests and tools

`TemplatesSpec` runs on both rows. A program of the JVM test sources writes the templates for a look in LibreOffice
(`tools/libreoffice`):

```
sbt "ember-templatesJVM/Test/runMain ember.editor.templates.TemplateHandcheck <folder>"
```
