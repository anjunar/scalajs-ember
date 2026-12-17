package ember.editor.reviewactions

import ember.editor.actions.{ActionText, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.review.*
import ember.editor.ribbon.RibbonFragment
import ember.editor.toolbar.*

/** The review as an editor addition (docs/WORD-LEVEL-PLAN.md, 5.9 and 5.12; D-WL202): the Review
  * group in the toolbar, over a [[ReviewViewState]] that the platform's review part shares. The
  * document's profile needs the review's profile addition (`Review.addition`) for its nodes, marks
  * and commands; this is the part an editor shows.
  *
  * `BrowserReview` (`ember-browser-review`) and `FxReview` (`ember-fx-review`) extend it with what
  * they draw: the display, the change bars, the pane.
  */
class ReviewAddition(val state: ReviewViewState = new ReviewViewState())
    extends EditorAddition
    with RibbonAddition:

  override def ribbonTexts(language: String): Map[String, String] = ReviewRibbon.texts(language)

  /** Where the items go in a ribbon (docs/RIBBON-PLAN.md, 5.4). */
  def ribbon(parts: EditorParts): RibbonFragment = ReviewRibbon.review(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new ReviewActions(session, state, text, available).group)

/** Word's Review group over one session: Track Changes, the display for review, the reviewing pane,
  * the way from change to change, accept and reject, and a new comment.
  */
final class ReviewActions(
    session: EditorSession,
    state: ReviewViewState,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text = ReviewText.over(base)

  private def enabled: Boolean = available() && session.selection.isDefined

  private def tracking: Boolean = TrackChangesNode.isOn(session.document)

  private def dispatch[A](
      id: String,
      command: EditorCommand[A],
      payload: A
  ): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .dispatch(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Push))(command, payload)
        .flatMap(outcome =>
          if outcome.wasHandled then Right(()) else Left(ToolbarFailure(text(id)))
        )

  /** Switches tracking on or off. */
  def toggleTracking(): Either[EditorError, Unit] =
    dispatch("track-changes", ReviewCommands.ToggleTracking, ())

  /** Shows the review another way: a view option, no edit. */
  def show(display: ReviewDisplay): Either[EditorError, Unit] =
    state.display = display
    Right(())

  /** Shows or hides the reviewing pane. */
  def togglePane(): Either[EditorError, Unit] =
    state.paneShown = !state.paneShown
    Right(())

  /** Word's New Comment dialog: the comment's text, a line per paragraph. */
  def commentForm: DialogForm =
    DialogForm(
      text("new-comment"),
      Vector(
        FormSection(
          text("new-comment"),
          Vector(FormField.Text("comment-text", text("comment-text"), "", columns = 40))
        )
      ),
      values =>
        val comment = values.getOrElse("comment-text", "")
        if comment.trim.isEmpty then Left(ToolbarFailure(text("no-comment-text")))
        else dispatch("new-comment", ReviewCommands.AddComment, comment)
      ,
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** The group. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("review"),
      Vector(
        ToolbarAction(
          "track-changes",
          text("track-changes"),
          () => CommandState(available(), Some(tracking.toString)),
          () => toggleTracking(),
          icon = Some("track_changes")
        ),
        ToolbarChoice[ReviewDisplay](
          "review-display",
          text("review-display"),
          ReviewDisplay.values.toVector.map(display => ToolbarOption(display, text(display.key))),
          () => ValueState(true, Some(state.display)),
          show
        ),
        ToolbarAction(
          "reviewing-pane",
          text("reviewing-pane"),
          () => CommandState(true, Some(state.paneShown.toString)),
          () => togglePane()
        ),
        ToolbarAction(
          "previous-change",
          text("previous-change"),
          () => CommandState(enabled),
          () => dispatch("previous-change", ReviewCommands.PreviousChange, ())
        ),
        ToolbarAction(
          "next-change",
          text("next-change"),
          () => CommandState(enabled),
          () => dispatch("next-change", ReviewCommands.NextChange, ())
        ),
        ToolbarAction(
          "accept",
          text("accept"),
          () => CommandState(enabled),
          () => dispatch("accept", ReviewCommands.Accept, ())
        ),
        ToolbarAction(
          "reject",
          text("reject"),
          () => CommandState(enabled),
          () => dispatch("reject", ReviewCommands.Reject, ())
        ),
        ToolbarAction(
          "accept-all",
          text("accept-all"),
          () => CommandState(available()),
          () => dispatch("accept-all", ReviewCommands.AcceptAll, ())
        ),
        ToolbarAction(
          "reject-all",
          text("reject-all"),
          () => CommandState(available()),
          () => dispatch("reject-all", ReviewCommands.RejectAll, ())
        ),
        ToolbarDialog(
          "new-comment",
          text("new-comment"),
          () => CommandState(enabled),
          () => Right(commentForm)
        )
      )
    )
