package ember.editor.ribbon

/** Where a popup stands, on both platforms (docs/RIBBON-PLAN.md, 10.1): under the control that
  * opened it and lined up with its start; above it where there is no room below; shifted sideways
  * to stay in sight; limited in height, with a scroll inside, where neither side has room. It never
  * covers the control.
  */
object PopupPlacement:

  /** The space between the control and its popup. */
  val Gap: Double = 4

  /** The space a popup keeps from the edge of what is visible. */
  val Margin: Double = 8

  /** @param height
    *   the popup's height, at most what it asked for
    * @param above
    *   whether it stands above the control
    */
  final case class Placed(x: Double, y: Double, height: Double, above: Boolean)

  /** @param anchor
    *   the control, in the coordinates of `viewport`
    * @param width
    *   the popup's width
    * @param height
    *   the height it would like
    * @param fromEnd
    *   whether it lines up with the control's end instead, as right-to-left text wants it
    */
  def place(
      anchor: Box,
      width: Double,
      height: Double,
      viewport: Box,
      fromEnd: Boolean = false
  ): Placed =
    val below = viewport.bottom - Margin - (anchor.bottom + Gap)
    val over  = anchor.y - Gap - (viewport.y + Margin)
    val above = height > below && over > below
    val tall  = math.max(0, math.min(height, if above then over else below))
    val y     = if above then anchor.y - Gap - tall else anchor.bottom + Gap
    val start = if fromEnd then anchor.right - width else anchor.x
    // Where the popup is wider than the viewport its start stays in sight.
    val x =
      math.max(viewport.x + Margin, math.min(start, viewport.right - Margin - width))
    Placed(x, y, tall, above)
