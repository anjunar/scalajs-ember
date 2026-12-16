package ember.editor.decoration

import ember.editor.core.*

/** The text of a block, read through the inline elements in it, with the runs it came from: what a
  * spell checker and a search read, and how their offsets find their way back to runs.
  *
  * An atom in the block, such as an inline picture, and an opaque element, such as a note, stand as
  * one `U+FFFC`; they belong to no run.
  *
  * @param runs
  *   each run with the offset in [[text]] it starts at, in order
  */
final case class BlockText(block: NodeId, text: String, runs: Vector[(NodeId, Int)]):

  /** The point a range that starts at `offset` starts at: in the run that holds the character
    * there. `None` at the end of the text, or where an atom stands.
    */
  def startAt(offset: Int): Option[Point.Text] =
    runs
      .find((run, start) => offset >= start && offset < start + lengthOf(run))
      .map((run, start) => Decoration.startPoint(run, offset - start))

  /** The point a range that ends at `offset` ends at: in the run that holds the character before
    * it.
    */
  def endAt(offset: Int): Option[Point.Text] =
    runs
      .find((run, start) => offset > start && offset <= start + lengthOf(run))
      .map((run, start) => Decoration.endPoint(run, offset - start))

  /** An inline decoration over `[start, end)` of the text, or `None` if an end has no run. */
  def decoration(start: Int, end: Int, style: DecorationStyle): Option[Decoration.Inline] =
    if start >= end then None
    else
      for
        from <- startAt(start)
        to   <- endAt(end)
      yield Decoration.Inline(from, to, style)

  /** The offset in [[text]] of a point in one of the block's runs. */
  def offsetOf(point: Point.Text): Option[Int] =
    runs
      .find(_._1 == point.node)
      .map((run, start) => start + math.min(point.utf16Offset, lengthOf(run)))

  private lazy val lengths: Map[NodeId, Int] =
    runs.indices.map { index =>
      val (run, start) = runs(index)
      val end          = if index + 1 < runs.length then runs(index + 1)._2 else text.length
      run -> (end - start)
    }.toMap

  private def lengthOf(run: NodeId): Int = lengths.getOrElse(run, 0)

object BlockText:

  /** The character an atom stands as. */
  val ObjectReplacement: Char = '\uFFFC'

  /** The text of `block`: its runs, through inline elements, and an atom or an opaque element, such
    * as a note, as one `U+FFFC`. Blocks below it, such as the paragraphs of a cell inside it, are
    * not read.
    */
  def of(document: DocumentRead, block: NodeId): BlockText =
    val text                    = new StringBuilder
    val runs                    = Vector.newBuilder[(NodeId, Int)]
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(run: TextNode) =>
        runs += run.id -> text.length
        text ++= run.text
      case Some(_: AtomNode | _: OpaqueElementNode) => text += ObjectReplacement
      case Some(inline: InlineElementNode)          => inline.children.foreach(visit)
      case _                                        => ()
    document.childrenOf(block).foreach(visit)
    BlockText(block, text.result(), runs.result())

  /** Whether `node` is a text block: an element, not an inline one and not opaque, that holds a run
    * or an inline element directly.
    */
  def isTextBlock(node: EditorNode, document: DocumentRead): Boolean = node match
    case _: InlineElementNode | _: OpaqueElementNode => false
    case element: ElementNode                        =>
      element.children.exists(id =>
        document.node(id).exists {
          case _: TextNode | _: InlineElementNode => true
          case _                                  => false
        }
      )
    case _ => false
