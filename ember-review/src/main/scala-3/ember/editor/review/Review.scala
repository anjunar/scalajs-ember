package ember.editor.review

import ember.editor.clipboard.{ClipboardCommands, DocumentFragment}
import ember.editor.code.CodeCommands
import ember.editor.core.*
import ember.editor.document.ProfileAddition
import ember.editor.list.ListCommands
import ember.editor.richtext.{Flow, RichText, TypingMarks, TypingMarksValue}
import ember.editor.table.{TableCommands, TableRowNode, Tables}

import ReviewEdits.{Result, all, done}

/** What happens to an edit that cannot be tracked while tracking is on (docs/WORD-LEVEL-PLAN.md,
  * 5.9; D-WL198).
  */
enum TrackingPolicy:

  /** It is refused, and the document stays as it was: what the review shows is all that changed.
    */
  case Strict

  /** It is made without a record, and the application hears of it. */
  case Lenient

/** How the review is set up: who edits, the clock, and the policy for edits it cannot track.
  *
  * @param untracked
  *   told the name of a command made without a record under [[TrackingPolicy.Lenient]]
  */
final case class ReviewSettings(
    authors: AuthorProvider = AuthorProvider.anonymous,
    clock: ReviewClock = ReviewClock.system,
    policy: TrackingPolicy = TrackingPolicy.Strict,
    untracked: String => Unit = _ => ()
)

/** The commands of the review. */
object ReviewCommands:

  /** Tracking on or off. */
  val SetTracking: EditorCommand[Boolean] = EditorCommand.of[Boolean]("review.set-tracking")

  /** Tracking switched. */
  val ToggleTracking: EditorCommand[Unit] = EditorCommand.unit("review.toggle-tracking")

  /** Every change of the document accepted. */
  val AcceptAll: EditorCommand[Unit] = EditorCommand.unit("review.accept-all")

  /** Every change of the document rejected. */
  val RejectAll: EditorCommand[Unit] = EditorCommand.unit("review.reject-all")

  /** The changes in the selection accepted; at a caret, the change it stands in. */
  val Accept: EditorCommand[Unit] = EditorCommand.unit("review.accept")

  /** The changes in the selection rejected; at a caret, the change it stands in. */
  val Reject: EditorCommand[Unit] = EditorCommand.unit("review.reject")

  /** One change, by its id, accepted. */
  val AcceptChange: EditorCommand[String] = EditorCommand.of[String]("review.accept-change")

  /** One change, by its id, rejected. */
  val RejectChange: EditorCommand[String] = EditorCommand.of[String]("review.reject-change")

  /** The next change after the selection selected. */
  val NextChange: EditorCommand[Unit] = EditorCommand.unit("review.next-change")

  /** The change before the selection selected. */
  val PreviousChange: EditorCommand[Unit] = EditorCommand.unit("review.previous-change")

  /** A new thread on the selection, with this first comment. */
  val AddComment: EditorCommand[String] = EditorCommand.of[String]("review.add-comment")

  /** A reply at the end of a thread. */
  val Reply: EditorCommand[(NodeId, String)] = EditorCommand.of[(NodeId, String)]("review.reply")

  /** A comment's text replaced. */
  val EditComment: EditorCommand[(NodeId, String)] =
    EditorCommand.of[(NodeId, String)]("review.edit-comment")

  /** A thread marked resolved. */
  val ResolveThread: EditorCommand[NodeId] = EditorCommand.of[NodeId]("review.resolve-thread")

  /** A resolved thread opened again. */
  val ReopenThread: EditorCommand[NodeId] = EditorCommand.of[NodeId]("review.reopen-thread")

  /** A thread deleted, and its range with it. */
  val DeleteThread: EditorCommand[NodeId] = EditorCommand.of[NodeId]("review.delete-thread")

  /** A comment deleted; the first of a thread deletes the thread. */
  val DeleteComment: EditorCommand[NodeId] = EditorCommand.of[NodeId]("review.delete-comment")

  /** The commands of the review itself, which it never tracks. */
  private[review] val own: Vector[EditorCommand[?]] = Vector(
    SetTracking,
    ToggleTracking,
    AcceptAll,
    RejectAll,
    Accept,
    Reject,
    AcceptChange,
    RejectChange,
    NextChange,
    PreviousChange,
    AddComment,
    Reply,
    EditComment,
    ResolveThread,
    ReopenThread,
    DeleteThread,
    DeleteComment,
    ProtectionCommands.Protect,
    ProtectionCommands.Unprotect
  )

