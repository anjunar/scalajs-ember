package ember.editor.handles

/** One of the eight handles around a selected picture (docs/WORD-LEVEL-PLAN.md, appendix X; WL11):
  * four corners and the middles of four sides, named by where they stand before the picture is
  * turned. `across` and `down` say which way the handle pulls: `-1` towards the start or the top,
  * `1` towards the end or the bottom, `0` not at all.
  */
enum Handle(val across: Int, val down: Int, val key: String):
  case TopStart    extends Handle(-1, -1, "top-start")
  case Top         extends Handle(0, -1, "top")
  case TopEnd      extends Handle(1, -1, "top-end")
  case End         extends Handle(1, 0, "end")
  case BottomEnd   extends Handle(1, 1, "bottom-end")
  case Bottom      extends Handle(0, 1, "bottom")
  case BottomStart extends Handle(-1, 1, "bottom-start")
  case Start       extends Handle(-1, 0, "start")

  /** Whether it is a corner, which changes both sides at once. */
  def corner: Boolean = across != 0 && down != 0

  /** The handle across from it, which stays where it is while this one is dragged. */
  def opposite: Handle = Handle.at(-across, -down)

  /** Which of eight directions the handle points to on the screen when the picture is turned by
    * `degrees` clockwise: `0` up, `1` up and to the end, and so on clockwise. A platform picks its
    * resize cursor by it.
    */
  def direction(degrees: Double): Int =
    val own = math.toDegrees(math.atan2(across.toDouble, -down.toDouble))
    val all = own + degrees
    (math.floorMod(math.round(all / 45.0).toInt, 8))

object Handle:

  /** The handles in order around the picture, from the top start corner clockwise. */
  val all: Vector[Handle] = values.toVector

  /** The handle that pulls `across` and `down`. */
  def at(across: Int, down: Int): Handle =
    all.find(handle => handle.across == across && handle.down == down).getOrElse(BottomEnd)

/** What the handles of a selected picture do: resize it, or, in crop mode, crop it. */
enum HandleMode:
  case Resize, Crop
