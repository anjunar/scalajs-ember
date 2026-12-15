package ember.fxspike

import ember.editor.core.MarkSet

/** The styled pieces a paragraph is drawn from: its runs, and an input method's composition placed
  * among them. Free of JavaFX, so the placement can be tested without a display.
  */
object Pieces:

  final case class Piece(text: String, marks: MarkSet, composing: Boolean)

  /** The composition, shown inside the run it is typed into, with that run's marks: at a boundary
    * between two runs, in the earlier one, where typing would go too.
    */
  def insert(pieces: Vector[Piece], at: Int, composed: String): Vector[Piece] =
    var offset = 0
    var done   = false
    val result = Vector.newBuilder[Piece]
    pieces.foreach { piece =>
      val end = offset + piece.text.length
      if !done && at <= end then
        val (before, after) = piece.text.splitAt(at - offset)
        result += piece.copy(text = before)
        result += Piece(composed, piece.marks, composing = true)
        result += piece.copy(text = after)
        done = true
      else result += piece
      offset = end
    }
    if !done then result += Piece(composed, MarkSet.empty, composing = true)
    result.result().filter(piece => piece.text.nonEmpty)
