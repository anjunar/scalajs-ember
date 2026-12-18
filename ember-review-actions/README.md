# scala-ee-ui-ember-review-actions

Word's Review group for the document editors, and what the reviewing pane does, on any platform: Track Changes,
Display for Review, the Reviewing Pane, Previous and Next Change, Accept and Reject (one, or all), New Comment.
It is described once in the action model of [`ember-actions`](../ember-actions/README.md) and drawn by the browser's
and the JavaFX toolbar alike; [`ember-browser-review`](../ember-browser-review/README.md) and
[`ember-fx-review`](../ember-fx-review/README.md) add what each platform draws on the editor's view.

| | |
| --- | --- |
| sbt ID | `ember-review-actions` (JVM row `ember-review-actionsJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-review-actions` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.reviewactions` |
| Production dependencies | `scala-ee-ui-ember-core`, `-rich-text`, `-review`, `-actions`, `-toolbar-core` |

This is part of phase WL8 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (sections 5.9 and 5.12).

## Overview

| Type | Role |
| --- | --- |
| `ReviewAddition` | The `EditorAddition` with the Review group, over a `ReviewViewState` |
| `ReviewActions` | The group over one session: `group`, `toggleTracking`, `show`, `togglePane`, `commentForm` |
| `ReviewViewState` | What the review's parts of one editor share: the display, whether the pane is shown, the `ReviewDecorations` |
| `ReviewPane` | The pane's behaviour: `overview` (computed again only after the document changed), `goTo`, `accept`, `reject`, `reply`, `resolve`, `delete`, `describe`, `byline` |
| `CompareAddition`, `CompareActions` | Word's Compare group (WL10): the Compare Documents dialog, whose result becomes the editor's document as one step undo takes back |
| `DocumentVersions`, `DocumentVersion` | The versions the dialog offers, the application's; `asOpened` takes each editor's document as it opened |
| `ProtectAddition`, `ProtectActions` | Word's Protect group (WL10): Restrict Editing starts a protection with a password and stops it with the same, neither a step undo takes back |
| `ReviewText` | The labels in English and German, under the editor's `ActionText`, whose own entries win |

The display is a view option, no edit: it changes neither the document nor its history. The pane's times are
written in UTC (`Timestamp.iso`); an application that wants local times draws its own pane over `ReviewPane`.

`ReviewAddition`, `CompareAddition` and `ProtectAddition` are `RibbonAddition`s too: in an editor with a ribbon their
items stand on its Review tab (Compare and Protect in groups of their own after the changes), the reviewing pane on the
View tab as well.

## Installation

Available from 3.5.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-review-actions" % "3.5.0"
```
