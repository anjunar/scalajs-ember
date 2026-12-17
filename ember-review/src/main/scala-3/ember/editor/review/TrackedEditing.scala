package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.{Flow, Isolation, TypingMarks, TypingMarksValue, UnicodeTextBoundaries}

import ReviewEdits.{Result, all, done}

/** Editing with changes tracked (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL193): deleting marks instead of
  * removing, except what the same author inserted; inserting marks what is new; formatting records
  * what was there.
  */
private[review] final class TrackedEditing(
    authors: AuthorProvider,
    clock: ReviewClock,
    generator: NodeIdGenerator
):

  /** A new change by the current author. */
  def fresh(scope: TransformScope): Change =
    Change(generator.nextFor(scope.document).value, authors.current, clock.now())

  private def own(change: Change): Boolean = change.author.id == authors.current.id

  // -----------------------------------------------------------------------------------------
  // Deleting
  // -----------------------------------------------------------------------------------------

  /** Deletes the pieces with this change, the last first: marks them deleted, removes what the
    * current author inserted, flags the end marks and the rows. `Left` for a piece that cannot be
    * tracked.
    */
  def delete(scope: TransformScope, pieces: Vector[Piece], change: Change): Result =
    all(pieces.reverse)(deletePiece(scope, _, change))

  private def deletePiece(scope: TransformScope, piece: Piece, change: Change): Result =
    val mark = Deleted(change)
    piece match
      case Piece.Chars(run, from, to) =>
        if ReviewMarks.deleted(run.marks).isDefined then done
        else if ReviewMarks.inserted(run.marks).exists(inserted => own(inserted.change)) then
          ReviewEdits.removeSlice(scope, run.id, from, to)
        else ReviewEdits.markSlice(scope, generator, run.id, from, to, _ + mark)
      case Piece.Atom(node, _, _) =>
        if ReviewMarks.deleted(node.marks).isDefined then done
        else if ReviewMarks.inserted(node.marks).exists(inserted => own(inserted.change)) then
          scope.remove(node.id)
        else ReviewEdits.remark(scope, node.id, _ + mark)
      case Piece.End(block) =>
        val format = ReviewFlow.formatOf(scope.document, block)
        if ReviewProperties.paragraphDeleted(format).isDefined then done
        else if ReviewProperties.paragraphInserted(format).exists(flag => own(flag.change)) then
          ReviewFlow.following(scope.document, block).fold(done)(ReviewEdits.join(scope, block, _))
        else ReviewEdits.reformat(scope, block, _ + ParagraphDeleted(change))
      case Piece.Block(node, _, _) =>
        node match
          case formatted: FormattedNode =>
            if ReviewProperties.paragraphDeleted(formatted.format).isDefined then done
            else if ReviewProperties.paragraphInserted(formatted.format).exists(f => own(f.change))
            then scope.remove(node.id)
            else ReviewEdits.reformat(scope, node.id, _ + ParagraphDeleted(change))
          case _ => scope.reject(ReviewError.NotTracked(s"deleting `${node.id.value}`"))
      case Piece.Row(row, _, _) =>
        if ReviewProperties.rowDeleted(ReviewFlow.formatOf(scope.document, row.id)).isDefined
        then done
        else ReviewEdits.reformat(scope, row.id, _ + RowDeleted(change))

  /** Deletes a range with changes tracked and puts the caret at `caretAt`'s end of it. */
  def deleteRange(
      scope: TransformScope,
      start: Point,
      end: Point,
      caretAtEnd: Boolean
  ): Result =
    val document = scope.document
    val pieces   = ReviewFlow.pieces(document, start, end)
    val change   = deletionChange(scope, start, end)
    val target   = scope.track(if caretAtEnd then end else start)
    for
      _ <- delete(scope, pieces, change)
      _ <- scope.select(RangeSelection.caret(target.current.point))
    yield ()

  /** The change a deletion joins: that of the same author's deletion right before or after it, so
    * that holding Backspace makes one change and not one per character.
    */
  private def deletionChange(scope: TransformScope, start: Point, end: Point): Change =
    val document                          = scope.document
    def adjacent(pieces: Iterator[Piece]) =
      pieces
        .nextOption()
        .flatMap(ReviewFlow.marksOf)
        .flatMap(ReviewMarks.deleted)
        .map(_.change)
        .filter(own)
    adjacent(ReviewFlow.before(document, start))
      .orElse(adjacent(ReviewFlow.after(document, end)))
      .getOrElse(fresh(scope))

  /** Backspace or Delete at a caret: the nearest piece that is not deleted yet, in the caret's
    * isolated region, is deleted, and the caret goes past it.
    */
  def deleteAtCaret(scope: TransformScope, caret: Point, backward: Boolean): Result =
    val document = scope.document
    val pieces   =
      if backward then ReviewFlow.before(document, caret) else ReviewFlow.after(document, caret)
    val region = Isolation.of(document, caret.owner)
    var found  = Option.empty[Piece]
    var barred = false
    while found.isEmpty && !barred && pieces.hasNext do
      val piece = pieces.next()
      val owner = pieceNode(piece)
      if Isolation.of(document, owner) != region then barred = true
      else
        piece match
          case Piece.Chars(run, from, to) =>
            if ReviewMarks.deleted(run.marks).isEmpty then
              found =
                if backward then
                  UnicodeTextBoundaries
                    .previousGraphemeBoundary(run.text, to)
                    .map(start => Piece.Chars(run, math.max(start, from), to))
                else
                  UnicodeTextBoundaries
                    .nextGraphemeBoundary(run.text, from)
                    .map(stop => Piece.Chars(run, from, math.min(stop, to)))
          case Piece.Atom(node, _, _) =>
            if ReviewMarks.deleted(node.marks).isEmpty then found = Some(piece)
          case Piece.End(block) =>
            if ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(document, block)).isEmpty
            then found = Some(piece)
          case Piece.Block(node, _, _) =>
            if ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(document, node.id)).isEmpty
            then found = Some(piece)
          case Piece.Row(_, _, _) => ()
    found match
      case None        => done
      case Some(piece) =>
        val target =
          scope.track(
            if backward then ReviewFlow.startOf(document, piece)
            else ReviewFlow.endOf(document, piece)
          )
        val change = deletionChange(
          scope,
          ReviewFlow.startOf(document, piece),
          ReviewFlow.endOf(document, piece)
        )
        for
          _ <- delete(scope, Vector(piece), change)
          _ <- scope.select(RangeSelection.caret(target.current.point))
        yield ()

  private def pieceNode(piece: Piece): NodeId = piece match
    case Piece.Chars(run, _, _)  => run.id
    case Piece.Atom(node, _, _)  => node.id
    case Piece.End(block)        => block
    case Piece.Block(node, _, _) => node.id
    case Piece.Row(row, _, _)    => row.id

  /** Deletes selected nodes: inline units are marked, tables lose their rows to the review. */
  def deleteNodes(scope: TransformScope, nodes: Vector[NodeId]): Result =
    val document = scope.document
    val change   = fresh(scope)
    val pieces   = nodes.flatMap { id =>
      (document.node(id), document.parentOf(id), document.indexOfChild(id)) match
        case (Some(text: TextNode), _, _) => Vector(Piece.Chars(text, 0, text.text.length))
        case (Some(atom: MarkedNode), Some(parent), Some(index)) =>
          Vector(Piece.Atom(atom, parent, index))
        case (Some(_), Some(_), Some(_)) =>
          ReviewFlow.all(document, id).collect { case row: Piece.Row =>
            row
          } match
            case rows if rows.nonEmpty => rows
            case _                     =>
              Vector(
                Piece.Block(
                  document.node(id).get,
                  document.parentOf(id).get,
                  document.indexOfChild(id).get
                )
              )
        case _ => Vector.empty
    }
    delete(scope, pieces, change)

  // -----------------------------------------------------------------------------------------
  // Inserting
  // -----------------------------------------------------------------------------------------

  /** The marks typed text gets at `caret`: those of the run, or the explicit choice, without the
    * tracked changes'; a comment's only inside its stretch; and, with tracking on, an insertion by
    * the current author, of the change typed right before if there is one.
    */
  def typingMarks(scope: TransformScope, at: Point, caret: Point, tracking: Boolean): MarkSet =
    val document = scope.document
    val base     = TypingMarks.marksFor(scope.field(TypingMarks), document, Some(at))
    val inside   = at match
      case Point.Text(run, offset, _) =>
        document
          .node(run)
          .collect { case text: TextNode =>
            offset > 0 && offset < text.text.length
          }
          .getOrElse(false)
      case _ => false
    val explicit = scope.field(TypingMarks) match
      case TypingMarksValue.Explicit(_, _) => true
      case TypingMarksValue.Inherit        => false
    val cleaned =
      val without = ReviewMarks.withoutChanges(base)
      if inside || explicit then without else without - CommentRefs.markId
    if !tracking then cleaned
    else cleaned + Inserted(insertionChange(scope, caret))

  /** The change an insertion at `caret` joins: the same author's insertion right before it. */
  def insertionChange(scope: TransformScope, caret: Point): Change =
    val document = scope.document
    val atCaret  = caret match
      case Point.Text(run, offset, _) if offset > 0 =>
        document.node(run).collect { case text: TextNode => text.marks }
      case _ => None
    atCaret
      .orElse(ReviewFlow.before(document, caret).nextOption().flatMap(ReviewFlow.marksOf))
      .flatMap(ReviewMarks.inserted)
      .map(_.change)
      .filter(own)
      .getOrElse(fresh(scope))

  /** Marks everything between two points as inserted by `change`: runs and inline units, the end
    * marks of the blocks, blocks passed as one, rows.
    */
  def markInserted(scope: TransformScope, from: Point, to: Point, change: Change): Result =
    val document = scope.document
    val mark     = Inserted(change)
    all(ReviewFlow.pieces(document, from, to).reverse) {
      case Piece.Chars(run, start, end) =>
        if ReviewMarks.inserted(run.marks).isDefined then done
        else ReviewEdits.markSlice(scope, generator, run.id, start, end, _ + mark)
      case Piece.Atom(node, _, _) =>
        if ReviewMarks.inserted(node.marks).isDefined then done
        else ReviewEdits.remark(scope, node.id, _ + mark)
      case Piece.End(block) =>
        // A new end mark is inserted and nothing else: the flags the block copied from the one it
        // was split from belong to that one's mark.
        ReviewEdits.reformat(
          scope,
          block,
          ReviewProperties.withMarkOf(_, FormatSet.of(ParagraphInserted(change)))
        )
      case Piece.Block(node, _, _) =>
        node match
          case _: FormattedNode =>
            ReviewEdits.reformat(scope, node.id, _ + ParagraphInserted(change))
          case _ => done
      case Piece.Row(row, _, _) => ReviewEdits.reformat(scope, row.id, _ + RowInserted(change))
    }

  /** Marks as inserted by `change` what an edit brought into the story of `caret`: the stretch of
    * the final view between what it kept at its start and at its end, `before` and now. A command
    * that builds its content from nodes of its own and merges them with the runs around it, as a
    * paste does, cannot be followed by points; the final view can (WL8).
    */
  def markBrought(
      scope: TransformScope,
      before: DocumentRead,
      caret: Point,
      change: Change
  ): Result =
    val story = Flow.storyOfPoint(before, caret)
    val after = scope.document
    if !after.contains(story) then done
    else
      val was    = finalUnits(before, story)
      val is     = finalUnits(after, story)
      val limit  = math.min(was.length, is.length)
      var prefix = 0
      while prefix < limit && was(prefix)._2 == is(prefix)._2 do prefix += 1
      var suffix = 0
      while suffix < limit - prefix &&
        was(was.length - 1 - suffix)._2 == is(is.length - 1 - suffix)._2
      do suffix += 1
      val stop = is.length - suffix
      if stop <= prefix then done
      else
        val from = is(prefix)._1
        val to   = is
          .lift(stop)
          .map(_._1)
          .getOrElse(Point.childrenBefore(story, after.childrenOf(story).length))
        markInserted(scope, from, to, change)

  /** The units of a story as its final view shows them, each with the point before it and what it
    * is: a character with its marks, an inline unit, a block's end, a block passed whole.
    */
  private def finalUnits(document: DocumentRead, story: NodeId): Vector[(Point, Any)] =
    ReviewFlow.all(document, story).flatMap {
      case Piece.Chars(run, from, to) if ReviewMarks.inFinal(run.marks) =>
        val marks = ReviewMarks.withoutReview(run.marks)
        (from until to).map(offset => (Point.textBefore(run.id, offset), (run.text(offset), marks)))
      case piece @ Piece.Atom(node, _, _) if ReviewMarks.inFinal(node.marks) =>
        Vector((ReviewFlow.startOf(document, piece), OriginalView.blank(document, node)))
      case piece @ Piece.End(block)
          if ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(document, block)).isEmpty =>
        Vector((ReviewFlow.startOf(document, piece), '\n'))
      case piece @ Piece.Block(node, _, _)
          if ReviewProperties.paragraphDeleted(ReviewFlow.formatOf(document, node.id)).isEmpty =>
        Vector((ReviewFlow.startOf(document, piece), OriginalView.blank(document, node)))
      case _ => Vector.empty
    }

  // -----------------------------------------------------------------------------------------
  // Formatting
  // -----------------------------------------------------------------------------------------

  /** Records what an edit changed in the formatting of what was there before it (`before`): for
    * each block that kept its id, its previous properties and kind; for each character that kept
    * its place in its block, its previous marks. Once: what was recorded first stays. A change back
    * to what was there takes the record away.
    */
  def recordFormats(scope: TransformScope, before: Document, change: => Change): Result =
    val after     = scope.document
    val changed   = scope.changes.changedNodes.filter(id => !before.node(id).eq(after.node(id)))
    lazy val made = change
    val blocks    = changed.toVector.filter(id => before.contains(id) && after.contains(id))
    for
      _ <- all(blocks)(recordBlock(scope, before, _, made))
      _ <- all(textBlocksOf(before, after, changed))(recordText(scope, before, _, made))
    yield ()

  private def recordBlock(
      scope: TransformScope,
      before: Document,
      block: NodeId,
      change: => Change
  ): Result =
    (before.node(block), scope.document.node(block)) match
      case (Some(old: FormattedNode), Some(now: FormattedNode)) =>
        val oldKind       = TextBlockKind.of(old)
        val nowKind       = TextBlockKind.of(now)
        val sameType      = old.getClass == now.getClass || (oldKind.isDefined && nowKind.isDefined)
        val formatChanged =
          ReviewProperties.without(old.format) != ReviewProperties.without(now.format)
        if !sameType || (!formatChanged && oldKind == nowKind) then done
        else
          val recorded = ReviewProperties.formatChanged(old.format)
          val previous = recorded.map(_.previous).getOrElse(ReviewProperties.without(old.format))
          val kind     =
            recorded.flatMap(_.kind).orElse(Option.when(oldKind != nowKind)(oldKind).flatten)
          val back = previous == ReviewProperties.without(now.format) &&
            kind.forall(nowKind.contains)
          ReviewEdits.reformat(
            scope,
            block,
            format =>
              if back then format - FormatChanged.propertyId
              else
                format + FormatChanged(
                  recorded.map(_.change).getOrElse(change),
                  previous,
                  kind
                )
          )
      case _ => done

  /** The text blocks whose inline content an edit touched, present before and after it. */
  private def textBlocksOf(
      before: Document,
      after: Document,
      changed: Set[NodeId]
  ): Vector[NodeId] =
    changed.toVector
      .flatMap(id => Vector(id) ++ after.parentOf(id).toVector ++ before.parentOf(id).toVector)
      .distinct
      .filter(id => before.contains(id) && after.contains(id) && ReviewFlow.isTextBlock(after, id))

  /** One character or unit of a block with its marks: `None` for a unit's character, which keeps
    * its node.
    */
  private final case class Cell(char: Char, unit: Option[NodeId], marks: MarkSet)

  private def cells(document: DocumentRead, block: NodeId): Vector[Cell] =
    document.childrenOf(block).flatMap(document.node).flatMap {
      case run: TextNode    => run.text.map(char => Cell(char, None, run.marks))
      case atom: MarkedNode => Vector(Cell('￼', Some(atom.id), atom.marks))
      case _                => Vector.empty
    }

  private def recordText(
      scope: TransformScope,
      before: Document,
      block: NodeId,
      change: => Change
  ): Result =
    val types = scope.document.schema.markTypes
    val old   = cells(before, block)
    val now   = cells(scope.document, block)
    val same  = old.length == now.length &&
      old.lazyZip(now).forall((a, b) => a.char == b.char && a.unit == b.unit)
    if !same then done
    else
      lazy val made = change
      // What each character is to carry, in the order of the block.
      val wanted = old.lazyZip(now).map { (was, is) =>
        val previous = ReviewMarks.formatting(types, was.marks)
        val current  = ReviewMarks.formatting(types, is.marks)
        if previous == current then is.marks
        else if ReviewMarks.inserted(is.marks).exists(inserted => own(inserted.change)) then
          is.marks
        else
          val recorded = ReviewMarks.reformatted(was.marks)
          val first    = recorded.map(_.previous).getOrElse(previous)
          if first == current then is.marks - Reformatted.markId
          else is.marks + Reformatted(recorded.map(_.change).getOrElse(made), first)
      }
      if wanted.lazyZip(now).forall((target, cell) => target == cell.marks) then done
      else applyMarks(scope, block, wanted.toVector)

  /** Gives each character of a block the marks of `wanted`, splitting runs where they change. */
  private def applyMarks(scope: TransformScope, block: NodeId, wanted: Vector[MarkSet]): Result =
    val document = scope.document
    // (node, offset in the block, length)
    val pieces =
      document.childrenOf(block).flatMap(document.node).scanLeft((Option.empty[EditorNode], 0)) {
        case ((_, offset), node) =>
          val length = node match
            case run: TextNode => run.text.length
            case _: MarkedNode => 1
            case _             => 0
          (Some(node), offset + length)
      }
    val starts =
      pieces.zip(pieces.drop(1)).map { case ((_, start), (node, _)) => (node.get, start) }
    all(starts.reverse) {
      case (run: TextNode, start) =>
        val targets = wanted.slice(start, start + run.text.length)
        // Stretches of equal marks, the last first.
        val stretches = targets.indices
          .foldLeft(Vector.empty[(Int, Int, MarkSet)]) { (acc, index) =>
            acc.lastOption match
              case Some((from, to, marks)) if marks == targets(index) =>
                acc.init :+ (from, to + 1, marks)
              case _ => acc :+ (index, index + 1, targets(index))
          }
        all(stretches.reverse) { (from, to, marks) =>
          ReviewEdits.markSlice(scope, generator, run.id, from, to, _ => marks)
        }
      case (atom: MarkedNode, start) =>
        wanted.lift(start).fold(done)(marks => ReviewEdits.remark(scope, atom.id, _ => marks))
      case _ => done
    }

/** What the review refuses. */
enum ReviewError extends EditorError:

  /** An edit that cannot be tracked, made with tracking on and the strict policy. */
  case NotTracked(what: String)

  /** A document without a head cannot say that it tracks changes. */
  case NoHead

  def message: String = this match
    case NotTracked(what) =>
      s"Not tracked: $what. Switch tracking off to make this edit, or undo it."
    case NoHead => "The document has no head to keep the review in."
