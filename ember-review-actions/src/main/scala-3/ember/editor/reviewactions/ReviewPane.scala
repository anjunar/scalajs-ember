package ember.editor.reviewactions

import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.review.*
import ember.editor.toolbar.ToolbarFailure

/** What the reviewing pane does, on any platform (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL202): the
  * changes and comment threads of the document in order ([[ReviewOverview]]), and what an entry
  * offers: go to it, accept or reject a change, reply to a thread, resolve, reopen or delete it.
  * The browser and JavaFX draw it; the overview is computed again only after the document changed.
  */
final class ReviewPane(
    val session: EditorSession,
    base: ActionText = ActionText.English,
    available: () => Boolean = () => true
):

  /** The pane's labels, the review's beneath the editor's. */
  val text: ActionText = ReviewText.over(base)

  private var cached: Option[(Revision, ReviewOverview)] = None

  /** The changes and threads of the document as it is now. */
  def overview: ReviewOverview =
    val revision = session.state.documentRevision
    cached match
      case Some((at, overview)) if at == revision => overview
      case _                                      =>
        val overview = ReviewOverview.of(session.document)
        cached = Some(revision -> overview)
        overview

  /** What an entry says it did: its kinds' labels. */
  def describe(entry: ChangeEntry): String = entry.kinds.map(kind => text(kind.key)).mkString(", ")

  /** An author and, where known, the time, as the pane writes them under an entry. */
  def byline(author: Author, at: Option[Timestamp]): String =
    val name = if author.name.nonEmpty then author.name else author.label
    at.fold(name)(time => s"$name, ${time.iso.take(16).replace('T', ' ')}")

  /** Calls `listener` after a commit that changed the document. */
  def onChange(listener: () => Unit): Subscription =
    session.onCommit(commit => if commit.documentChanged then listener())

  /** Selects a change's stretch. */
  def goTo(entry: ChangeEntry): Either[EditorError, Unit] = select(entry.start, entry.end)

  /** Selects the text a thread discusses. */
  def goTo(thread: ThreadEntry): Either[EditorError, Unit] =
    thread.range.fold(Left(ToolbarFailure(text("no-change"))))((start, end) => select(start, end))

  /** Accepts a change, everywhere it is. */
  def accept(entry: ChangeEntry): Either[EditorError, Unit] =
    dispatch("accept", ReviewCommands.AcceptChange, entry.change.id)

  /** Rejects a change, everywhere it is. */
  def reject(entry: ChangeEntry): Either[EditorError, Unit] =
    dispatch("reject", ReviewCommands.RejectChange, entry.change.id)

  /** Adds a reply at the end of a thread. */
  def reply(thread: ThreadEntry, reply: String): Either[EditorError, Unit] =
    if reply.trim.isEmpty then Left(ToolbarFailure(text("no-comment-text")))
    else dispatch("reply", ReviewCommands.Reply, (thread.thread, reply))

  /** Marks a thread resolved, or opens it again. */
  def resolve(thread: ThreadEntry, resolved: Boolean): Either[EditorError, Unit] =
    if resolved then dispatch("resolve", ReviewCommands.ResolveThread, thread.thread)
    else dispatch("reopen", ReviewCommands.ReopenThread, thread.thread)

  /** Deletes a thread and its range. */
  def delete(thread: ThreadEntry): Either[EditorError, Unit] =
    dispatch("delete-thread", ReviewCommands.DeleteThread, thread.thread)

  private def select(start: Point, end: Point): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .update(TransactionMeta.labelled("review-go-to"))(
          _.select(RangeSelection(start, end)): Unit
        )
        .map(_ => ())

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
