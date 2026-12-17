package ember.editor.review

import ember.editor.core.*
import ember.editor.table.{TableNode, TableRowNode}

import ReviewEdits.{Result, all, done}

/** Which changes a review command takes. */
enum ChangeTarget:

  /** Every change of the document. */
  case All

  /** The marks and properties of one change. */
  case One(changeId: String)

  /** The changes in a range: the characters in it, the blocks and rows it touches. */
  case Within(start: Point, end: Point)

/** Accepting and rejecting tracked changes (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL195).
  *
  * In three steps, each over the document from its end to its start: first the text, the inline
  * units and the rows (what is accepted as deleted or rejected as inserted goes, the other marks
  * fall away, rejected formatting comes back), then the blocks' formatting, last the end marks
  * (accepting a deleted one or rejecting an inserted one joins the block with the next, as
  * Backspace would). Threads whose text went go with it.
  */
private[review] object ChangeResolution:

  def resolve(
      scope: TransformScope,
      generator: NodeIdGenerator,
      accept: Boolean,
      target: ChangeTarget
  ): Result =
    val document = scope.document
    val anchors  = threadsIn(document)
    for
      _ <- content(scope, generator, accept, target)
      _ <- formats(scope, accept, target)
      _ <- ends(scope, accept, target)
      _ <- Comments.dropOrphans(scope, anchors)
    yield ()

  // -----------------------------------------------------------------------------------------
  // What a target takes
  // -----------------------------------------------------------------------------------------

  private def takes(target: ChangeTarget, change: Change): Boolean = target match
    case ChangeTarget.One(id) => change.id == id
    case _                    => true

  /** The nodes of the document in order, body first, then the head. */
  private def nodesInOrder(document: DocumentRead): Vector[NodeId] =
    (document.subtreeOf(document.rootId) ++ document.headId.iterator.flatMap(
      document.subtreeOf
    )).toVector

  /** Whether a node is in the range of the target, for the targets that have one. */
  private def touches(document: DocumentRead, target: ChangeTarget, node: NodeId): Boolean =
    target match
      case ChangeTarget.Within(start, end) =>
        (document.parentOf(node), document.indexOfChild(node)) match
          case (Some(parent), Some(index)) =>
            document.comparePoints(start, Point.childrenBefore(parent, index + 1)) <= 0 &&
            document.comparePoints(Point.childrenBefore(parent, index), end) <= 0
          case _ => false
      case _ => true

  // -----------------------------------------------------------------------------------------
  // Text, units and rows
  // -----------------------------------------------------------------------------------------

  private def content(
      scope: TransformScope,
      generator: NodeIdGenerator,
      accept: Boolean,
      target: ChangeTarget
  ): Result =
    val document = scope.document
    val types    = document.schema.markTypes
    target match
      case ChangeTarget.Within(start, end) =>
        // Only what lies in the range: the runs cut at its ends.
        val pieces = ReviewFlow.pieces(document, start, end)
        for
          _ <- all(pieces.reverse) {
            case Piece.Chars(run, from, to) =>
              resolveMarks(types, run.marks, accept, target) match
                case None if from == 0 && to == run.text.length => removeRun(scope, run)
                case None        => ReviewEdits.removeSlice(scope, run.id, from, to)
                case Some(marks) =>
                  ReviewEdits.markSlice(scope, generator, run.id, from, to, _ => marks)
            case Piece.Atom(node, _, _) => resolveUnit(scope, types, node, accept, target)
            case _                      => done
          }
          _ <- rowsAndBlocks(scope, accept, target)
        yield ()
      case _ =>
        val ids = nodesInOrder(document).reverse
        for
          _ <- all(ids) { id =>
            scope.document.node(id) match
              case Some(run: TextNode) =>
                resolveMarks(types, run.marks, accept, target) match
                  case None                              => scope.remove(id)
                  case Some(marks) if marks == run.marks => done
                  case Some(marks) => scope.replace(id, run.copy(marks = marks))
              case Some(atom: MarkedNode) => resolveUnit(scope, types, atom, accept, target)
              case _                      => done
          }
          _ <- rowsAndBlocks(scope, accept, target)
        yield ()

  /** Takes a whole run that goes. A run is not left empty with its change on it: the pane would
    * list a change without text, and the change bar stay (WL8). The only child of its block is
    * kept, empty and without the review's marks, for the block to have a run.
    */
  private def removeRun(scope: TransformScope, run: TextNode): Result =
    val alone = scope.document.parentOf(run.id).forall(scope.document.childrenOf(_).length == 1)
    if !alone then scope.remove(run.id)
    else
      scope.replace(
        run.id,
        run.copy(
          text = "",
          marks = ReviewMarks.changeIds.foldLeft(run.marks)(_ - _)
        )
      )

  /** The marks a run or unit keeps, or `None` where it goes. */
  private def resolveMarks(
      types: MarkTypes,
      marks: MarkSet,
      accept: Boolean,
      target: ChangeTarget
  ): Option[MarkSet] =
    val inserted    = ReviewMarks.inserted(marks).filter(mark => takes(target, mark.change))
    val deleted     = ReviewMarks.deleted(marks).filter(mark => takes(target, mark.change))
    val reformatted = ReviewMarks.reformatted(marks).filter(mark => takes(target, mark.change))
    if accept then
      if deleted.isDefined then None
      else
        Some(
          Vector(inserted.map(_.markId), reformatted.map(_.markId)).flatten
            .foldLeft(marks)(_ - _)
        )
    else if inserted.isDefined then None
    else
      val restored = reformatted match
        case Some(record) =>
          // The annotations stay: a comment, the other changes, a field's code.
          val annotations = MarkSet.from(
            marks.marks.filter(mark =>
              types.kindOf(mark.markId) == MarkKind.Annotation && mark.markId != Reformatted.markId
            )
          )
          MarkSet.from(record.previous.marks ++ annotations.marks)
        case None => marks
      Some(deleted.fold(restored)(mark => restored - mark.markId))

  private def resolveUnit(
      scope: TransformScope,
      types: MarkTypes,
      node: MarkedNode,
      accept: Boolean,
      target: ChangeTarget
  ): Result =
    resolveMarks(types, node.marks, accept, target) match
      case None        => scope.remove(node.id)
      case Some(marks) => ReviewEdits.remark(scope, node.id, _ => marks)

  /** Rows, and blocks inserted or deleted whole: those the flow passes as one, and those a
    * comparison flags with everything in them, a list or a quote (D-WL236).
    */
  private def rowsAndBlocks(scope: TransformScope, accept: Boolean, target: ChangeTarget): Result =
    val document = scope.document
    val tables   = scala.collection.mutable.Set.empty[NodeId]
    val ids      = nodesInOrder(document).reverse.filter(id =>
      document.node(id).exists {
        case _: TableRowNode                                       => true
        case node: FormattedNode if ReviewFlow.passedWhole(node)   => true
        case node: FormattedNode if !node.isInstanceOf[MarkedNode] =>
          !ReviewFlow.isTextBlock(document, id) && ReviewProperties.markIds
            .exists(node.format.contains)
        case _ => false
      }
    )
    for
      _ <- all(ids) { id =>
        val format       = ReviewFlow.formatOf(scope.document, id)
        val isRow        = scope.document.node(id).exists(_.isInstanceOf[TableRowNode])
        val (gone, kept) =
          if isRow then
            (
              ReviewProperties.rowInserted(format).map(_.change),
              ReviewProperties.rowDeleted(format).map(_.change)
            )
          else
            (
              ReviewProperties.paragraphInserted(format).map(_.change),
              ReviewProperties.paragraphDeleted(format).map(_.change)
            )
        val insertedId = if isRow then RowInserted.propertyId else ParagraphInserted.propertyId
        val deletedId  = if isRow then RowDeleted.propertyId else ParagraphDeleted.propertyId
        val inserted   =
          gone.filter(takes(target, _)).filter(_ => touches(scope.document, target, id))
        val deleted = kept.filter(takes(target, _)).filter(_ => touches(scope.document, target, id))
        val removes = if accept then deleted.isDefined else inserted.isDefined
        if removes then
          scope.document.parentOf(id).foreach(tables += _)
          scope.remove(id)
        else
          val drop = if accept then inserted.map(_ => insertedId) else deleted.map(_ => deletedId)
          drop.fold(done)(property => ReviewEdits.reformat(scope, id, _ - property))
      }
      // A table that lost its last row goes.
      _ <- all(tables.toVector) { table =>
        scope.document.node(table) match
          case Some(node: TableNode) if node.children.isEmpty => scope.remove(table)
          case _                                              => done
      }
    yield ()

  // -----------------------------------------------------------------------------------------
  // Formatting of blocks
  // -----------------------------------------------------------------------------------------

  private def formats(scope: TransformScope, accept: Boolean, target: ChangeTarget): Result =
    val document = scope.document
    val ids      = nodesInOrder(document).filter(id =>
      document.node(id).exists {
        case formatted: FormattedNode =>
          ReviewProperties
            .formatChanged(formatted.format)
            .exists(record => takes(target, record.change)) && touches(document, target, id)
        case _ => false
      }
    )
    all(ids) { id =>
      scope.document.node(id) match
        case Some(formatted: FormattedNode) =>
          ReviewProperties.formatChanged(formatted.format) match
            case None              => done
            case Some(_) if accept => ReviewEdits.reformat(scope, id, _ - FormatChanged.propertyId)
            case Some(record)      =>
              val kept   = ReviewProperties.only(formatted.format) - FormatChanged.propertyId
              val format = kept.properties.foldLeft(record.previous)(_ + _)
              record.kind.flatMap(TextBlockKind.rebuild(formatted, _, format)) match
                case Some(rebuilt) => scope.replace(id, rebuilt)
                case None          => scope.replace(id, formatted.withFormat(format))
        case _ => done
    }

  // -----------------------------------------------------------------------------------------
  // End marks
  // -----------------------------------------------------------------------------------------

  private def ends(scope: TransformScope, accept: Boolean, target: ChangeTarget): Result =
    val document = scope.document
    val blocks   = nodesInOrder(document).reverse.filter(id =>
      ReviewFlow.isTextBlock(document, id) &&
        ReviewProperties.markIds.exists(ReviewFlow.formatOf(document, id).contains) &&
        touches(document, target, id)
    )
    all(blocks) { block =>
      val format   = ReviewFlow.formatOf(scope.document, block)
      val inserted = ReviewProperties.paragraphInserted(format).filter(f => takes(target, f.change))
      val deleted  = ReviewProperties.paragraphDeleted(format).filter(f => takes(target, f.change))
      val joins    = if accept then deleted.isDefined else inserted.isDefined
      val dropped  =
        inserted.map(_ => ParagraphInserted.propertyId).toVector ++
          deleted.map(_ => ParagraphDeleted.propertyId).toVector
      for
        _ <- ReviewEdits.reformat(scope, block, format => dropped.foldLeft(format)(_ - _))
        _ <-
          if !joins then done
          else if stands(scope.document, block) then scope.remove(block)
          else
            ReviewFlow
              .following(scope.document, block)
              .fold(done)(ReviewEdits.join(scope, block, _))
      yield ()
    }

  /** Whether a block whose mark goes is taken away instead of joined: it is empty, and the next
    * text block is not beside it, as at the end of a cell or before a table (D-WL236). Joining
    * would take the next text block's text out of its table or list, or keep an empty paragraph.
    * The only block of its container stays.
    */
  private def stands(document: DocumentRead, block: NodeId): Boolean =
    val empty = document
      .childrenOf(block)
      .forall(child =>
        document.node(child).exists {
          case run: TextNode => run.text.isEmpty
          case _             => false
        }
      )
    def beside = (document.parentOf(block), document.indexOfChild(block)) match
      case (Some(parent), Some(index)) =>
        document.childrenOf(parent).lift(index + 1).exists(ReviewFlow.isTextBlock(document, _))
      case _ => true
    def alone = document.parentOf(block).forall(document.childrenOf(_).length == 1)
    empty && !beside && !alone

  /** The thread ids anchored in a document. */
  def threadsIn(document: DocumentRead): Set[NodeId] =
    document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .flatMap {
        case marked: MarkedNode => ReviewMarks.comments(marked.marks)
        case _                  => Set.empty
      }
      .toSet
