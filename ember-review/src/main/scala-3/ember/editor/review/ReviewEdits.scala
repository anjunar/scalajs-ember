package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.Isolation

/** The small edits the review is made of: marks on a stretch of a run, a block's format, a join of
  * two blocks as Backspace joins them.
  */
private[review] object ReviewEdits:

  type Result = Either[UpdateError, Unit]

  val done: Result = Right(())

  /** Runs the steps in order until one fails. */
  def all[A](items: Iterable[A])(step: A => Result): Result =
    items.foldLeft(done)((result, item) => result.flatMap(_ => step(item)))

  /** Rewrites the marks of the characters `from` until `to` of a run: the run is cut at both ends
    * first, the end before the start, so that the left part keeps the run's id.
    */
  def markSlice(
      scope: TransformScope,
      generator: NodeIdGenerator,
      run: NodeId,
      from: Int,
      to: Int,
      rewrite: MarkSet => MarkSet
  ): Result =
    scope.document.node(run) match
      case Some(text: TextNode) if from < to =>
        val wanted = rewrite(text.marks)
        if wanted == text.marks then done
        else
          val length = text.text.length
          for
            _ <-
              if to < length then scope.splitText(run, to, generator.nextFor(scope.document))
              else done
            middle = if from > 0 then Some(generator.nextFor(scope.document)) else None
            _ <- middle.fold(done)(id => scope.splitText(run, from, id))
            target = middle.getOrElse(run)
            _ <- scope.document.node(target) match
              case Some(piece: TextNode) => scope.replace(target, piece.copy(marks = wanted))
              case _                     => done
          yield ()
      case _ => done

  /** Removes the characters `from` until `to` of a run. */
  def removeSlice(scope: TransformScope, run: NodeId, from: Int, to: Int): Result =
    if from >= to then done else scope.spliceText(run, from, to - from, "")

  /** Rewrites the marks of an inline unit. */
  def remark(scope: TransformScope, node: NodeId, rewrite: MarkSet => MarkSet): Result =
    scope.document.node(node) match
      case Some(marked: MarkedNode) =>
        val wanted = rewrite(marked.marks)
        if wanted == marked.marks then done else scope.replace(node, marked.withMarks(wanted))
      case _ => done

  /** Rewrites the format of a block. */
  def reformat(scope: TransformScope, block: NodeId, rewrite: FormatSet => FormatSet): Result =
    scope.document.node(block) match
      case Some(formatted: FormattedNode) =>
        val wanted = rewrite(formatted.format)
        if wanted == formatted.format then done
        else scope.replace(block, formatted.withFormat(wanted))
      case _ => done

  /** Joins `next` into `block` as Backspace at the start of `next` would (D-WL195): the children of
    * `next` move behind those of `block`, which keeps its id and its format, and takes the
    * properties of `next`'s end mark, which now ends it; `next` goes, and so do the containers it
    * leaves empty, unless they isolate (a cell) or are structure (a row).
    */
  def join(scope: TransformScope, block: NodeId, next: NodeId): Result =
    val document = scope.document
    if block == next || !document.contains(block) || !document.contains(next) then done
    else
      val moving = document.childrenOf(next)
      val seam   = document.childrenOf(block).length
      val parent = document.parentOf(next)
      val marks  = ReviewFlow.formatOf(document, next)
      for
        _ <- all(moving.zipWithIndex)((child, index) => scope.move(child, block, seam + index))
        _ <- reformat(scope, block, ReviewProperties.withMarkOf(_, marks))
        _ <- scope.remove(next)
        _ <- prune(scope, parent)
      yield ()

  private def prune(scope: TransformScope, start: Option[NodeId]): Result =
    var parent: Option[NodeId] = start
    var result: Result         = done
    while parent.isDefined && parent.get != scope.document.rootId &&
      !scope.document.headId.contains(parent.get) &&
      !Isolation.isIsolating(scope.document, parent.get) &&
      !Isolation.isStructural(scope.document, parent.get) &&
      scope.document.childrenOf(parent.get).isEmpty && result.isRight
    do
      val id = parent.get
      parent = scope.document.parentOf(id)
      result = scope.remove(id)
    result

  /** Joins the runs that a removal left side by side with the same marks, in each of `parents`
    * (F-WL8-2). The run normalization of the rich text profile hangs on runs that changed; a run
    * taken from between two others changes neither, and the seam would stay until an undo restored
    * the state, normalized it, and found a document it never recorded -- again with every undo.
    */
  def closeSeams(scope: TransformScope, parents: Iterable[NodeId]): Result =
    all(parents.filter(scope.document.contains)) { parent =>
      var result: Result = done
      var index          = 0
      while result.isRight && index + 1 < scope.document.childrenOf(parent).length do
        val children = scope.document.childrenOf(parent)
        (scope.document.node(children(index)), scope.document.node(children(index + 1))) match
          case (Some(left: TextNode), Some(right: TextNode)) if left.marks == right.marks =>
            result = scope.mergeText(left.id, right.id)
          case _ => index += 1
      result
    }