/** Set while the review itself accepts or rejects: its edits change the original, which the safety
  * net then lets pass, and the interceptor does not track them.
  */
private[review] object Resolving extends StateField[Boolean]:
  val name: String     = "review.resolving"
  val initial: Boolean = false

  override val onHistoryRestore: HistoryRestorePolicy = HistoryRestorePolicy.Recompute

  override def reduce(current: Boolean, candidate: CommitCandidate): Either[EditorError, Boolean] =
    Right(false)

/** The review (docs/WORD-LEVEL-PLAN.md, 5.9; WL8): tracked changes and comments.
  *
  * Its nodes, marks and properties, its commands, the interceptor that tracks the editing commands
  * of the other modules while tracking is on, and, with the strict policy, the safety net: a rule
  * that refuses a user's edit that changed the original without a record.
  */
final class ReviewExtension private (generator: NodeIdGenerator, settings: ReviewSettings)
    extends Extension:

  val id: ExtensionId = ReviewExtension.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.rich-text"), ExtensionId("ember.format"))

  private val tracker = new TrackedEditing(settings.authors, settings.clock, generator)

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes =
        Vector(TrackChangesNode, CommentsNode, CommentThreadNode, CommentNode, ProtectionNode),
      transforms = Vector(RichText.StoryNeedsBlock(CommentNode, generator)),
      fields = Vector(Resolving, Unprotecting),
      marks = ReviewMarks.descriptors,
      properties = ReviewProperties.descriptors,
      preCommitRules = Protection.rule(settings.authors) +: (
        if settings.policy == TrackingPolicy.Strict then Vector(ReviewExtension.safetyNet)
        else Vector.empty
      ),
      commands = commands
    )

  override def install(session: EditorSession): Subscription =
    session.intercept(new ReviewInterceptor(tracker, generator, settings))

  private def handled(result: Result): CommandResult =
    result: Unit
    CommandResult.Handled

  private def resolving(scope: TransformScope)(body: => Result): CommandResult =
    scope.setField(Resolving, true)
    handled(body)

  private def commands: Vector[CommandRegistration[?]] =
    import ReviewCommands.*
    Vector(
      CommandRegistration(SetTracking)((scope, on) => handled(ReviewExtension.track(scope, on))),
      CommandRegistration(ToggleTracking)((scope, _) =>
        handled(ReviewExtension.track(scope, !TrackChangesNode.isOn(scope.document)))
      ),
      CommandRegistration(AcceptAll)((scope, _) =>
        resolving(scope)(ChangeResolution.resolve(scope, generator, true, ChangeTarget.All))
      ),
      CommandRegistration(RejectAll)((scope, _) =>
        resolving(scope)(ChangeResolution.resolve(scope, generator, false, ChangeTarget.All))
      ),
      CommandRegistration(Accept)((scope, _) =>
        resolving(scope)(
          ChangeResolution.resolve(scope, generator, true, ReviewNavigation.target(scope))
        )
      ),
      CommandRegistration(Reject)((scope, _) =>
        resolving(scope)(
          ChangeResolution.resolve(scope, generator, false, ReviewNavigation.target(scope))
        )
      ),
      CommandRegistration(AcceptChange)((scope, change) =>
        resolving(scope)(ChangeResolution.resolve(scope, generator, true, ChangeTarget.One(change)))
      ),
      CommandRegistration(RejectChange)((scope, change) =>
        resolving(scope)(
          ChangeResolution.resolve(scope, generator, false, ChangeTarget.One(change))
        )
      ),
      CommandRegistration(NextChange)((scope, _) =>
        handled(ReviewNavigation.go(scope, forward = true))
      ),
      CommandRegistration(PreviousChange)((scope, _) =>
        handled(ReviewNavigation.go(scope, forward = false))
      ),
      CommandRegistration(AddComment)((scope, text) =>
        handled(
          Comments.add(scope, generator, settings.authors.current, settings.clock.now(), text)
        )
      ),
      CommandRegistration(Reply)((scope, payload) =>
        handled(
          Comments.reply(
            scope,
            generator,
            settings.authors.current,
            settings.clock.now(),
            payload._1,
            payload._2
          )
        )
      ),
      CommandRegistration(EditComment)((scope, payload) =>
        handled(Comments.edit(scope, generator, payload._1, payload._2))
      ),
      CommandRegistration(ResolveThread)((scope, thread) =>
        handled(Comments.resolve(scope, thread, resolved = true))
      ),
      CommandRegistration(ReopenThread)((scope, thread) =>
        handled(Comments.resolve(scope, thread, resolved = false))
      ),
      CommandRegistration(DeleteThread)((scope, thread) =>
        handled(Comments.deleteThread(scope, thread))
      ),
      CommandRegistration(DeleteComment)((scope, comment) =>
        handled(Comments.deleteComment(scope, comment))
      ),
      CommandRegistration(ProtectionCommands.Protect)((scope, request) =>
        handled(Protection.protect(scope, request))
      ),
      CommandRegistration(ProtectionCommands.Unprotect)((scope, password) =>
        handled(Protection.unprotect(scope, password))
      )
    )

