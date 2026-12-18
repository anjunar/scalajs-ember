# scala-ee-ui-ember-document

The Word profile in the browser: the views of [`ember-document-formats`](../ember-document-formats/README.md)'
shapes, so that paragraphs, headings, runs and table cells show the formatting
[`ember-format`](../ember-format/README.md) resolves for them. The twin of
[`ember-fx-document`](../ember-fx-document/README.md) on JavaFX.

| | |
| --- | --- |
| sbt ID | `ember-document` |
| Artifact | `com.anjunar:scala-ee-ui-ember-document` |
| Platforms | Scala.js only (the views need `ember-ui`) |
| Scala package | `ember.editor.document` |
| Production dependencies | `scala-ee-ui-ember-document-formats`, `scala-ee-ui-ember-format`, `scala-ee-ui-ember-core`, `scala-ee-ui-ember-ui` |

## Overview

`DocumentViews.of(profile)` is a `ViewSupport` for every node of the profile. Mount it in the editor profile
(`RenderProfile.Editor`): there a multiple line spacing is written against the font's own line, hidden text is shown
dotted, and the root is a column, so that the space after one paragraph and the space before the next add up as they
do in Word. The views read the document a node is in; when a style changes, the session's indexes name the
paragraphs it reaches and their neighbours, and the projection updates them.

The views show each tab of a paragraph with tab stops in an element of its own (`RunTab`), through the run shape
`TabbedRun.shape`; this code lives here and not in `ember-ui`, so that the other profiles do not link it.
`DocumentTabs.attach(view, session, profile)` lays the tabs out: after each layout it measures every tab and sizes
it to its stop (`TabLayout` of `ember-format`), with `tab-size` and a correction where no size reaches, and draws
leaders as backgrounds. `ember-document-control` attaches it.

What CSS cannot say is emulated or waits, as section 8 of [docs/WORD-LEVEL-PLAN.md](../docs/WORD-LEVEL-PLAN.md) lists
it.

## Example

```scala
import ember.editor.document.{DocumentProfile, DocumentViews}
import ember.editor.html.RenderProfile
import ember.editor.ui.DocumentView

val profile = new DocumentProfile()
val view    = DocumentView.mount(session, root, DocumentViews.of(profile), RenderProfile.Editor)
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-document" % "3.5.0"
```

## Tests

```bash
sbt --server "ember-document/Test/testOnly *"
```

`DocumentViewsSpec` mounts [`DocumentSample`](../ember-document-formats/src/main/scala-3/ember/editor/document/DocumentSample.scala)
headless: the editor writes what the HTML output writes, and a change of a style reaches every paragraph that shows
it. `document.spec.mjs` in [`ember-integration`](../ember-integration/README.md) checks the computed styles of the
same sample against `DocumentLook` in Chromium, Firefox and WebKit; `FxDocumentLookSpec` in `ember-fx-document`
checks JavaFX against the same look.

## Related modules

- [`ember-document-formats`](../ember-document-formats/README.md) — the profile's shapes, JSON and HTML import.
- [`ember-fx-document`](../ember-fx-document/README.md) — the same views on JavaFX.
