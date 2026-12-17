package ember.editor.fxreview

import ember.editor.core.*
import ember.editor.fxdecoration.FxDecorations
import ember.editor.fxdocumentcontrol.{FxDocumentEditorView, FxDocumentViewAddition}
import ember.editor.review.ReviewDecorations
import ember.editor.reviewactions.{ReviewAddition, ReviewPane, ReviewViewState}
import javafx.scene.paint.Color

/** The review in the JavaFX document editor (docs/WORD-LEVEL-PLAN.md, 5.9; WL8, D-WL202), the twin
  * of `BrowserReview`: the Review group, and on the editor's view
  *
  *   - the display: the runs it hides are left out of their blocks, so the caret passes them;
  *   - the review's decorations: authors' colours on the lines under and through runs, comment
  *     ranges, change bars;
  *   - the reviewing pane on the right of the document.
  *
  * Give it to `FxDocumentEditorOptions.additions`, and the review's profile addition
  * (`Review.addition`) to the profile.
  */
final class FxReview(state: ReviewViewState = new ReviewViewState())
    extends ReviewAddition(state)
    with FxDocumentViewAddition:

  def attach(shown: FxDocumentEditorView): Subscription =
    val editor = shown.editor
    val source = editor.decorations.add(state.decorations)
    shown.painter.drawMargins((key, bounds) =>
      if key == ReviewDecorations.ChangeBar then
        Some(FxDecorations.marginBar(bounds, FxReview.BarColor))
      else FxDecorations.bar(key, bounds)
    )
    val pane = new FxReviewPane(
      new ReviewPane(editor.session, editor.options.text, () => editor.editable),
      () => if editor.toolbar != null then editor.toolbar.refresh()
    )
    var side         = Subscription.cancelled
    def show(): Unit =
      val display = state.display
      val hidden  =
        Option.when(display.hidesRuns)((run: TextNode, _: DocumentRead) => display.hides(run.marks))
      shown.view.hideRuns(hidden)
      if state.paneShown && !side.isActive then side = shown.side(pane.node)
      else if !state.paneShown && side.isActive then side.dispose()
      pane.visible = state.paneShown
    show()
    val following = state.onChange(() =>
      show()
      if editor.toolbar != null then editor.toolbar.refresh()
    )
    Subscription { () =>
      following.dispose()
      side.dispose()
      pane.dispose()
      shown.view.hideRuns(None)
      shown.painter.drawMargins(FxDecorations.bar)
      source.dispose()
    }

object FxReview:

  /** The colour of a change bar. */
  val BarColor: Color = Color.rgb(180, 0, 0)
