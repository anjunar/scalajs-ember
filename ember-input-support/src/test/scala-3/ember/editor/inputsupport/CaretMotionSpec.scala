package ember.editor.inputsupport

import ember.editor.core.NodeId
import org.scalatest.funsuite.AnyFunSuite

/** A monospace layout: every character is 10 wide, every line 20 high, a block wraps after `width`
  * characters, and a `\n` ends a line.
  */
final class GridGeometry(blocks: Vector[(NodeId, String)], width: Int) extends CaretGeometry:

  private val order = blocks.map(_._1)
  private val texts = blocks.toMap

  def neighbour(block: NodeId, forward: Boolean): Option[NodeId] =
    order.lift(order.indexOf(block) + (if forward then 1 else -1))

  def edge(last: Boolean): Option[NodeId] = if last then order.lastOption else order.headOption

  def text(block: NodeId): String = texts(block)

  def lines(block: NodeId): Vector[VisualLine] =
    val text   = texts(block)
    val result = Vector.newBuilder[VisualLine]
    var start  = 0
    var top    = 0.0
    while start < text.length || (start == 0 && text.isEmpty) do
      val newline = text.indexOf('\n', start)
      val hard    = if newline >= 0 && newline < start + width then newline + 1 else -1
      val end     = if hard >= 0 then hard else math.min(start + width, text.length)
      result += VisualLine(start, end, top, top + 20)
      top += 20
      if end == start then start = text.length + 1 else start = end
    if text.nonEmpty && text.endsWith("\n") then
      result += VisualLine(text.length, text.length, top, top + 20)
    result.result()

  def caretX(place: CaretPlace): Double =
    val all  = lines(place.block)
    val line = all(CaretMotion.lineOf(all, place))
    (place.index - line.start) * 10.0

  def placeAt(block: NodeId, line: VisualLine, x: Double): CaretPlace =
    val text      = texts(block)
    val lastIndex =
      if line.end > line.start && line.end <= text.length && text.charAt(line.end - 1) == '\n' then
        line.end - 1
      else line.end
    val index = math.min(line.start + math.round(x / 10.0).toInt, lastIndex)
    CaretPlace(block, index, atLineEnd = index == line.end && line.end < text.length)

final class CaretMotionSpec extends AnyFunSuite:

  private val a = NodeId("a")
  private val b = NodeId("b")
  private val c = NodeId("c")

  private def move(
      geometry: CaretGeometry,
      from: CaretPlace,
      by: CaretMove,
      goal: Option[Double] = None
  ) =
    CaretMotion.move(geometry, from, by, goal)

  test("a character step crosses a grapheme cluster and a block edge") {
    val geometry = GridGeometry(Vector(a -> "éx", b -> "yz"), 40)
    assert(move(geometry, CaretPlace(a, 0), CaretMove.CharacterForward).place == CaretPlace(a, 2))
    assert(move(geometry, CaretPlace(a, 2), CaretMove.CharacterBackward).place == CaretPlace(a, 0))
    assert(move(geometry, CaretPlace(a, 3), CaretMove.CharacterForward).place == CaretPlace(b, 0))
    assert(move(geometry, CaretPlace(b, 0), CaretMove.CharacterBackward).place == CaretPlace(a, 3))
    assert(move(geometry, CaretPlace(a, 0), CaretMove.CharacterBackward).place == CaretPlace(a, 0))
  }

  test("a word step stops after the word and crosses a block edge") {
    val geometry = GridGeometry(Vector(a -> "one two", b -> "three"), 40)
    assert(move(geometry, CaretPlace(a, 0), CaretMove.WordForward).place == CaretPlace(a, 3))
    assert(move(geometry, CaretPlace(a, 3), CaretMove.WordForward).place == CaretPlace(a, 7))
    assert(move(geometry, CaretPlace(a, 7), CaretMove.WordForward).place == CaretPlace(b, 0))
    assert(move(geometry, CaretPlace(a, 7), CaretMove.WordBackward).place == CaretPlace(a, 4))
    assert(move(geometry, CaretPlace(b, 0), CaretMove.WordBackward).place == CaretPlace(a, 7))
  }

  test("down and up keep the column of the first vertical move") {
    // Lines: "abcdefgh" | "ij" | (block b) "klmnopqr"
    val geometry = GridGeometry(Vector(a -> "abcdefghij", b -> "klmnopqr"), 8)
    val first    = move(geometry, CaretPlace(a, 6), CaretMove.LineDown)
    assert(first.place == CaretPlace(a, 10))
    assert(first.goal.contains(60.0))
    val second = move(geometry, first.place, CaretMove.LineDown, first.goal)
    assert(second.place == CaretPlace(b, 6))
    val back = move(geometry, second.place, CaretMove.LineUp, second.goal)
    assert(back.place == CaretPlace(a, 10))
    val top = move(geometry, back.place, CaretMove.LineUp, back.goal)
    assert(top.place == CaretPlace(a, 6))
  }

  test("up on the first line goes to the start, down on the last to the end") {
    val geometry = GridGeometry(Vector(a -> "abc"), 40)
    assert(move(geometry, CaretPlace(a, 2), CaretMove.LineUp).place == CaretPlace(a, 0))
    assert(move(geometry, CaretPlace(a, 1), CaretMove.LineDown).place == CaretPlace(a, 3))
  }

  test("a place at a wrap belongs to the earlier line only with atLineEnd") {
    val geometry = GridGeometry(Vector(a -> "abcdefghij"), 4)
    val lines    = geometry.lines(a)
    assert(CaretMotion.lineOf(lines, CaretPlace(a, 4)) == 1)
    assert(CaretMotion.lineOf(lines, CaretPlace(a, 4, atLineEnd = true)) == 0)
  }

  test("Home and End stay on the visual line") {
    val geometry = GridGeometry(Vector(a -> "abcdefghij"), 4)
    assert(move(geometry, CaretPlace(a, 5), CaretMove.LineStart).place == CaretPlace(a, 4))
    assert(
      move(geometry, CaretPlace(a, 5), CaretMove.LineEnd).place == CaretPlace(
        a,
        8,
        atLineEnd = true
      )
    )
    assert(move(geometry, CaretPlace(a, 9), CaretMove.LineEnd).place == CaretPlace(a, 10))
    // From the end of a wrapped line, Home goes to that line's start, not the next one's.
    assert(
      move(geometry, CaretPlace(a, 4, atLineEnd = true), CaretMove.LineStart).place == CaretPlace(
        a,
        0
      )
    )
  }

  test("End stops before a hard line break") {
    val geometry = GridGeometry(Vector(a -> "ab\ncd"), 40)
    assert(move(geometry, CaretPlace(a, 0), CaretMove.LineEnd).place == CaretPlace(a, 2))
    assert(move(geometry, CaretPlace(a, 4), CaretMove.LineStart).place == CaretPlace(a, 3))
  }

  test("document edges, and the goal is forgotten by every other move") {
    val geometry = GridGeometry(Vector(a -> "abc", b -> "", c -> "xy"), 40)
    assert(move(geometry, CaretPlace(b, 0), CaretMove.DocumentStart).place == CaretPlace(a, 0))
    assert(move(geometry, CaretPlace(b, 0), CaretMove.DocumentEnd).place == CaretPlace(c, 2))
    assert(move(geometry, CaretPlace(a, 1), CaretMove.CharacterForward, Some(10)).goal.isEmpty)
    // An empty block in between is a stop of its own.
    assert(move(geometry, CaretPlace(a, 1), CaretMove.LineDown).place == CaretPlace(b, 0))
  }
