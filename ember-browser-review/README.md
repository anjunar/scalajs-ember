# scala-ee-ui-ember-browser-review

Comments and tracked changes in the browser's document editor ([`ember-document-control`](../ember-document-control/README.md)):
the Review group of [`ember-review-actions`](../ember-review-actions/README.md), and on the editor's view the
display for review, each author's colour, comment ranges, change bars beside the changed paragraphs, and the
reviewing pane beside the document.

| | |
| --- | --- |
| sbt ID | `ember-browser-review` |
| Artifact | `com.anjunar:scala-ee-ui-ember-browser-review` |
| Platforms | Scala.js (`_sjs1_3`) |
| Scala package | `ember.editor.browserreview` |
| Production dependencies | `scala-ee-ui-ember-document-control`, `-review`, `-review-actions`, `-browser`, `-browser-decoration` |

This is part of phase WL8 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.9 and 5.12; D-WL200 to D-WL202).

## Overview

| Type | Role |
| --- | --- |
| `BrowserReview` | The `EditorAddition` and `DocumentViewAddition` an application hands to `DocumentEditorOptions.additions`; `BrowserReview.css` is its stylesheet, installed once per document |
| `BrowserReviewPane` | The reviewing pane: an `<aside class="ember-review-pane">` after the surface |

The editor draws inserted text in `<ins>` and deleted text in `<del>`. The surface names the display in
`data-ember-review-display`, and the stylesheet hides the runs it hides; a caret the model keeps in hidden text is
shown beside it (`SelectionPort.present`). Authors' colours and comment ranges are inline decorations, painted
where the browser has the CSS Custom Highlight API; elsewhere `<ins>` and `<del>` keep the browser's own lines.
While the pane is shown the editor's element has the class `ember-review-side` and lays the surface and the pane
out side by side; `--ember-review-pane-width` sets the pane's width, `--ember-review-bar` the bars' colour.

## Example

```scala
import ember.editor.browserreview.BrowserReview
import ember.editor.document.DocumentProfile
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.review.{Review, ReviewSettings}

DocumentEditor.mount(
  element,
  None,
  DocumentEditorOptions(
    profile = new DocumentProfile(additions = Vector(Review.addition(ReviewSettings(authors = me)))),
    additions = Vector(new BrowserReview())
  )
)
```

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-browser-review" % "3.5.0"
```
