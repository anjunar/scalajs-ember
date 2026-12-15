package ember.editor.document

import com.anjunar.scalaee.ui.component.{HostNode, Runtime}
import com.anjunar.scalaee.ui.html.{ElementComponent, TextComponent}

/** What fills the space a tab spans: nothing, or a leader up to the stop. */
enum TabFill:
  case Blank, Dots, Dashes, Line, Thick, MiddleDots

/** One tab of a run whose tabs are shown one by one (docs/WORD-LEVEL-PLAN.md, 5.6): the character
  * U+0009 in an element of its own, so that each tab can have its own width.
  *
  * CSS has no tab stops, only `tab-size`, one per element: a tab advances to the next multiple of
  * it, counted from the edge of the block's content. A view that knows where the tab has to end
  * sets the size that makes it end there ([[setAdvance]]), and a correction where no size can:
  * where the multiple lies before the place the tab starts, or Firefox keeps half a character of
  * space and takes the next multiple. The caret after the tab stands where the tab ends; with a
  * correction it stands where the size took it, and the text behind it where the tab ends.
  */
final class RunTab private[document] () extends ElementComponent:
  val tagName: String = "span"

  private[document] val character = new TextComponent("\t")

  private var size: Option[Double]    = None
  private var correction: Double      = 0.0
  private var fill: TabFill           = TabFill.Blank
  private var written: Vector[String] = Vector.empty

  override def compose(): Unit =
    Runtime.mount(character, this): Unit
    write()

  /** The DOM text node of the tab, once mounted. */
  def textHost: Option[HostNode] = character.physicalHosts.headOption

  /** The size of the tab's multiples, in CSS pixels, and the correction behind it; `None` is the
    * browser's own size, as before the view has measured.
    */
  def setAdvance(next: Option[Double], behind: Double): Unit =
    if next != size || behind != correction then
      size = next
      correction = behind
      if isBound then write()

  /** The leader in the tab's space. */
  def setFill(next: TabFill): Unit =
    if next != fill then
      fill = next
      if isBound then write()

  def advance: Option[Double] = size

  def leader: TabFill = fill

  private def write(): Unit =
    val next = declarations
    written.filterNot(name => next.exists(_._1 == name)).foreach(host.removeStyle)
    next.foreach((name, value) => host.setStyle(name, value))
    written = next.map(_._1)

  // A leader is a background on the tab's element: it covers the tab's advance and nothing else,
  // in the run's colour, at the height of the baseline or of the middle of the line.
  private def declarations: Vector[(String, String)] =
    val advance = size.toVector.map(value => "tab-size" -> s"${RunTab.css(value)}px") ++
      Option.when(correction != 0.0)("margin-right" -> s"${RunTab.css(correction)}px").toVector
    val leader = fill match
      case TabFill.Blank => Vector.empty
      case TabFill.Dots  =>
        RunTab.pattern(
          "radial-gradient(circle, currentColor 0.7px, transparent 1.1px)",
          "4px 4px",
          "85%"
        )
      case TabFill.MiddleDots =>
        RunTab.pattern(
          "radial-gradient(circle, currentColor 0.7px, transparent 1.1px)",
          "4px 4px",
          "55%"
        )
      case TabFill.Dashes =>
        RunTab.pattern(
          "linear-gradient(to right, currentColor 3px, transparent 3px)",
          "6px 1px",
          "80%"
        )
      case TabFill.Line =>
        RunTab.pattern("linear-gradient(currentColor, currentColor)", "100% 1px", "88%")
      case TabFill.Thick =>
        RunTab.pattern("linear-gradient(currentColor, currentColor)", "100% 2px", "88%")
    advance ++ leader

object RunTab:

  private def css(value: Double): String =
    val rounded = math.round(value * 100) / 100.0
    if rounded == rounded.floor then rounded.toLong.toString else rounded.toString

  private def pattern(image: String, size: String, at: String): Vector[(String, String)] = Vector(
    "background-image"    -> image,
    "background-size"     -> size,
    "background-repeat"   -> "repeat-x",
    "background-position" -> s"0 $at"
  )
