package ember.editor.review

import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.DefaultTemplate
import ember.editor.history.{History, HistoryCommands}
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.Assertions.fail

/** A session of the Word profile with the review, and the views the tests compare. */
private[review] object ReviewTesting:

  val alice: Author = Author("alice", "Alice Example", "AE")
  val bob: Author   = Author("bob", "Bob Example", "BE")

  /** Who edits: changed by a test to edit as another author. */
  final class Who(var current: Author) extends AuthorProvider

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  def profile(settings: ReviewSettings): DocumentProfile =
    new DocumentProfile(additions = Vector(Review.addition(settings)))

  final case class Opened(
      session: EditorSession,
      history: History,
      who: Who,
      untracked: scala.collection.mutable.Buffer[String]
  )

  def paragraph(name: String, text: String): Vector[EditorNode] =
    Vector(
      ParagraphNode(NodeId(name), Vector(NodeId(s"$name-t"))),
      TextNode(NodeId(s"$name-t"), text)
    )

  /** A 2 x 2 table `t` with cells `c<row><column>` holding paragraphs `q<row><column>`. */
  def table: Vector[EditorNode] =
    val cells = for row <- 0 to 1; column <- 0 to 1 yield (row, column)
    val rows  = (0 to 1).map(row =>
      TableRowNode(NodeId(s"r$row"), (0 to 1).map(column => NodeId(s"c$row$column")).toVector)
    )
    Vector(
      TableNode(
        NodeId("t"),
        rows.map(_.id).toVector,
        header = false,
        alignments = Vector(ColumnAlignment.Default, ColumnAlignment.Default)
      )
    ) ++ rows ++ cells.flatMap((row, column) =>
      TableCellNode(NodeId(s"c$row$column"), Vector(NodeId(s"q$row$column"))) +:
        paragraph(s"q$row$column", s"Zelle $row$column")
    )

  def open(
      texts: Vector[String],
      tracking: Boolean,
      policy: TrackingPolicy = TrackingPolicy.Strict,
      withTable: Boolean = false
  ): Opened =
    val who       = new Who(alice)
    val untracked = scala.collection.mutable.Buffer.empty[String]
    val settings  = ReviewSettings(
      authors = who,
      clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L)),
      policy = policy,
      untracked = name => untracked += name
    )
    val generator = NodeIdGenerator.sequential("g")
    val history   = new History()
    val resolved  = ExtensionResolver
      .resolve(
        profile(settings).extensions(generator) ++
          Vector(new ClipboardExtension(generator), history)
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val template = DefaultTemplate.nodes ++
      Option.when(tracking)(TrackChangesNode(TrackChangesNode.fixedId)).toVector
    val blocks = texts.zipWithIndex.flatMap((text, index) => paragraph(s"p$index", text)) ++
      (if withTable then table else Vector.empty)
    val children = texts.indices.map(index => NodeId(s"p$index")).toVector ++
      Option.when(withTable)(NodeId("t")).toVector
    val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, children) +: blocks) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    Opened(session, history, who, untracked)

  def select(session: EditorSession, selection: Selection): Unit =
    session.update(_.select(selection): Unit) match
      case Right(_)    => ()
      case Left(error) => fail(error.render)

  def caret(session: EditorSession, run: String, offset: Int): Unit =
    select(session, RangeSelection.caret(Point.textBefore(NodeId(run), offset)))

  def range(session: EditorSession, from: (String, Int), to: (String, Int)): Unit =
    select(
      session,
      RangeSelection(
        Point.textBefore(NodeId(from._1), from._2),
        Point.textBefore(NodeId(to._1), to._2)
      )
    )

  def exec[A](session: EditorSession, command: EditorCommand[A], payload: A): CommandResult =
    session.dispatch(command, payload) match
      case Right(outcome) => outcome.result
      case Left(error)    => fail(s"${command.name}: ${error.render}")

  def exec(session: EditorSession, command: EditorCommand[Unit]): CommandResult =
    exec(session, command, ())

  /** The command, which may be refused: whether it was. */
  def attempt[A](session: EditorSession, command: EditorCommand[A], payload: A): Boolean =
    session.dispatch(command, payload).isLeft

  /** Undoes every step; a history that does not run out fails the test instead of hanging it. */
  def undoAll(opened: Opened): Unit =
    var steps = 0
    while opened.history.canUndo do
      steps += 1
      if steps > 1000 then fail("Undo did not run out after 1,000 steps.")
      exec(opened.session, HistoryCommands.Undo)

  // -----------------------------------------------------------------------------------------
  // Views
  // -----------------------------------------------------------------------------------------

  /** The body without ids, the review's marks and properties: what two documents that read the same
    * have in common. Adjacent runs with the same marks are one.
    */
  def shape(document: DocumentRead): Vector[String] =
    def marks(set: MarkSet) =
      val left = ReviewMarks.withoutReview(set)
      if left.isEmpty then ""
      else left.marks.map(_.toString).toVector.sorted.mkString("{", ",", "}")
    def format(node: EditorNode) = node match
      case formatted: FormattedNode =>
        val left = ReviewProperties.without(formatted.format)
        if left.isEmpty then ""
        else left.properties.map(_.toString).toVector.sorted.mkString("[", ",", "]")
      case _ => ""
    def runsOf(block: NodeId): String =
      val pieces = document.childrenOf(block).flatMap(document.node).map {
        case run: TextNode => (run.text, marks(run.marks))
        case other         =>
          (
            s"<${other.getClass.getSimpleName}>",
            other match
              case marked: MarkedNode => marks(marked.marks)
              case _                  => ""
          )
      }
      pieces
        .foldLeft(Vector.empty[(String, String)]) {
          case (done :+ ((text, set)), (more, same)) if same == set => done :+ ((text + more, set))
          case (done, piece)                                        => done :+ piece
        }
        .filter(_._1.nonEmpty)
        .map((text, set) => text + set)
        .mkString("|")
    def walk(id: NodeId, depth: Int): Vector[String] =
      document.node(id).toVector.flatMap { node =>
        val name = node match
          case heading: HeadingNode => s"H${heading.level.level}"
          case _                    => node.getClass.getSimpleName.stripSuffix("Node")
        val line = ("  " * depth) + name + format(node)
        if ReviewFlow.isTextBlock(document, id) then Vector(s"$line: ${runsOf(id)}")
        else line +: document.childrenOf(id).flatMap(walk(_, depth + 1))
      }
    document.childrenOf(document.rootId).flatMap(walk(_, 0))

  /** A unit of text as the final view shows it: a character, an inline atom, a block's end. */
  final case class Spot(at: Point, char: Char)

  /** The text blocks of the body in order. */
  def textBlocks(document: DocumentRead): Vector[NodeId] =
    def walk(id: NodeId): Vector[NodeId] =
      if ReviewFlow.isTextBlock(document, id) then Vector(id)
      else document.childrenOf(id).flatMap(walk)
    document.childrenOf(document.rootId).flatMap(walk)

  /** The units of the final view (`accepted`) or of the original one, with where a caret before
    * each stands.
    */
  def units(document: DocumentRead, accepted: Boolean = true): Vector[Spot] =
    def shown(marks: MarkSet) =
      if accepted then ReviewMarks.inFinal(marks) else ReviewMarks.inOriginal(marks)
    def rowShown(block: NodeId) =
      document.ancestorsOf(block).flatMap(document.node).forall {
        case row: TableRowNode =>
          if accepted then ReviewProperties.rowDeleted(row.format).isEmpty
          else ReviewProperties.rowInserted(row.format).isEmpty
        case _ => true
      }
    textBlocks(document).filter(rowShown).flatMap { block =>
      val children = document.childrenOf(block).flatMap(document.node)
      val inside   = children.flatMap {
        case run: TextNode if shown(run.marks) =>
          run.text.indices.map(offset => Spot(Point.textBefore(run.id, offset), run.text(offset)))
        case marked: MarkedNode if shown(marked.marks) && !marked.isInstanceOf[TextNode] =>
          (document.parentOf(marked.id), document.indexOfChild(marked.id)) match
            case (Some(parent), Some(index)) =>
              Vector(Spot(Point.childrenBefore(parent, index), '\uFFFC'))
            case _ => Vector.empty
        case _ => Vector.empty
      }
      val format = ReviewFlow.formatOf(document, block)
      val ends   =
        if accepted then ReviewProperties.paragraphDeleted(format).isEmpty
        else ReviewProperties.paragraphInserted(format).isEmpty
      inside ++ Option.when(ends)(Spot(ReviewFlow.endOfText(document, block), '\n')).toVector
    }

  def text(document: DocumentRead, accepted: Boolean = true): String =
    units(document, accepted).map(_.char).mkString

  // -----------------------------------------------------------------------------------------
  // Changes in the document
  // -----------------------------------------------------------------------------------------

  def runs(document: DocumentRead): Vector[TextNode] =
    textBlocks(document).flatMap(document.childrenOf).flatMap(document.node).collect {
      case run: TextNode => run
    }

  def insertedText(document: DocumentRead): String =
    runs(document).filter(run => ReviewMarks.inserted(run.marks).isDefined).map(_.text).mkString

  def deletedText(document: DocumentRead): String =
    runs(document).filter(run => ReviewMarks.deleted(run.marks).isDefined).map(_.text).mkString

  def changeIds(document: DocumentRead): Set[String] =
    textBlocks(document).flatMap { block =>
      ReviewNavigation.changeOf(document, Piece.End(block))
    }.toSet ++ runs(document).flatMap(run =>
      ReviewNavigation.changeOf(document, Piece.Chars(run, 0, run.text.length))
    )

  /** The point at `offset` in the text of a block, counted over all its runs: at a seam, the end of
    * the earlier run.
    */
  def textPoint(document: DocumentRead, block: String, offset: Int): Point =
    var left = offset
    document
      .childrenOf(NodeId(block))
      .flatMap(document.node)
      .collect { case run: TextNode => run }
      .find { run =>
        if left <= run.text.length then true
        else
          left -= run.text.length
          false
      }
      .map(run => Point.textBefore(run.id, left))
      .getOrElse(fail(s"No offset $offset in `$block`."))

  /** A range over a block's text, counted over all its runs. */
  def inBlock(session: EditorSession, block: String, from: Int, to: Int): Unit =
    select(
      session,
      RangeSelection(
        textPoint(session.document, block, from),
        textPoint(session.document, block, to)
      )
    )

  /** A caret at the end of a block's text. */
  def atEnd(session: EditorSession, block: String): Unit =
    select(session, RangeSelection.caret(ReviewFlow.endOfText(session.document, NodeId(block))))

  /** A caret at the start of a block's text. */
  def atStart(session: EditorSession, block: String): Unit =
    select(session, RangeSelection.caret(ReviewFlow.startOfText(session.document, NodeId(block))))
