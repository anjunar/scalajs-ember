package ember.editor.review

import ember.editor.core.*

import ReviewEdits.{Result, done}

/** Finding changes: the one at the caret, the next and the previous one. */
private[review] object ReviewNavigation:

  /** What Accept and Reject take: the selection's range, or at a caret the change it stands in. */
  def target(scope: TransformScope): ChangeTarget =
    val document = scope.document
    scope.selection match
      case Some(range: RangeSelection) if !range.isCollapsed =>
        val (start, end) = range.ordered(document)
        ChangeTarget.Within(start, end)
      case Some(range: RangeSelection) =>
        changeAt(document, range.focus).fold(ChangeTarget.One(""))(ChangeTarget.One(_))
      case _ => ChangeTarget.One("")

  /** The change a caret stands in: of the piece after it, else of the one before it. */
  def changeAt(document: DocumentRead, caret: Point): Option[String] =
    ReviewFlow
      .after(document, caret)
      .take(1)
      .flatMap(changeOf(document, _))
      .nextOption()
      .orElse(
        ReviewFlow.before(document, caret).take(1).flatMap(changeOf(document, _)).nextOption()
      )

  /** The changes a piece records. */
  def changeOf(document: DocumentRead, piece: Piece): Vector[String] =
    piece match
      case Piece.Chars(run, _, _)  => marksChanges(run.marks)
      case Piece.Atom(node, _, _)  => marksChanges(node.marks)
      case Piece.End(block)        => formatChanges(ReviewFlow.formatOf(document, block))
      case Piece.Block(node, _, _) => formatChanges(ReviewFlow.formatOf(document, node.id))
      case Piece.Row(row, _, _)    => formatChanges(ReviewFlow.formatOf(document, row.id))

  private def marksChanges(marks: MarkSet): Vector[String] =
    (ReviewMarks.inserted(marks).map(_.change.id).toVector ++
      ReviewMarks.deleted(marks).map(_.change.id) ++
      ReviewMarks.reformatted(marks).map(_.change.id)).distinct

  private def formatChanges(format: FormatSet): Vector[String] =
    (ReviewProperties.paragraphInserted(format).map(_.change.id).toVector ++
      ReviewProperties.paragraphDeleted(format).map(_.change.id) ++
      ReviewProperties.formatChanged(format).map(_.change.id) ++
      ReviewProperties.rowInserted(format).map(_.change.id) ++
      ReviewProperties.rowDeleted(format).map(_.change.id)).distinct

  /** Selects the next change after the selection, or the one before it. */
  def go(scope: TransformScope, forward: Boolean): Result =
    val document = scope.document
    val caret    = scope.selection match
      case Some(range: RangeSelection) =>
        val (start, end) = range.ordered(document)
        if forward then end else start
      case _ => Point.childrenBefore(document.rootId, 0)
    val current = changeAt(document, caret).toSet
    val pieces  =
      if forward then ReviewFlow.after(document, caret) else ReviewFlow.before(document, caret)
    val rest = pieces.dropWhile(piece => changeOf(document, piece).forall(current))
    rest.nextOption() match
      case None        => done
      case Some(first) =>
        val change = changeOf(document, first)
          .filterNot(current)
          .headOption
          .orElse(changeOf(document, first).headOption)
        val stretch = first +: rest
          .takeWhile(piece => changeOf(document, piece).exists(change.contains))
          .toVector
        val ordered = if forward then stretch else stretch.reverse
        val start   = ReviewFlow.startOf(document, ordered.head)
        val end     = ReviewFlow.endOf(document, ordered.last)
        scope.select(RangeSelection(start, end))
