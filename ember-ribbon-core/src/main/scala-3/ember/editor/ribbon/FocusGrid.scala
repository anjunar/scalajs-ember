package ember.editor.ribbon

/** A rectangle in pixels. */
final case class Box(x: Double, y: Double, width: Double, height: Double):
  def right: Double   = x + width
  def bottom: Double  = y + height
  def centreX: Double = x + width / 2
  def centreY: Double = y + height / 2

/** A control in the panel as the keyboard sees it: where it is and which group it belongs to. */
final case class FocusCell(group: Int, box: Box)

/** A key that moves the focus in the panel. */
enum FocusKey:
  case Left, Right, Up, Down

  /** To the first control of the previous and the next group. */
  case PreviousGroup, NextGroup

  /** To the first and the last control. */
  case First, Last

/** Where the focus is in the panel.
  *
  * @param cell
  *   the index of the control
  * @param row
  *   the height of the line it travels along sideways. It is kept while the focus moves sideways,
  *   the way a caret keeps its column, so that going right across a tall button does not drop to
  *   another row.
  * @param column
  *   the same for the way up and down
  */
final case class FocusAt(cell: Int, row: Double, column: Double)

/** Where an arrow key goes in the panel (docs/RIBBON-PLAN.md, 9.3): by geometry, since a group
  * mixes tall controls, stacks and strips, and "the control below" is no index.
  *
  * Sideways the focus goes along its line through the controls of its group, then into the next
  * group: to the first control on the line there, or, where the group has none on it, to the one
  * nearest to it. No group is passed over (D-RB22), and a step back ends where the step began. Up
  * and down it stays in its group.
  */
object FocusGrid:

  /** The focus on the control `cell`, its lines through the control's middle. */
  def at(cells: Vector[FocusCell], cell: Int): FocusAt =
    val box = cells(cell).box
    FocusAt(cell, box.centreY, box.centreX)

  /** Where `key` goes from `from`; none where there is nothing in that direction. */
  def next(cells: Vector[FocusCell], from: FocusAt, key: FocusKey): Option[FocusAt] =
    if !cells.indices.contains(from.cell) then cells.headOption.map(_ => at(cells, 0))
    else
      key match
        case FocusKey.Right         => sideways(cells, from, forward = true)
        case FocusKey.Left          => sideways(cells, from, forward = false)
        case FocusKey.Down          => vertical(cells, from, down = true)
        case FocusKey.Up            => vertical(cells, from, down = false)
        case FocusKey.First         => Some(at(cells, 0))
        case FocusKey.Last          => Some(at(cells, cells.size - 1))
        case FocusKey.NextGroup     => group(cells, from, _ > _)(_.min)
        case FocusKey.PreviousGroup => group(cells, from, _ < _)(_.max)

  private val Slack = 1.0

  private def onRow(box: Box, row: Double): Boolean  = box.y <= row && row < box.bottom
  private def onColumn(box: Box, x: Double): Boolean = box.x <= x && x < box.right
  private def fromRow(box: Box, row: Double): Double =
    if onRow(box, row) then 0 else math.min(math.abs(box.y - row), math.abs(box.bottom - row))
  private def fromColumn(box: Box, x: Double): Double =
    if onColumn(box, x) then 0 else math.min(math.abs(box.x - x), math.abs(box.right - x))

  private def sideways(
      cells: Vector[FocusCell],
      from: FocusAt,
      forward: Boolean
  ): Option[FocusAt] =
    val here = cells(from.cell)
    // In a group that has nothing on the line of travel the focus goes along its own row.
    val row              = if onRow(here.box, from.row) then from.row else here.box.centreY
    def beside(box: Box) =
      if forward then box.x >= here.box.right - Slack else box.right <= here.box.x + Slack
    // The one the focus meets first, coming from its side.
    def near(index: Int) = if forward then cells(index).box.x else -cells(index).box.right
    val inGroup          = cells.indices.filter(index =>
      cells(index).group == here.group && index != from.cell && onRow(cells(index).box, row) &&
        beside(cells(index).box)
    )
    inGroup
      .minByOption(near)
      .orElse {
        val others =
          cells
            .map(_.group)
            .distinct
            .filter(g => if forward then g > here.group else g < here.group)
        val next = if forward then others.minOption else others.maxOption
        next.flatMap { group =>
          cells.indices
            .filter(cells(_).group == group)
            // Of two rows as near to the line the upper one, from either side: the way back is the
            // way there.
            .minByOption { index =>
              val box = cells(index).box
              (fromRow(box, from.row), if onRow(box, from.row) then 0.0 else box.y, near(index))
            }
        }
      }
      .map(index => FocusAt(index, from.row, cells(index).box.centreX))

  private def vertical(cells: Vector[FocusCell], from: FocusAt, down: Boolean): Option[FocusAt] =
    val here             = cells(from.cell)
    def beyond(box: Box) =
      if down then box.y >= here.box.bottom - Slack else box.bottom <= here.box.y + Slack
    def far(box: Box) = if down then box.y - here.box.bottom else here.box.y - box.bottom
    val candidates    = cells.indices.filter(index =>
      cells(index).group == here.group && index != from.cell && beyond(cells(index).box)
    )
    // The nearest row first, then the control nearest to the column in it.
    candidates.map(index => far(cells(index).box)).minOption.flatMap { nearest =>
      candidates
        .filter(index => far(cells(index).box) <= nearest + Slack)
        .minByOption(index => (fromColumn(cells(index).box, from.column), cells(index).box.x))
        .map(index => FocusAt(index, cells(index).box.centreY, from.column))
    }

  private def group(
      cells: Vector[FocusCell],
      from: FocusAt,
      beyond: (Int, Int) => Boolean
  )(nearest: Vector[Int] => Int): Option[FocusAt] =
    val here   = cells(from.cell).group
    val others = cells.map(_.group).distinct.filter(beyond(_, here))
    Option
      .when(others.nonEmpty)(nearest(others))
      .map(group => at(cells, cells.indexWhere(_.group == group)))
