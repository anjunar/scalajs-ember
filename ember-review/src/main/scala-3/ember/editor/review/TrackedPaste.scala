package ember.editor.review

import ember.editor.clipboard.DocumentFragment
import ember.editor.core.*
import ember.editor.richtext.{BlockSplit, ParagraphNode, StoryNode, TextEditing}
import ember.editor.table.TableRowNode

import ReviewEdits.{Result, all, done}

/** Paste with tracking on (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL199).
  *
  * A paste brings what its source showed: the source's own changes are accepted in it before it is
  * handed on ([[clean]]), so that the insertion is the current author's one change. Into a
  * paragraph of the body it then goes as a word processor records it: the paragraph is split at the
  * caret as Enter splits it, the new mark inserted and the second half holding the paragraph's own
  * mark; the source's blocks go between the halves, each mark inserted; where the paste without
  * tracking would merge its first or last block with the paragraph, or drop a half the final view
  * shows empty, the halves are merged here, so that the final view reads as the untracked paste's
  * and the original as before. Elsewhere (a cell, a note, a list) the paste is done as usual and
  * what it brought is read off the final view.
  */
private[review] final class TrackedPaste(tracker: TrackedEditing, generator: NodeIdGenerator):

  private val acceptAll = EditorCommand.unit("ember.review.paste-source")

  // -----------------------------------------------------------------------------------------
  // The source
  // -----------------------------------------------------------------------------------------

  /** `fragment` as its final view shows it: deleted text, units and rows gone, a deleted mark
    * joining its block with the next, the other records fallen away. A mark the fragment does not
    * hold -- that of its open last block -- is not taken, and an open block at either edge left
    * without content goes, as the fragment of the final view would not hold it.
    */
  def clean(fragment: DocumentFragment): DocumentFragment =
    val source = fragment.document
    if fragment.isEmpty || !carriesReview(source) then fragment
    else
      var openStart = fragment.openStart
      // A last block whose mark is deleted goes on in the final view: the source ended inside it.
      var openEnd = lastBranch(source, 64).zipWithIndex
        .findLast((id, _) => ReviewFlow.isTextBlock(source, id))
        .collect {
          case (id, index)
              if ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(source, id)).isDefined =>
            math.max(fragment.openEnd, index + 1)
        }
        .getOrElse(fragment.openEnd)
      val session = EditorSession.create(source)
      session.register(acceptAll) { (scope, _) =>
        (for
          _ <- all(lastBranch(scope.document, openEnd))(
            ReviewEdits.reformat(scope, _, _ - ParagraphDeleted.propertyId)
          )
          _ <- ChangeResolution.resolve(scope, generator, accept = true, ChangeTarget.All)
          _ <- edge(scope, first = false, openEnd).map(dropped => if dropped then openEnd = 0)
          _ <- edge(scope, first = true, openStart).map(dropped => if dropped then openStart = 0)
        yield ()): Unit
        CommandResult.Handled
      }: Unit
      session.dispatch(acceptAll) match
        case Right(_) =>
          val cleaned = session.document
          DocumentFragment
            .create(cleaned, openStart, openEnd)
            .orElse(DocumentFragment.create(cleaned))
            .getOrElse(fragment)
        case Left(_) => fragment

  private def carriesReview(document: Document): Boolean =
    document.inDocumentOrder.exists {
      case marked: MarkedNode       => ReviewMarks.changeIds.exists(marked.marks.contains)
      case formatted: FormattedNode =>
        ReviewProperties.ids.exists(formatted.format.contains)
      case _ => false
    }

  /** The blocks along the fragment's last branch down to its open depth. */
  private def lastBranch(document: DocumentRead, depth: Int): Vector[NodeId] =
    Iterator
      .iterate(Option(document.rootId))(_.flatMap(document.childrenOf(_).lastOption))
      .slice(1, depth + 1)
      .flatten
      .toVector

  /** Drops the open root at one edge when it holds nothing; whether it did. */
  private def edge(scope: TransformScope, first: Boolean, open: Int): Either[UpdateError, Boolean] =
    val document = scope.document
    val roots    = document.childrenOf(document.rootId)
    val root     = if first then roots.headOption else roots.lastOption
    root match
      case Some(id) if open > 0 && holdsNothing(document, id) => scope.remove(id).map(_ => true)
      case _                                                  => Right(false)

  private def holdsNothing(document: DocumentRead, id: NodeId): Boolean =
    document.subtreeOf(id).flatMap(document.node).forall {
      case text: TextNode => text.text.isEmpty
      case _: ElementNode => true
      case _              => false
    }

  // -----------------------------------------------------------------------------------------
  // The paste
  // -----------------------------------------------------------------------------------------

  /** Pastes `brought`, already clean, at the caret and records it as inserted by one change. */
  def paste(
      scope: TransformScope,
      brought: DocumentFragment,
      proceed: () => CommandResult
  ): CommandResult =
    val document = scope.document
    val caret    = ReviewFlow.caretOf(scope.selection)
    val block    = caret.flatMap(point => blockAt(document, point))
    val inlined  = inlineShape(brought)
    (caret, block) match
      case _ if brought.isEmpty                    => proceed()
      case (Some(point: Point.Text), _) if inlined => intoRun(scope, point, brought, proceed)
      case (Some(point), Some(paragraph))
          if document.parentOf(paragraph).contains(document.rootId) &&
            !(inlined && point.isInstanceOf[Point.Text]) =>
        intoBody(scope, point, paragraph, brought, inlined, proceed)
      case _ => asUsual(scope, caret, proceed)

  /** Into the run at the caret, as the untracked paste puts one open paragraph of text: its runs
    * and units come between the run's two halves, and are what is marked.
    */
  private def intoRun(
      scope: TransformScope,
      caret: Point.Text,
      brought: DocumentFragment,
      proceed: () => CommandResult
  ): CommandResult =
    val before = scope.document
    val parent = before.parentOf(caret.owner)
    val count  = brought.document.childrenOf(brought.roots.head).length
    val result = proceed()
    if result == CommandResult.Handled && !(before eq scope.document) then
      val change = tracker.fresh(scope)
      val came   = parent.toVector
        .flatMap(scope.document.childrenOf)
        .filterNot(before.contains)
        .take(count)
      val all = came.flatMap(scope.document.subtreeOf).toSet
      (for
        _ <- ReviewEdits.all(came)(mark(scope, _, all, None, change))
        _ <- tracker.recordFormats(scope, before, change)
      yield ()): Unit
    result

  /** The shape the untracked paste puts into the run at the caret: one open paragraph of text. */
  private def inlineShape(fragment: DocumentFragment): Boolean =
    val source = fragment.document
    fragment.openStart == 1 && fragment.openEnd == 1 && fragment.roots.size == 1 &&
    source.node(fragment.roots.head).exists(_.isInstanceOf[ParagraphNode]) &&
    source
      .childrenOf(fragment.roots.head)
      .forall(child => !source.node(child).exists(_.isInstanceOf[ElementNode]))

  private def blockAt(document: DocumentRead, point: Point): Option[NodeId] =
    if ReviewFlow.isTextBlock(document, point.owner) then Some(point.owner)
    else
      document
        .ancestorsOf(point.owner)
        .find(ReviewFlow.isTextBlock(document, _))

  /** Done as usual, then what came is read off the final view. The blocks it made carry no record
    * of their own: what they were cloned from had it.
    */
  private def asUsual(
      scope: TransformScope,
      caret: Option[Point],
      proceed: () => CommandResult
  ): CommandResult =
    val before = scope.document
    val result = proceed()
    if result == CommandResult.Handled && !(before eq scope.document) then
      lazy val change = tracker.fresh(scope)
      val made        = scope.changes.created.filter(id => !before.contains(id)).toVector
      (for
        _ <- all(made)(ReviewEdits.reformat(scope, _, ReviewProperties.without))
        _ <- caret.fold(done)(tracker.markBrought(scope, before, _, change))
        _ <- tracker.recordFormats(scope, before, change)
      yield ()): Unit
    result

  /** One side of the final view's paragraph around the caret: whether it holds nothing, and the
    * block it starts in (for the side before the caret).
    */
  private final case class Side(empty: Boolean, start: NodeId)

  private def side(document: DocumentRead, caret: Point, block: NodeId, backward: Boolean): Side =
    val pieces =
      if backward then ReviewFlow.before(document, caret) else ReviewFlow.after(document, caret)
    var empty = true
    var start = block
    var going = true
    while going && pieces.hasNext do
      pieces.next() match
        case Piece.Chars(run, from, to) =>
          if to > from && ReviewMarks.inFinal(run.marks) then empty = false
        case Piece.Atom(node, _, _) => if ReviewMarks.inFinal(node.marks) then empty = false
        case Piece.End(end)         =>
          val deleted =
            ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(document, end)).isDefined
          if !deleted then going = false
          else if backward then start = end
        case _ => going = false
    Side(empty, start)

  /** Two text blocks the untracked paste would merge: of one kind, with one format. */
  private def alike(document: DocumentRead, left: NodeId, right: NodeId): Boolean =
    (document.node(left), document.node(right)) match
      case (Some(a: FormattedNode), Some(b: FormattedNode)) =>
        ReviewFlow.isTextBlock(document, left) && ReviewFlow.isTextBlock(document, right) &&
        a.getClass == b.getClass && TextBlockKind.of(a) == TextBlockKind.of(b) &&
        ReviewProperties.without(a.format) == ReviewProperties.without(b.format)
      case _ => false

  private def intoBody(
      scope: TransformScope,
      caret: Point,
      paragraph: NodeId,
      brought: DocumentFragment,
      inlined: Boolean,
      proceed: () => CommandResult
  ): CommandResult =
    val before = scope.document
    val root   = before.rootId
    val head   = side(before, caret, paragraph, backward = true)
    val tail   = side(before, caret, paragraph, backward = false)
    val change = tracker.fresh(scope)
    val own    = ReviewFlow.formatOf(before, paragraph)

    // The split, as Enter makes it: the new mark ends the first half, the paragraph's own the
    // second, which takes the kind and format of the final view's paragraph.
    val split = TextEditing.insertParagraph(scope, generator, BlockSplit.none).flatMap { _ =>
      ReviewFlow
        .caretOf(scope.selection)
        .flatMap(blockAt(scope.document, _))
        .filter(second => second != paragraph && scope.document.parentOf(second).contains(root))
        .toRight(Option.empty[NodeId])
        .left
        .map(_ => UpdateError.Rejected(ReviewError.NotTracked("clipboard.paste")))
        .flatMap(second => shape(scope, second, head.start, own).map(_ => second))
        .flatMap(second =>
          ReviewEdits
            .reformat(
              scope,
              paragraph,
              ReviewProperties.withMarkOf(_, FormatSet.of(ParagraphInserted(change)))
            )
            .map(_ => second)
        )
    }
    split match
      case Left(_)       => CommandResult.Handled
      case Right(second) =>
        val placed = scope.document
        scope
          .select(
            RangeSelection.caret(Point.childrenBefore(root, placed.indexOfChild(second).get))
          )
          .fold(
            _ => CommandResult.Handled,
            _ =>
              val result = proceed()
              if result == CommandResult.Handled then
                (for
                  _ <- arrange(
                    scope,
                    placed,
                    paragraph,
                    second,
                    head,
                    tail,
                    brought,
                    inlined,
                    change
                  )
                  _ <- tracker.recordFormats(scope, before, change)
                yield ()): Unit
              CommandResult.Handled
          )

  /** The second half of the split: kind and format of `model`, the end mark of `marks`. */
  private def shape(
      scope: TransformScope,
      second: NodeId,
      model: NodeId,
      marks: FormatSet
  ): Result =
    val document = scope.document
    (document.node(second), document.node(model)) match
      case (Some(node: FormattedNode), Some(like: FormattedNode)) =>
        val format = ReviewProperties.withMarkOf(ReviewProperties.without(like.format), marks)
        val kind   = TextBlockKind.of(like)
        val made   = kind
          .filter(k => !TextBlockKind.of(node).contains(k))
          .flatMap(TextBlockKind.rebuild(node, _, format))
        made.fold(ReviewEdits.reformat(scope, second, _ => format))(scope.replace(second, _))
      case _ => done

  /** The brought blocks between the halves, merged where the untracked paste merges, then marked.
    */
  private def arrange(
      scope: TransformScope,
      placed: DocumentRead,
      first: NodeId,
      second: NodeId,
      head: Side,
      tail: Side,
      brought: DocumentFragment,
      inlined: Boolean,
      change: Change
  ): Result =
    val document = scope.document
    val root     = document.rootId
    val roots    = (document.indexOfChild(first), document.indexOfChild(second)) match
      case (Some(from), Some(to)) =>
        document.childrenOf(root).slice(from + 1, to).filterNot(placed.contains)
      case _ => Vector.empty
    if roots.isEmpty then done
    else
      val text   = (id: NodeId) => ReviewFlow.isTextBlock(scope.document, id)
      var moved  = Vector.empty[NodeId]
      var merged = false
      var holder = Option.empty[NodeId]
      def move(from: NodeId, to: NodeId, brought: Boolean): Result =
        val children = scope.document.childrenOf(from)
        if brought then moved ++= children
        val at = scope.document.childrenOf(to).length
        all(children.zipWithIndex)((child, index) => scope.move(child, to, at + index))
      // What the paste brought, before the second half's runs move into one of its blocks.
      val came             = roots.flatMap(document.subtreeOf).toSet
      val firstRoot        = roots.head
      val headStep: Result =
        if inlined || (!head.empty && brought.openStart > 0 && text(firstRoot) &&
            alike(scope.document, head.start, firstRoot))
        then
          merged = true
          move(firstRoot, first, brought = true).flatMap(_ => scope.remove(firstRoot))
        else if head.empty && text(firstRoot) then
          merged = true
          for
            _ <- take(scope, head.start, firstRoot)
            _ <- move(firstRoot, first, brought = true)
            _ <- scope.remove(firstRoot)
          yield ()
        else if head.empty && head.start == first then
          // A block of the source, no paragraph, opens the final view's paragraph: the empty
          // first half goes, and the second, with its format, opens it in the original.
          val format = ReviewFlow.formatOf(scope.document, first)
          for
            _ <- all(scope.document.childrenOf(first).zipWithIndex)((child, index) =>
              scope.move(child, second, index)
            )
            _ <- shape(scope, second, first, ReviewFlow.formatOf(scope.document, second))
            _ <- ReviewEdits.reformat(
              scope,
              second,
              ReviewProperties.withMarkOf(format, _)
            )
            _ <- scope.remove(first)
          yield ()
        else done
      val last =
        if merged && roots.size == 1 then first
        else roots.last
      def start(of: NodeId) = if of == first then head.start else of
      def tailStep: Result  =
        if text(last) && (inlined || tail.empty ||
            (brought.openEnd > 0 && alike(scope.document, start(last), second)))
        then
          holder = Some(last)
          val marks = ReviewFlow.formatOf(scope.document, second)
          for
            _ <- move(second, last, brought = false)
            _ <- ReviewEdits.reformat(scope, last, ReviewProperties.withMarkOf(_, marks))
            _ <- scope.remove(second)
          yield ()
        else done
      for
        _ <- headStep
        _ <- tailStep
        _ <- all(roots.filter(scope.document.contains))(mark(scope, _, came, holder, change))
        _ <- all(moved.filter(scope.document.contains))(mark(scope, _, came, holder, change))
      yield ()

  /** The final view's paragraph `start` takes the kind and format of the brought block `model`; its
    * own review properties stay, and what it had is recorded by the formatting step.
    */
  private def take(scope: TransformScope, start: NodeId, model: NodeId): Result =
    val document = scope.document
    (document.node(start), document.node(model)) match
      case (Some(node: FormattedNode), Some(like: FormattedNode)) =>
        val format =
          FormatSet.from(
            ReviewProperties.without(like.format).properties ++
              ReviewProperties.only(node.format).properties
          )
        val made = TextBlockKind
          .of(like)
          .filter(k => !TextBlockKind.of(node).contains(k))
          .flatMap(TextBlockKind.rebuild(node, _, format))
        made.fold(ReviewEdits.reformat(scope, start, _ => format))(scope.replace(start, _))
      case _ => done

  /** Marks what was brought as inserted by `change`: runs and units, the marks of its blocks but
    * the one that holds the paragraph's own, its rows and the blocks passed whole.
    */
  private def mark(
      scope: TransformScope,
      id: NodeId,
      came: Set[NodeId],
      holder: Option[NodeId],
      change: Change
  ): Result =
    if !came(id) then done
    else
      scope.document.node(id) match
        case Some(_: TextNode) =>
          ReviewEdits.remark(scope, id, marks => marks + Inserted(change))
        case Some(row: TableRowNode) =>
          for
            _ <- ReviewEdits.reformat(scope, id, _ + RowInserted(change))
            _ <- all(row.children)(mark(scope, _, came, holder, change))
          yield ()
        case Some(_) if ReviewFlow.isTextBlock(scope.document, id) =>
          for
            _ <-
              if holder.contains(id) then done
              else
                ReviewEdits.reformat(
                  scope,
                  id,
                  ReviewProperties.withMarkOf(_, FormatSet.of(ParagraphInserted(change)))
                )
            _ <- all(scope.document.childrenOf(id))(mark(scope, _, came, holder, change))
          yield ()
        case Some(element: ElementNode)
            if !element.isInstanceOf[OpaqueElementNode] && !element.isInstanceOf[StoryNode] =>
          all(element.children)(mark(scope, _, came, holder, change))
        case Some(marked: MarkedNode) => ReviewEdits.remark(scope, marked.id, _ + Inserted(change))
        case Some(formatted: FormattedNode) if ReviewFlow.passedWhole(formatted) =>
          ReviewEdits.reformat(scope, id, _ + ParagraphInserted(change))
        case _ => done