object ReviewExtension:

  val id: ExtensionId = ExtensionId("ember.review")

  def apply(
      generator: NodeIdGenerator,
      settings: ReviewSettings = ReviewSettings()
  ): ReviewExtension =
    new ReviewExtension(generator, settings)

  /** Tracking on or off: the switch in the head there or not. */
  private[review] def track(scope: TransformScope, on: Boolean): Result =
    val document = scope.document
    if TrackChangesNode.isOn(document) == on then done
    else if on then
      document.headId match
        case None       => scope.reject(ReviewError.NoHead)
        case Some(head) =>
          scope.insert(
            head,
            document.childrenOf(head).length,
            TrackChangesNode(TrackChangesNode.fixedId)
          )
    else scope.remove(TrackChangesNode.fixedId)

  /** The safety net (D-WL196): with tracking on, an edit by the user leaves the original of the
    * body as it was. History, imports, other origins and the review's own accepting and rejecting
    * pass.
    */
  val safetyNet: PreCommitRule = PreCommitRule("review.tracked-edits-only") { candidate =>
    if candidate.meta.origin != Origin.User || !candidate.documentChanged ||
      candidate.changes.documentReplaced || candidate.fields(Resolving) ||
      !TrackChangesNode.isOn(candidate.previous.document) ||
      !TrackChangesNode.isOn(candidate.document)
    then None
    else if OriginalView.differs(candidate.previous.document, candidate.document, candidate.changes)
    then Some(ReviewError.NotTracked(candidate.meta.label.getOrElse("an edit")))
    else None
  }

/** Tracks the editing commands (D-WL193): each command the review knows is done its own way, the
  * others are done as usual and what they inserted and reformatted is recorded afterwards.
  */
