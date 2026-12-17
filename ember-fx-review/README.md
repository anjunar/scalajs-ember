# scala-ee-ui-ember-fx-review

Comments and tracked changes in the JavaFX document editor ([`ember-fx-document-control`](../ember-fx-document-control/README.md)),
the twin of [`ember-browser-review`](../ember-browser-review/README.md): the Review group of
[`ember-review-actions`](../ember-review-actions/README.md), and on the editor's view the display for review, each
author's colour, comment ranges, change bars and the reviewing pane on the right of the document.

| | |
| --- | --- |
| sbt ID | `ember-fx-review` |
| Artifact | `com.anjunar:scala-ee-ui-ember-fx-review` |
| Platforms | JVM (`_3`), JavaFX |
| Scala package | `ember.editor.fxreview` |
| Production dependencies | `scala-ee-ui-ember-fx`, `-fx-decoration`, `-fx-document-control`, `-review`, `-review-actions` |

This is part of phase WL8 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.9 and 5.12; D-WL200 to D-WL202).

## Overview

| Type | Role |
| --- | --- |
| `FxReview` | The `EditorAddition` and `FxDocumentViewAddition` an application hands to `FxDocumentEditorOptions.additions` |
| `FxReviewPane` | The reviewing pane: a `ScrollPane` with the style class `ember-review-pane` |

A display that hides runs leaves them out of their text blocks (`FxDocumentView.hideRuns`), so the caret passes
them. Authors' colours are on the lines under inserted and through deleted text; the text keeps its own colour.

## Example

```scala
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxreview.FxReview

FxDocumentEditor.documentEditor(
  None,
  FxDocumentEditorOptions(profile = profileWithReview, additions = Vector(new FxReview()))
)()
```

## Installation

Available from 3.2.0:

```scala
libraryDependencies += "com.anjunar" %% "scala-ee-ui-ember-fx-review" % "3.2.0"
```
