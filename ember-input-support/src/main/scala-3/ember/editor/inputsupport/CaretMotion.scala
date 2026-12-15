package ember.editor.inputsupport

import ember.editor.core.NodeId
import ember.editor.richtext.UnicodeTextBoundaries

/** Where a caret stands: a model index in a text block, and, where a wrapped line ends at the index
  * the next one starts at, whether it stands at the end of the first (`atLineEnd`).
  */
final case class CaretPlace(block: NodeId, index: Int, atLineEnd: Boolean = false)

/** One visual line of a text block: its model indexes (`end` exclusive, as JavaFX and the DOM
  * count; a line ended by a line break includes it) and its vertical extent, in coordinates of the
  * block's own choosing where y grows downwards: they go back to [[CaretGeometry.placeAt]]
  * unchanged.
  */
final case class VisualLine(start: Int, end: Int, top: Double, bottom: Double):

  def middle: Double = (top + bottom) / 2

/** What caret motion needs from a surface: the text blocks in document order, their text in model
  * indexes (one character per inline atom), their visual lines, and the caret's x.
  *
  * A JavaFX view implements it with `TextFlow`'s layout; a browser page view could implement it
  * with the DOM's ranges. Nothing here knows either (XT-WL6 of the word-processor plan).
  */
trait CaretGeometry:

  /** The text block after (`forward`) or before a block, in document order. */
  def neighbour(block: NodeId, forward: Boolean): Option[NodeId]

  /** The first or the last text block of the document. */
  def edge(last: Boolean): Option[NodeId]

  /** A block's text in model indexes. */
  def text(block: NodeId): String

  /** A block's visual lines, top to bottom. Empty only for a block that is not laid out. */
  def lines(block: NodeId): Vector[VisualLine]

  /** The caret's x at a place, in coordinates all blocks share (the surface's): a column carried
    * from one block to the next must mean the same there.
    */
  def caretX(place: CaretPlace): Double

  /** The place nearest to an x (the surface's) on one of a block's lines. */
  def placeAt(block: NodeId, line: VisualLine, x: Double): CaretPlace

/** The keyboard's caret movements. */
enum CaretMove:
  case CharacterBackward, CharacterForward
  case WordBackward, WordForward
  case LineUp, LineDown
  case LineStart, LineEnd
  case DocumentStart, DocumentEnd

/** Where a caret move ends, on any surface.
  *
  * Characters are grapheme clusters, words follow `UnicodeTextBoundaries`' word rule, lines are the
  * surface's visual lines. Up and down keep the column a run of vertical moves started in (the
  * `goal`); every other move forgets it. At the edge of a block a move continues in the
  * neighbouring one; at the edge of the document, up goes to the start and down to the end.
  */
