# Moving from scala-ee-ui-ember 3.1 to 3.2

3.2 is phase WL8 of [WORD-LEVEL-PLAN.md](WORD-LEVEL-PLAN.md) with stage DX4: comments and tracked changes as Word
has them, in the model, in both editors with Word's Review group and a reviewing pane, and in DOCX files. It adds to
3.1 and breaks nothing an application calls (section 4): code that compiles against 3.1 compiles against 3.2
unchanged.

To move, change the version of every Ember artifact to 3.2.0 at once. To give users the review, do what section 1
says; nothing else is needed. An application that does not add the review sees no change.

## 1. What an application adds

**The profile.** The review is an addition of the profile, with the settings of the editor's user:

```scala
import ember.editor.document.DocumentProfile
import ember.editor.review.{Author, AuthorProvider, Review, ReviewSettings}

val review  = Review.addition(ReviewSettings(authors = AuthorProvider.fixed(Author("ann", "Ann Lee"))))
val profile = new DocumentProfile(additions = Vector(review /* , the profile's other additions */))
```

`ReviewSettings` names who edits (`AuthorProvider`), the clock (`ReviewClock`), the `TrackingPolicy` (`Strict`, the
default, refuses an edit tracking cannot record; `Lenient` makes it and tells `untracked`) and the hook for such
edits. Whether tracking is on is part of the document (`ReviewCommands.SetTracking`), so it is saved with it and
switching it is a step of the history.

**The editors.** The Review group, the displays (All Markup, Simple Markup, No Markup, Original), the authors'
colours, the change bars and the reviewing pane are additions of the editors:

```scala
import ember.editor.browserreview.BrowserReview
import ember.editor.fxreview.FxReview

DocumentEditorOptions(profile = profile, additions = Vector(new BrowserReview()))   // the browser
FxDocumentEditorOptions(profile = profile, additions = Vector(new FxReview()))      // JavaFX
```

Their labels are English and German (`ReviewText`), under the editor's `ActionText`, whose own entries win.
`BrowserReview.css` is installed once per document by the addition; `--ember-review-pane-width` and
`--ember-review-bar` set the pane's width and the bars' colour.

**DOCX.** `ember-docx` reads and writes comments, tracked changes and Word's Track Changes switch as the review
where the profile has it: a profile with `DocxFormat.addition` and `Review.addition` gets them without another
change. A profile without the review keeps them in the file's own form, as 3.1 did.

## 2. New modules and dependencies

| Artifact | What it is |
| --- | --- |
| `scala-ee-ui-ember-review` | Tracked changes and comments: the marks, properties and nodes, tracked editing, accept and reject, comments, the displays, the overview, the decorations, JSON and HTML |
| `scala-ee-ui-ember-review-actions` | The Review group and the reviewing pane's behaviour, on any platform |
| `scala-ee-ui-ember-browser-review` | The review in the browser's document editor (Scala.js only) |
| `scala-ee-ui-ember-fx-review` | The review in the JavaFX document editor (JVM only) |

`ember-docx` depends on `ember-review` now. The controls, `ember-document-formats` and the content profiles do not:
the mail and text profiles pull neither the review nor a page module and pay nothing for them (5.12 of the plan).

## 3. Documents

A document of 3.2 can hold node types 3.1 does not know: `TrackChangesNode`, `CommentsNode`, `CommentThreadNode`
and `CommentNode` in the head, the marks `ember.review.inserted/1`, `ember.review.deleted/1`,
`ember.review.reformatted/1` and `ember.review.comments/1`, and the properties of paragraph marks and rows
`ember.review.paragraph-inserted/1`, `ember.review.paragraph-deleted/1`, `ember.review.format-changed/1`,
`ember.review.row-inserted/1` and `ember.review.row-deleted/1`. 3.1 refuses such a document under
`UnknownNodePolicy.Strict` (`DecodeError.UnknownNodeType`, `DecodeError.UnknownMark`,
`DecodeError.UnknownProperty`) and keeps those parts as unsupported ones under `UnknownNodePolicy.Preserve`. A
document without them is read by both, as before.

The HTML export of a document with the review writes inserted text in `<ins>` and deleted text in `<del>`, and the
editors draw them so too; it writes no comment, as the head is not written, and no markup for a comment's range.
In the browser the surface names its display in `data-ember-review-display`; the pane is an
`<aside class="ember-review-pane">`. On JavaFX the pane has the style class `ember-review-pane`.

## 4. API

TASTy-MiMa compared every 3.1.0 artifact with its 3.2.0-SNAPSHOT counterpart, 43 Scala.js and 40 JVM artifacts,
and every 3.0.0 artifact as well (appendix U.7 of the plan). Against 3.1.0 it found no problem in 81 of them, and
in the two rows of `ember-docx` the same two, the constructors of `BodyWriter` and `ReadContext`; against 3.0.0
the nine of [MIGRATION-3.1.md](MIGRATION-3.1.md), section 4. All of them are members of package-private types
(`private[docx]`), which no application can name. 3.2 has new modules, types, objects and concrete methods only;
no field of an existing case class and no abstract member of a trait an application implements is new.

The seams 3.2 adds are new traits and concrete methods (C-WL17 to C-WL19 of the plan): `CommandInterceptor` with
`EditorSession.intercept`, `HtmlRefinement` with `HtmlSupport.refinedBy`, `DocumentViewAddition` and
`FxDocumentViewAddition`, `SelectionPort.present`, `FxDocumentView.hideRuns` and the margin painters
`BrowserDecorations.drawMargins` and `FxDecorations.drawMargins`. A mark or property codec gets `encodeIn` and
`decodeIn`, which call the old `encode` and `decode` unless a codec overrides them: a codec of one's own needs no
change.
