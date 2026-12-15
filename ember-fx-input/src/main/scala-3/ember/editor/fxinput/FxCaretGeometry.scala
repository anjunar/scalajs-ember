package ember.editor.fxinput

import ember.editor.core.NodeId
import ember.editor.fx.*
import ember.editor.inputsupport.*

/** The caret geometry of a [[FxDocumentView]]: its text blocks in document order, their text in
  * model indexes, and the visual lines of their `TextFlow`s. The x of a place is the content's,
  * which every block shares; a line's top and bottom are its flow's, as [[placeAt]] expects them
  * back.
  */
final class FxCaretGeometry(view: FxDocumentView) extends CaretGeometry:

  def neighbour(block: NodeId, forward: Boolean): Option[NodeId] =
    view
      .textBlockIndex(block)
      .flatMap(index => view.textBlocks.lift(index + (if forward then 1 else -1)))

  def edge(last: Boolean): Option[NodeId] =
    if last then view.textBlocks.lastOption else view.textBlocks.headOption

  def text(block: NodeId): String = view.textBlock(block).map(_.plainText).getOrElse("")

  def lines(block: NodeId): Vector[VisualLine] =
    view.textBlock(block).toVector.flatMap { shown =>
      shown.fragments.head.lines
        .map(line => VisualLine(line.start, line.end, line.top, line.bottom))
    }

  def caretX(place: CaretPlace): Double =
    FxPositionMap
      .caretBox(view.positions.caretShape(FxLocation(place.block, place.index), place.atLineEnd))
      .map(_._1)
      .getOrElse(0.0)

  def placeAt(block: NodeId, line: VisualLine, x: Double): CaretPlace =
    view.textBlock(block) match
      case Some(shown) =>
        val fragment     = shown.fragments.head
        val origin       = view.positions.origin(fragment)
        val (index, end) = fragment.hit(x - origin.getX, line.middle)
        CaretPlace(block, index, end)
      case None => CaretPlace(block, 0)