object CaretMotion:

  /** A move's result: the new place, and the column for the next vertical move. */
  final case class Result(place: CaretPlace, goal: Option[Double])

  def move(
      geometry: CaretGeometry,
      from: CaretPlace,
      move: CaretMove,
      goal: Option[Double]
  ): Result =
    move match
      case CaretMove.CharacterBackward => Result(characterBackward(geometry, from), None)
      case CaretMove.CharacterForward  => Result(characterForward(geometry, from), None)
      case CaretMove.WordBackward      => Result(wordBackward(geometry, from), None)
      case CaretMove.WordForward       => Result(wordForward(geometry, from), None)
      case CaretMove.LineUp            => vertical(geometry, from, down = false, goal)
      case CaretMove.LineDown          => vertical(geometry, from, down = true, goal)
      case CaretMove.LineStart         => Result(lineStart(geometry, from), None)
      case CaretMove.LineEnd           => Result(lineEnd(geometry, from), None)
      case CaretMove.DocumentStart     =>
        Result(geometry.edge(last = false).map(CaretPlace(_, 0)).getOrElse(from), None)
      case CaretMove.DocumentEnd =>
        Result(
          geometry
            .edge(last = true)
            .map(block => CaretPlace(block, geometry.text(block).length))
            .getOrElse(from),
          None
        )

  /** The word around an index, for a double click: the run of word characters it touches (the one
    * after it first), or else the run of other characters, or else nothing (`(index, index)`).
    */
  def wordAt(text: String, index: Int): (Int, Int) =
    val at                         = math.max(0, math.min(index, text.length))
    def word(offset: Int): Boolean = UnicodeTextBoundaries.isWordCodePoint(text.codePointAt(offset))
    def wordBefore(offset: Int): Boolean =
      UnicodeTextBoundaries.isWordCodePoint(text.codePointBefore(offset))
    val wanted =
      if at < text.length && word(at) then Some(true)
      else if at > 0 && wordBefore(at) then Some(true)
      else if at < text.length && text.charAt(at) != '\n' then Some(false)
      else if at > 0 && text.charAt(at - 1) != '\n' then Some(false)
      else None
    wanted match
      case None       => (at, at)
      case Some(kind) =>
        def matches(codePoint: Int): Boolean =
          UnicodeTextBoundaries.isWordCodePoint(codePoint) == kind && codePoint != '\n'.toInt
        var start = at
        while start > 0 && matches(text.codePointBefore(start)) do
          start -= Character.charCount(text.codePointBefore(start))
        var end = at
        while end < text.length && matches(text.codePointAt(end)) do
          end += Character.charCount(text.codePointAt(end))
        (start, end)

  /** The index of the line a place stands on: at a wrap, the earlier line if `atLineEnd`. */
  def lineOf(lines: Vector[VisualLine], place: CaretPlace): Int =
    if lines.isEmpty then -1
    else
      val at = lines.lastIndexWhere(_.start <= place.index) match
        case -1    => 0
        case found => found
      if place.atLineEnd && at > 0 && lines(at).start == place.index then at - 1 else at

  private def characterBackward(geometry: CaretGeometry, from: CaretPlace): CaretPlace =
    if from.index > 0 then
      val text = geometry.text(from.block)
      CaretPlace(
        from.block,
        UnicodeTextBoundaries.previousGraphemeBoundary(text, from.index).getOrElse(0)
      )
    else geometry.neighbour(from.block, forward = false).map(end(geometry, _)).getOrElse(from)

  private def characterForward(geometry: CaretGeometry, from: CaretPlace): CaretPlace =
    val text = geometry.text(from.block)
    if from.index < text.length then
      CaretPlace(
        from.block,
        UnicodeTextBoundaries.nextGraphemeBoundary(text, from.index).getOrElse(text.length)
      )
    else geometry.neighbour(from.block, forward = true).map(CaretPlace(_, 0)).getOrElse(from)

  private def wordBackward(geometry: CaretGeometry, from: CaretPlace): CaretPlace =
    if from.index > 0 then
      CaretPlace(
        from.block,
        UnicodeTextBoundaries
          .previousWordBoundary(geometry.text(from.block), from.index)
          .getOrElse(0)
      )
    else geometry.neighbour(from.block, forward = false).map(end(geometry, _)).getOrElse(from)

  private def wordForward(geometry: CaretGeometry, from: CaretPlace): CaretPlace =
    val text = geometry.text(from.block)
    if from.index < text.length then
      CaretPlace(
        from.block,
        UnicodeTextBoundaries.nextWordBoundary(text, from.index).getOrElse(text.length)
      )
    else geometry.neighbour(from.block, forward = true).map(CaretPlace(_, 0)).getOrElse(from)

  private def end(geometry: CaretGeometry, block: NodeId): CaretPlace =
    CaretPlace(block, geometry.text(block).length)

  private def vertical(
      geometry: CaretGeometry,
      from: CaretPlace,
      down: Boolean,
      goal: Option[Double]
  ): Result =
    val column = goal.getOrElse(geometry.caretX(from))
    val lines  = geometry.lines(from.block)
    val target = lineOf(lines, from) + (if down then 1 else -1)
    val place  =
      if lines.nonEmpty && target >= 0 && target < lines.length then
        geometry.placeAt(from.block, lines(target), column)
      else
        geometry.neighbour(from.block, down) match
          case Some(next) =>
            val nextLines = geometry.lines(next)
            if nextLines.isEmpty then CaretPlace(next, 0)
            else geometry.placeAt(next, if down then nextLines.head else nextLines.last, column)
          case None => if down then end(geometry, from.block) else CaretPlace(from.block, 0)
    Result(place, Some(column))

  private def lineStart(geometry: CaretGeometry, from: CaretPlace): CaretPlace =
    val lines = geometry.lines(from.block)
    if lines.isEmpty then CaretPlace(from.block, 0)
    else CaretPlace(from.block, lines(lineOf(lines, from)).start)

  /** The end of the visual line. A line that ends in a line break ends before it; a wrapped line
    * ends after its last character, on that line (`atLineEnd`).
    */
  private def lineEnd(geometry: CaretGeometry, from: CaretPlace): CaretPlace =
    val lines = geometry.lines(from.block)
    val text  = geometry.text(from.block)
    if lines.isEmpty then end(geometry, from.block)
    else
      val line = lines(lineOf(lines, from))
      if line.end > line.start && line.end <= text.length && text.charAt(line.end - 1) == '\n' then
        CaretPlace(from.block, line.end - 1)
      else if line.end < text.length then CaretPlace(from.block, line.end, atLineEnd = true)
      else CaretPlace(from.block, text.length)
