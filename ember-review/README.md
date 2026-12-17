# scala-ee-ui-ember-review

Comments and tracked changes for Ember's Word profile, as Word has them: Track Changes records what each author
inserts, deletes and reformats, paragraph marks and table rows included; Accept and Reject resolve a change, one
range or the whole document; comment threads hang on a range of text, with replies, resolved and open. Everything
is in the document (marks, format properties and nodes of its head), so it travels through Ember JSON, the history
and the clipboard, and `ember-docx` reads and writes it as Word's own markup.

| | |
| --- | --- |
| sbt ID | `ember-review` (JVM row `ember-reviewJVM`) |
| Artifact | `com.anjunar:scala-ee-ui-ember-review` |
| Platforms | Scala.js (`_sjs1_3`) and JVM (`_3`) |
| Scala package | `ember.editor.review` |
| Production dependencies | `scala-ee-ui-ember-core`, `-decoration`, `-rich-text`, `-format`, `-json`, `-html`, `-clipboard-core`, `-document-formats` |

This is phase WL8 of [the Word-level plan](../docs/WORD-LEVEL-PLAN.md) (section 5.9).

## Overview

| Type | Role |
| --- | --- |
| `Review` | `Review.addition(settings)`: the profile addition with the review's nodes, marks, properties, commands, JSON and HTML |
| `ReviewSettings` | Who edits (`AuthorProvider`), the clock (`ReviewClock`), the `TrackingPolicy`, and a hook for edits it cannot track |
| `ReviewCommands` | `SetTracking`, `ToggleTracking`; `Accept`, `Reject` (the selection), `AcceptChange`, `RejectChange` (by id), `AcceptAll`, `RejectAll`; `NextChange`, `PreviousChange`; `AddComment`, `Reply`, `EditComment`, `ResolveThread`, `ReopenThread`, `DeleteThread`, `DeleteComment` |
| `Author`, `Change`, `Timestamp` | Who made a change and when; the id that holds a change's pieces together |
| `Inserted`, `Deleted`, `Reformatted`, `CommentRefs` | The marks of runs and inline units; `ReviewMarks` reads them |
| `ParagraphInserted`, `ParagraphDeleted`, `FormatChanged`, `RowInserted`, `RowDeleted` | The format properties of paragraph marks and rows; `ReviewProperties` reads them |
| `TrackChangesNode`, `CommentsNode`, `CommentThreadNode`, `CommentNode` | The head's switch and its comments; a comment's text is a story of its own |
| `ReviewDisplay` | Word's displays for review: All Markup, Simple Markup, No Markup (`Final`), Original; which runs each hides, and where a caret in hidden text is shown |
| `ReviewOverview` | The changes and comment threads in document order, for a reviewing pane: `ChangeEntry`, `ThreadEntry`, `CommentEntry` |
| `ReviewDecorations` | A `DecorationSource`: each author's colour on inserted and deleted text, open comment ranges, change bars as margin items (`ReviewDecorations.ChangeBar`) |
| `Compare`, `Comparison`, `CompareError`, `Untracked`, `ComparedDocument` | Word's Compare (WL10): `Compare.documents(original, revised, author)` gives the revised document with the differences as tracked changes, so that accepting all gives the revised one and rejecting all the original; `hasChanges`; what no change can carry is `Untracked` |
| `ProtectionNode`, `EditingRestriction`, `ProtectionHash`, `ProtectionCommands`, `ProtectionRequest`, `ProtectionError` | Word's Restrict Editing (WL10): read only, comments, tracked changes or forms, enforced by a rule of the review on every edit, outside the editable ranges a DOCX file marks; the password as Word hashes it, so that Word and Ember open each other's protection |

While tracking is on, the review's command interceptor turns an edit into its tracked form before it runs: typing
inserts marked text, deleting marks text deleted (an author's own insertion goes at once), a format change keeps
what it replaced, Enter and Backspace at a paragraph's end mark the paragraph mark, rows are marked rather than
removed, a paste is inserted text. Accepting a deletion or rejecting an insertion removes the text; accepting a
deleted paragraph mark joins the paragraph with the next. Every command is one step of the history.

The views are the editors': `ember-review-actions` has the Review group and the reviewing pane's behaviour,
`ember-browser-review` and `ember-fx-review` draw them.

## Example

```scala
import ember.editor.document.DocumentProfile
import ember.editor.review.*

val profile = new DocumentProfile(
  additions = Vector(Review.addition(ReviewSettings(authors = AuthorProvider.fixed(Author("ann", "Ann Lee")))))
)
session.dispatch(ReviewCommands.SetTracking, true)
ReviewOverview.of(session.document).changes // what the reviewing pane lists
```

## Installation

Available from 3.2.0:

```scala
libraryDependencies += "com.anjunar" %%% "scala-ee-ui-ember-review" % "3.2.0"
```
