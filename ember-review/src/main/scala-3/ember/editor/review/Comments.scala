package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.{Flow, ParagraphNode}

import ReviewEdits.{Result, all, done}

/** Comments (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL197): threads in the head, their range a
  * [[CommentRefs]] mark on the text they discuss.
  */
private[review] object Comments:

  /** The comments' part of the head, made where there is none. */
  private def part(scope: TransformScope): Either[UpdateError, NodeId] =
    val document = scope.document
    if document.contains(CommentsNode.fixedId) then Right(CommentsNode.fixedId)
    else
      document.headId match
        case None       => scope.reject(ReviewError.NoHead).map(_ => CommentsNode.fixedId)
        case Some(head) =>
          scope
            .insert(head, document.childrenOf(head).length, CommentsNode(CommentsNode.fixedId))
            .map(_ => CommentsNode.fixedId)

  /** A comment's node and the nodes of its text: one paragraph per line. */
  private def comment(
      generator: NodeIdGenerator,
      document: DocumentRead,
      author: Author,
      at: Option[Timestamp],
      text: String
  ): (CommentNode, Vector[EditorNode]) =
    val lines      = text.split("\n", -1).toVector
    val ids        = generator.nextBatch(1 + lines.length * 2, document.contains)
    val paragraphs = lines.zipWithIndex.flatMap { (line, index) =>
      val paragraph = ids(1 + index * 2)
      val run       = ids(2 + index * 2)
      Vector(ParagraphNode(paragraph, Vector(run)), TextNode(run, line))
    }
    val blocks = paragraphs.collect { case paragraph: ParagraphNode => paragraph.id }
    (CommentNode(ids(0), author, at, blocks), paragraphs)

  /** Starts a thread on the selection with a first comment. At a caret the thread takes the
    * character before it, or after it at the start of a block: a comment needs some text.
    */
  def add(
      scope: TransformScope,
      generator: NodeIdGenerator,
      author: Author,
      at: Option[Timestamp],
      text: String
  ): Result =
    val document = scope.document
    val range    = scope.selection match
      case Some(range: RangeSelection) if !range.isCollapsed => Some(range.ordered(document))
      case Some(range: RangeSelection)                       =>
        val caret = range.focus
        ReviewFlow
          .before(document, caret)
          .take(1)
          .collect { case piece @ (_: Piece.Chars | _: Piece.Atom) => piece }
          .nextOption()
          .orElse(
            ReviewFlow
              .after(document, caret)
              .take(1)
              .collect { case piece @ (_: Piece.Chars | _: Piece.Atom) =>
                piece
              }
              .nextOption()
          )
          .map {
            case Piece.Chars(run, from, to) if to - from > 1 =>
              val start = if document.comparePoints(Point.textBefore(run.id, to), caret) <= 0 then
                to - 1
              else from
              (Point.textBefore(run.id, start), Point.textBefore(run.id, start + 1))
            case piece => (ReviewFlow.startOf(document, piece), ReviewFlow.endOf(document, piece))
          }
      case _ => None
    range match
      case None             => done
      case Some((from, to)) =>
        val pieces = ReviewFlow.pieces(document, from, to).filter {
          case _: Piece.Chars | _: Piece.Atom => true
          case _                              => false
        }
        if pieces.isEmpty then done
        else
          for
            comments <- part(scope)
            thread         = generator.nextFor(scope.document)
            (first, nodes) = comment(generator, scope.document, author, at, text)
            _ <- scope.insert(
              comments,
              scope.document.childrenOf(comments).length,
              CommentThreadNode(thread, Vector(first.id)),
              first +: nodes
            )
            _ <- anchor(scope, generator, ReviewFlow.pieces(scope.document, from, to), thread)
          yield ()

  /** Adds `thread` to the comment marks of the pieces. */
  private def anchor(
      scope: TransformScope,
      generator: NodeIdGenerator,
      pieces: Vector[Piece],
      thread: NodeId
  ): Result =
    def add(marks: MarkSet) = marks + CommentRefs(ReviewMarks.comments(marks) + thread)
    all(pieces.reverse) {
      case Piece.Chars(run, from, to) =>
        ReviewEdits.markSlice(scope, generator, run.id, from, to, add)
      case Piece.Atom(node, _, _) => ReviewEdits.remark(scope, node.id, add)
      case _                      => done
    }

  /** A reply at the end of a thread. */
  def reply(
      scope: TransformScope,
      generator: NodeIdGenerator,
      author: Author,
      at: Option[Timestamp],
      thread: NodeId,
      text: String
  ): Result =
    scope.document.node(thread) match
      case Some(node: CommentThreadNode) =>
        val (made, nodes) = comment(generator, scope.document, author, at, text)
        scope.insert(thread, node.children.length, made, nodes)
      case _ => done

  /** Replaces a comment's text. */
  def edit(scope: TransformScope, generator: NodeIdGenerator, id: NodeId, text: String): Result =
    scope.document.node(id) match
      case Some(node: CommentNode) =>
        val (made, nodes) = comment(generator, scope.document, node.author, node.at, text)
        for
          _ <- all(node.children)(scope.remove)
          _ <- all(nodes.grouped(2).toVector.zipWithIndex) { (pair, index) =>
            scope.insert(id, index, pair(0), pair.drop(1))
          }
        yield ()
      case _ => done

  /** Marks a thread resolved or open again. */
  def resolve(scope: TransformScope, thread: NodeId, resolved: Boolean): Result =
    scope.document.node(thread) match
      case Some(node: CommentThreadNode) if node.resolved != resolved =>
        scope.replace(thread, node.copy(resolved = resolved))
      case _ => done

  /** Deletes a thread and its range. */
  def deleteThread(scope: TransformScope, thread: NodeId): Result =
    if !scope.document.contains(thread) then done
    else
      for
        _ <- unanchor(scope, Set(thread))
        _ <- scope.remove(thread)
      yield ()

  /** Deletes a comment; the first of a thread takes the thread with it. */
  def deleteComment(scope: TransformScope, id: NodeId): Result =
    val document = scope.document
    document.parentOf(id).flatMap(document.node) match
      case Some(thread: CommentThreadNode) =>
        if thread.children.headOption.contains(id) then deleteThread(scope, thread.id)
        else scope.remove(id)
      case _ => done

  /** Takes the threads out of every comment mark. */
  private def unanchor(scope: TransformScope, threads: Set[NodeId]): Result =
    val document = scope.document
    val marked   = document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .collect {
        case node: MarkedNode if ReviewMarks.comments(node.marks).exists(threads) => node.id
      }
      .toVector
    all(marked) { id =>
      ReviewEdits.remark(
        scope,
        id,
        marks =>
          val left = ReviewMarks.comments(marks) -- threads
          if left.isEmpty then marks - CommentRefs.markId else marks + CommentRefs(left)
      )
    }

  /** Removes the threads among `candidates` whose text is gone. */
  def dropOrphans(scope: TransformScope, candidates: Set[NodeId]): Result =
    if candidates.isEmpty then done
    else
      val anchored = ChangeResolution.threadsIn(scope.document)
      all((candidates -- anchored).toVector.filter(scope.document.contains))(scope.remove)

  /** The threads anchored on the nodes an edit removed or changed, for [[dropOrphans]]. */
  def touchedThreads(before: DocumentRead, changes: ChangeSet): Set[NodeId] =
    (changes.removed ++ changes.updated ++ changes.textSplices.keySet)
      .flatMap(before.node)
      .flatMap {
        case marked: MarkedNode => ReviewMarks.comments(marked.marks)
        case _                  => Set.empty
      }

  /** Whether `point` lies in a comment's text, which the review does not track. */
  def inComment(document: DocumentRead, point: Point): Boolean =
    document.node(Flow.storyOfPoint(document, point)).exists(_.isInstanceOf[CommentNode])
