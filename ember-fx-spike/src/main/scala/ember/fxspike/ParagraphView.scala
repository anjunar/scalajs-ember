package ember.fxspike

import ember.editor.core.*
import ember.editor.richtext.StandardMarks
import javafx.geometry.Point2D
import javafx.scene.shape.{ClosePath, LineTo, MoveTo, PathElement}
import javafx.scene.text.{Font, FontPosture, FontWeight, Text, TextFlow, TextLineInfo}

import scala.jdk.CollectionConverters.*

/** One paragraph: a `TextFlow` with one `Text` per text run.
  *
  * The flow has no padding and no border. JavaFX 25 deprecates `caretShape`, `rangeShape` and
  * `hitTest`, which are off by such an inset (JDK-8341438), for `getCaretShape`, `getRangeShape`
  * and `getHitInfo`, which honour it; the spike uses the new ones and still keeps the flow bare.
  * The spacing between paragraphs is the `VBox`'s.
  *
  * A flow index is a UTF-16 offset into the paragraph's text, the runs one after another. Only text
  * runs count; the generated document has nothing else in a paragraph.
  */
final class ParagraphView(val id: NodeId):

  val flow: TextFlow = new TextFlow()

  private var runs: Vector[ParagraphView.Run] = Vector.empty
  private var rendered: Vector[EditorNode]    = Vector.empty
  private var text: String                    = ""
  private var shown: Int                      = 0

  /** The paragraph's text as the model has it, without a composition. */
  def plainText: String = text

  def length: Int = text.length

  /** Renders the paragraph again if the document holds other node instances than the last render
    * did, or if a composition is shown in it. The document shares unchanged nodes, so this is a
    * reference comparison per run.
    */
  def sync(document: DocumentRead, composition: Option[(Int, String)]): Boolean =
    val children = document.childrenOf(id).flatMap(document.node)
    val current  = document.node(id).toVector ++ children
    val same     = current.length == rendered.length &&
      current.indices.forall(i => current(i) eq rendered(i))
    if same && composition.isEmpty then false
    else
      render(children, composition)
      // A composition is not in the document: the next sync has to render without it.
      rendered = if composition.isEmpty then current else Vector.empty
      true

  private def render(children: Vector[EditorNode], composition: Option[(Int, String)]): Unit =
    val pieces = Vector.newBuilder[Pieces.Piece]
    val spans  = Vector.newBuilder[ParagraphView.Run]
    val all    = new StringBuilder
    children.foreach {
      case run: TextNode =>
        spans += ParagraphView.Run(run.id, all.length, run.text.length)
        pieces += Pieces.Piece(run.text, run.marks, composing = false)
        all.append(run.text)
      case _ => ()
    }
    runs = spans.result()
    text = all.result()

    val withComposition = composition match
      case Some((at, composed)) if composed.nonEmpty => Pieces.insert(pieces.result(), at, composed)
      case _                                         => pieces.result()
    shown = withComposition.map(_.text.length).sum

    val nodes = withComposition.filter(_.text.nonEmpty).map(ParagraphView.styled)
    flow.getChildren.setAll((if nodes.isEmpty then Vector(ParagraphView.empty()) else nodes)*)

  /** Where a model point is in this paragraph, if it is in it. */
  def indexOf(point: Point): Option[Int] = point match
    case Point.Text(node, offset, _) =>
      runs.find(_.node == node).map(run => run.start + math.max(0, math.min(offset, run.length)))
    case Point.Children(parent, childOffset, _) if parent == id =>
      Some(runs.take(childOffset).map(_.length).sum)
    case _ => None

  /** The model point at a flow index: the end of the earlier run where two runs meet, so typing
    * continues the run the caret came from.
    */
  def pointAt(index: Int): Point =
    if runs.isEmpty then Point.Children(id, 0, Affinity.Before)
    else
      val clamped = math.max(0, math.min(index, length))
      val run     = runs.find(run => clamped <= run.start + run.length).getOrElse(runs.last)
      Point.textBefore(run.node, clamped - run.start)

  /** The insertion index nearest to a point in the flow's own coordinates, and whether it is the
    * end of a wrapped line: that index is also where the next line starts, and the caret belongs to
    * the line the point is on.
    */
  def hit(x: Double, y: Double): (Int, Boolean) =
    val index = math.max(0, math.min(flow.getHitInfo(new Point2D(x, y)).getInsertionIndex, shown))
    val line  = lines.find(line => y >= line.bounds.getMinY && y < line.bounds.getMaxY)
    (index, line.exists(line => index == line.end && index < shown))

  /** The visual lines, as JavaFX 25 reports them: start, end (exclusive) and bounds. */
  def lines: Vector[TextLineInfo] = flow.getLayoutInfo.getTextLines(false).asScala.toVector

  /** The visual line an index is on. With `atLineEnd`, the end of a wrapped line belongs to it. */
  def lineAt(index: Int, atLineEnd: Boolean): Int =
    val all = lines
    val at  = all.indexWhere(line =>
      index >= line.start && (index < line.end || (atLineEnd && index == line.end))
    )
    if at >= 0 then at else math.max(0, all.length - 1)

  /** The caret at a flow index, in the flow's coordinates. `atLineEnd` draws it after the character
    * before it, so that a caret moved to the end of a wrapped line stays on that line.
    */
  def caretShape(index: Int, atLineEnd: Boolean): Vector[PathElement] =
    if shown == 0 then
      val height = math.max(flow.getHeight, ParagraphView.lineHeight)
      Vector(new MoveTo(0, 0), new LineTo(0, height))
    else if atLineEnd && index > 0 then flow.getCaretShape(index - 1, false).toVector
    else if index < shown then flow.getCaretShape(index, true).toVector
    else flow.getCaretShape(shown - 1, false).toVector

  def rangeShape(start: Int, end: Int): Vector[PathElement] =
    if end <= start || shown == 0 then Vector.empty
    else flow.getRangeShape(start, math.min(end, shown), false).toVector

