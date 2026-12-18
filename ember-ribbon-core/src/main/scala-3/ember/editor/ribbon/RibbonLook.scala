package ember.editor.ribbon

/** What a ribbon looks like in its place (docs/RIBBON-PLAN.md, 8.1 and 8.4): the classic ribbon or
  * the single line, for a mouse or for fingers. A renderer asks for it with what only it can know,
  * the width of the ribbon's own container and the pointer, and draws the answer.
  *
  * @param mode
  *   [[RibbonMode.Classic]] or [[RibbonMode.SingleLine]], never `Auto`
  * @param density
  *   [[RibbonDensity.Mouse]] or [[RibbonDensity.Touch]], never `Auto`
  */
final case class RibbonLook(mode: RibbonMode, density: RibbonDensity):

  /** Whether the panel is the one row of the groups' essentials. */
  def singleLine: Boolean = mode == RibbonMode.SingleLine

  /** Whether the controls are sized for fingers. */
  def touch: Boolean = density == RibbonDensity.Touch

object RibbonLook:

  /** From this width on `Auto` is the classic ribbon, and below it the single line: the width of
    * the ribbon's own container, not of the window, since an editor may be a column of a page. In
    * pixels of the design's measures; a renderer whose measures have grown with the text divides
    * its width by as much.
    */
  val ClassicFrom: Double = 960

  /** The look of a ribbon.
    *
    * @param asked
    *   the mode the application wants; `Auto` leaves it to the user and the width
    * @param chosen
    *   the mode the user chose in the ribbon's own menu; `Auto` leaves it to the width
    * @param density
    *   the density the application wants; `Auto` goes by the pointer
    * @param strip
    *   whether the ribbon has a strip of tabs: one of a single tab has none and is the line, since
    *   the quick access items, a context's chip and the overflow have no other place there
    * @param width
    *   the width of the ribbon's container
    * @param coarse
    *   whether the pointer is a finger and there is no finer one
    */
  def of(
      asked: RibbonMode,
      chosen: RibbonMode,
      density: RibbonDensity,
      strip: Boolean,
      width: Double,
      coarse: Boolean
  ): RibbonLook =
    val sized =
      if density != RibbonDensity.Auto then density
      else if coarse then RibbonDensity.Touch
      else RibbonDensity.Mouse
    val wanted = if asked != RibbonMode.Auto then asked else chosen
    val mode   =
      if !strip then RibbonMode.SingleLine
      else if wanted != RibbonMode.Auto then wanted
      // The classic ribbon for fingers is a third of a small screen: Auto never chooses it.
      else if sized == RibbonDensity.Touch || width < ClassicFrom then RibbonMode.SingleLine
      else RibbonMode.Classic
    RibbonLook(mode, sized)