private[review] final class ReviewInterceptor(
    tracker: TrackedEditing,
    generator: NodeIdGenerator,
    settings: ReviewSettings
) extends CommandInterceptor:

  val name: String = "review"

  /** The commands that make structure the review cannot record. */
  private val untrackable: Set[EditorCommand[?]] = Set(
    ClipboardCommands.Move,
    TableCommands.InsertColumn,
    TableCommands.DeleteColumn,
    TableCommands.MergeCells,
    TableCommands.SplitCell,
    ListCommands.ToggleList,
    ListCommands.Indent,
    ListCommands.Outdent,
    CodeCommands.ToggleCodeBlock,
    RichText.Quote,
    RichText.Unquote
  )

  private val own: Set[EditorCommand[?]] = ReviewCommands.own.toSet

  private val paster = new TrackedPaste(tracker, generator)

  /** The last source a paste was handed on with, and what it was handed on as. */
  private var handed = Option.empty[(DocumentFragment, DocumentFragment)]

  private def tracking(scope: TransformScope): Boolean =
    !scope.field(Resolving) && TrackChangesNode.isOn(scope.document) && !inComment(scope)

  /** With tracking on, a paste brings what its source showed: its changes accepted (WL8). */
  override def handOn[A](scope: TransformScope, command: EditorCommand[A], payload: A): A =
    payload match
      case source: DocumentFragment if (command eq ClipboardCommands.Paste) && tracking(scope) =>
        cleaned(source).asInstanceOf[A]
      case _ => payload

  private def cleaned(source: DocumentFragment): DocumentFragment =
    handed match
      case Some((known, clean)) if known eq source => clean
      case _                                       =>
        val clean = paster.clean(source)
        handed = Some((source, clean))
        clean

  def intercept[A](
      scope: TransformScope,
      command: EditorCommand[A],
      payload: A,
      proceed: () => CommandResult
  ): CommandResult =
    val before = scope.document
    val result =
      if scope.field(Resolving) || own(command) then proceed()
      else
        val tracking = TrackChangesNode.isOn(scope.document) && !inComment(scope)
        val outcome  =
          if command eq RichText.InsertText then insertText(scope, tracking, proceed)
          else if command eq RichText.InsertParagraph then insertParagraph(scope, tracking, proceed)
          else if !tracking then proceed()
          else if command eq RichText.DeleteBackward then delete(scope, backward = true)
          else if command eq RichText.DeleteForward then delete(scope, backward = false)
          else if command eq ClipboardCommands.DeleteSelection then delete(scope, backward = true)
          else if command eq ClipboardCommands.Paste then
            replace(scope, payload.asInstanceOf[DocumentFragment], proceed)
          else if (command eq TableCommands.DeleteRow) || (command eq TableCommands.DeleteTable)
          then deleteRows(scope, whole = command eq TableCommands.DeleteTable)
          else if command eq TableCommands.InsertRow then insertRows(scope, proceed)
          else if untrackable(command) then refuse(scope, command, proceed)
          else generic(scope, command, proceed)
        dropOrphans(scope, before)
        outcome
    if result == CommandResult.Handled && !(before eq scope.document) &&
      !scope.changes.documentReplaced
    then ReviewEdits.closeSeams(scope, scope.changes.childListChanged): Unit
    result

  private def inComment(scope: TransformScope): Boolean =
    ReviewFlow
      .caretOf(scope.selection)
      .orElse(scope.selection.collect { case range: RangeSelection =>
        range.focus
      })
      .exists(Comments.inComment(scope.document, _))

  private def handled(result: Result): CommandResult =
    result: Unit
    CommandResult.Handled

  /** Threads whose text the command removed go with it. */
  private def dropOrphans(scope: TransformScope, before: Document): Unit =
    if !(before eq scope.document) && !scope.changes.documentReplaced then
      Comments.dropOrphans(scope, Comments.touchedThreads(before, scope.changes)): Unit

  // -----------------------------------------------------------------------------------------
  // Typing and Enter
  // -----------------------------------------------------------------------------------------

  private def insertText(
      scope: TransformScope,
      tracking: Boolean,
      proceed: () => CommandResult
  ): CommandResult =
    scope.selection match
      case Some(range: RangeSelection) =>
        val document     = scope.document
        val (start, end) = range.ordered(document)
        // The marks as the untracked edit takes them: those at the start of what it replaces.
        val base     = TypingMarks.marksFor(scope.field(TypingMarks), document, Some(start))
        val cleaned  = tracker.typingMarks(scope, start, start, tracking = false)
        val deletion =
          if tracking && !range.isCollapsed then
            tracker.deleteRange(scope, start, end, caretAtEnd = true)
          else done
        deletion match
          case Left(_)  => CommandResult.Handled
          case Right(_) =>
            val caret  = ReviewFlow.caretOf(scope.selection).getOrElse(start)
            val wanted =
              if tracking then cleaned + Inserted(tracker.insertionChange(scope, caret))
              else cleaned
            if !tracking && wanted == base then proceed()
            else
              val previous = scope.field(TypingMarks)
              scope.setField(TypingMarks, TypingMarksValue.Explicit(wanted, caret))
              val result = proceed()
              scope.setField(TypingMarks, previous)
              if tracking then CommandResult.Handled else result
      case _ => proceed()

  private def insertParagraph(
      scope: TransformScope,
      tracking: Boolean,
      proceed: () => CommandResult
  ): CommandResult =
    val deletion = scope.selection match
      case Some(range: RangeSelection) if tracking && !range.isCollapsed =>
        val (start, end) = range.ordered(scope.document)
        tracker.deleteRange(scope, start, end, caretAtEnd = true)
      case _ => done
    if deletion.isLeft then CommandResult.Handled
    else
      val before = scope.document
      val caret  = ReviewFlow.caretOf(scope.selection)
      val block  = caret.flatMap(blockAt(before, _))
      val format = block.map(ReviewFlow.formatOf(before, _)).getOrElse(FormatSet.empty)
      val change = Option.when(tracking)(caret.map(tracker.insertionChange(scope, _))).flatten
      val result = proceed()
      val after  = ReviewFlow.caretOf(scope.selection).flatMap(blockAt(scope.document, _))
      (block, after) match
        case (Some(first), Some(second)) if first != second && scope.document.contains(first) =>
          val mark = change.fold(FormatSet.empty)(made => FormatSet.of(ParagraphInserted(made)))
          (for
            _ <- ReviewEdits.reformat(scope, first, ReviewProperties.withMarkOf(_, mark))
            _ <- ReviewEdits.reformat(scope, second, ReviewProperties.withMarkOf(_, format))
            _ <-
              if tracking then tracker.recordFormats(scope, before, tracker.fresh(scope)) else done
          yield ()): Unit
        case _ =>
          if tracking then tracker.recordFormats(scope, before, tracker.fresh(scope)): Unit
      if tracking then CommandResult.Handled else result

  private def blockAt(document: DocumentRead, point: Point): Option[NodeId] =
    if ReviewFlow.isTextBlock(document, point.owner) then Some(point.owner)
    else Flow.blockOf(document, point.owner).filter(ReviewFlow.isTextBlock(document, _))

  // -----------------------------------------------------------------------------------------
  // Deleting
  // -----------------------------------------------------------------------------------------

  private def delete(scope: TransformScope, backward: Boolean): CommandResult =
    scope.selection match
      case Some(nodes: NodeSelection) => handled(tracker.deleteNodes(scope, nodes.nodes.toVector))
      case Some(range: RangeSelection) if !range.isCollapsed =>
        val (start, end) = range.ordered(scope.document)
        handled(tracker.deleteRange(scope, start, end, caretAtEnd = !backward))
      case Some(range: RangeSelection) =>
        handled(tracker.deleteAtCaret(scope, range.focus, backward))
      case _ => CommandResult.Handled

  private def deleteRows(scope: TransformScope, whole: Boolean): CommandResult =
    val document = scope.document
    val rows     =
      if whole then
        Tables.contextAt(document, scope.selection).map(_.grid.rows).getOrElse(Vector.empty)
      else
        Tables
          .coveredAt(document, scope.selection)
          .map((context, rows, _) => rows.flatMap(context.grid.rows.lift).toVector)
          .getOrElse(Vector.empty)
    if rows.isEmpty then CommandResult.Pass
    else
      val change = tracker.fresh(scope)
      handled(all(rows) { row =>
        if ReviewProperties.rowDeleted(row.format).isDefined then done
        else ReviewEdits.reformat(scope, row.id, _ + RowDeleted(change))
      })

  // -----------------------------------------------------------------------------------------
  // Inserting
  // -----------------------------------------------------------------------------------------

  /** Paste: what is selected is deleted with tracking first, then what the source showed is
    * inserted and recorded ([[TrackedPaste]]).
    */
  private def replace(
      scope: TransformScope,
      source: DocumentFragment,
      proceed: () => CommandResult
  ): CommandResult =
    val untouched = scope.document
    // A paste of nothing leaves the selection, as it does without tracking.
    lazy val deletion = scope.selection match
      case Some(range: RangeSelection) if !range.isCollapsed =>
        val (start, end) = range.ordered(scope.document)
        tracker.deleteRange(scope, start, end, caretAtEnd = true)
      case _ => done
    if cleaned(source).isEmpty then proceed()
    else if deletion.isLeft then CommandResult.Handled
    else
      clearOfDeleted(scope, between = false): Unit
      paster.paste(scope, cleaned(source), proceed) match
        case CommandResult.Pass if !(untouched eq scope.document) => CommandResult.Handled
        case other                                                => other

  private def insertRows(scope: TransformScope, proceed: () => CommandResult): CommandResult =
    val before = scope.document
    val result = proceed()
    if result == CommandResult.Handled then
      val change = tracker.fresh(scope)
      val rows   = scope.changes.created.toVector.filter(id =>
        !before.contains(id) && scope.document.node(id).exists(_.isInstanceOf[TableRowNode])
      )
      all(rows) { row =>
        (scope.document.parentOf(row), scope.document.indexOfChild(row)) match
          case (Some(table), Some(index)) =>
            tracker.markInserted(
              scope,
              Point.childrenBefore(table, index),
              Point.childrenAfter(table, index + 1),
              change
            )
          case _ => done
      }: Unit
    result

  /** Any other command: done as usual; what it inserted at the caret is marked, what it changed in
    * the formatting of what was there is recorded.
    */
  private def generic[A](
      scope: TransformScope,
      command: EditorCommand[A],
      proceed: () => CommandResult
  ): CommandResult =
    clearOfDeleted(scope, between = true): Unit
    val before = scope.document
    val caret  = ReviewFlow.caretOf(scope.selection)
    val marks  = caret.map(point =>
      (
        scope.track(point.withAffinity(Affinity.Before)),
        scope.track(point.withAffinity(Affinity.After))
      )
    )
    val result = proceed()
    // Undo and redo restore an earlier document, which is what it was: nothing to record.
    if result == CommandResult.Handled && !(before eq scope.document) &&
      !scope.changes.documentReplaced
    then
      lazy val change = tracker.fresh(scope)
      (for
        _ <- marks.fold(done)((from, to) =>
          tracker.markInserted(scope, from.current.point, to.current.point, change)
        )
        _ <- tracker.recordFormats(scope, before, change)
      yield ()): Unit
      if settings.policy == TrackingPolicy.Lenient &&
        OriginalView.differs(before, scope.document, scope.changes)
      then settings.untracked(command.name)
    result

  /** A caret at the end of deleted text, where a tracked deletion leaves it, goes past it: to the
    * start of the run that follows in its block, else, `between`, between the two nodes. A command
    * that inserts there puts its content into a node of its own or the following run, never into
    * the deleted one, and the points the insertion is read between move with it. A paste, read by
    * its final view, stays at the run's end where no run follows: between two nodes it took an open
    * fragment for blocks of its own (WL8).
    */
  private def clearOfDeleted(scope: TransformScope, between: Boolean): Result =
    val document = scope.document
    ReviewFlow.caretOf(scope.selection) match
      case Some(caret @ Point.Text(run, offset, _)) =>
        (document.node(run), document.parentOf(run), document.indexOfChild(run)) match
          case (Some(text: TextNode), Some(parent), Some(index))
              if offset == text.text.length && ReviewMarks.deleted(text.marks).isDefined =>
            val next = document.childrenOf(parent).lift(index + 1).flatMap(document.node)
            val to   = next match
              case Some(following: TextNode) if ReviewMarks.deleted(following.marks).isEmpty =>
                Point.textBefore(following.id, 0)
              case _ if between => Point.childrenBefore(parent, index + 1)
              case _            => caret
            if to == caret then done else scope.select(RangeSelection.caret(to))
          case _ => done
      case _ => done

  /** A command the review cannot record: refused under the strict policy, done and reported under
    * the lenient one.
    */
  private def refuse[A](
      scope: TransformScope,
      command: EditorCommand[A],
      proceed: () => CommandResult
  ): CommandResult =
    settings.policy match
      case TrackingPolicy.Strict =>
        scope.reject(ReviewError.NotTracked(command.name)): Unit
        CommandResult.Handled
      case TrackingPolicy.Lenient =>
        val result = proceed()
        if result == CommandResult.Handled then settings.untracked(command.name)
        result

/** The review as an addition to a document profile (docs/WORD-LEVEL-PLAN.md, WL8). */
object Review:

  def addition(settings: ReviewSettings = ReviewSettings()): ProfileAddition =
    ProfileAddition(
      "review",
      generator => Vector(ReviewExtension(generator, settings)),
      ReviewJson.json,
      ReviewHtml.html
    )