object ParagraphView:

  final case class Run(node: NodeId, start: Int, length: Int)

  val size: Double = 15.0

  private val family: String = Font.getDefault.getFamily

  private val regular    = Font.font(family, FontWeight.NORMAL, FontPosture.REGULAR, size)
  private val bold       = Font.font(family, FontWeight.BOLD, FontPosture.REGULAR, size)
  private val italic     = Font.font(family, FontWeight.NORMAL, FontPosture.ITALIC, size)
  private val boldItalic = Font.font(family, FontWeight.BOLD, FontPosture.ITALIC, size)
  private val mono       = Font.font("Consolas", size)

  /** The height of one line, for the caret in an empty paragraph. */
  lazy val lineHeight: Double =
    val probe = new Text("Xg")
    probe.setFont(regular)
    probe.getLayoutBounds.getHeight

  def styled(piece: Pieces.Piece): Text =
    val node   = new Text(piece.text)
    val marks  = piece.marks
    val strong = marks.contains(StandardMarks.Strong.markId)
    val em     = marks.contains(StandardMarks.Emphasis.markId)
    node.setFont(
      if marks.contains(StandardMarks.InlineCode.markId) then mono
      else if strong && em then boldItalic
      else if strong then bold
      else if em then italic
      else regular
    )
    if piece.composing || marks.contains(StandardMarks.Underline.markId) then
      node.setUnderline(true)
    if marks.contains(StandardMarks.Strike.markId) then node.setStrikethrough(true)
    node

  def empty(): Text =
    val node = new Text("")
    node.setFont(regular)
    node

  /** A path's elements moved by `(dx, dy)`. */
  def translate(elements: Vector[PathElement], dx: Double, dy: Double): Vector[PathElement] =
    elements.flatMap {
      case move: MoveTo => Some(new MoveTo(move.getX + dx, move.getY + dy))
      case line: LineTo => Some(new LineTo(line.getX + dx, line.getY + dy))
      case _: ClosePath => Some(new ClosePath())
      case _            => None
    }

  /** The bounding box of a caret path: `(x, top, bottom)`. */
  def caretBox(elements: Vector[PathElement]): (Double, Double, Double) =
    val points = elements.collect {
      case move: MoveTo => (move.getX, move.getY)
      case line: LineTo => (line.getX, line.getY)
    }
    if points.isEmpty then (0, 0, lineHeight)
    else (points.map(_._1).min, points.map(_._2).min, points.map(_._2).max)
