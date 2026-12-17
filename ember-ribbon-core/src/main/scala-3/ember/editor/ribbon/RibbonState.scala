package ember.editor.ribbon

/** How the ribbon is drawn (docs/RIBBON-PLAN.md, 8.1). */
enum RibbonMode(val key: String):

  /** By the width of the ribbon's container: classic from 960 px, the single line below. */
  case Auto extends RibbonMode("auto")

  /** The tab strip over a panel of three rows. */
  case Classic extends RibbonMode("classic")

  /** The tab strip over one row of controls. */
  case SingleLine extends RibbonMode("single-line")

/** How large its controls are (8.4). */
enum RibbonDensity(val key: String):

  /** By the pointer: touch where it is coarse and there is no fine one. */
  case Auto extends RibbonDensity("auto")

  case Mouse extends RibbonDensity("mouse")

  case Touch extends RibbonDensity("touch")

/** What the browser's ribbon takes its colours from (12.2). JavaFX takes them from the scene's
  * stylesheets and ignores it.
  */
enum RibbonTheme(val key: String):
  case Light extends RibbonTheme("light")
  case Dark  extends RibbonTheme("dark")

  /** The light or the dark set, as the user's system prefers. */
  case Auto extends RibbonTheme("auto")

/** What a ribbon remembers, for an application that stores it (docs/RIBBON-PLAN.md, 5.5): the tab,
  * whether the panel is collapsed, the mode the user chose, the colours and the symbols used last.
  *
  * @param tab
  *   the selected fixed tab; none for the first
  * @param colours
  *   the colour used last, by item: what the main part of a colour control applies
  * @param recentColours
  *   the colours used, by item, the last one first
  * @param recentSymbols
  *   the symbols used, the last one first
  */
final class RibbonState(
    val tab: Option[String] = None,
    val collapsed: Boolean = false,
    val mode: RibbonMode = RibbonMode.Auto,
    val colours: Map[String, Int] = Map.empty,
    val recentColours: Map[String, Vector[Int]] = Map.empty,
    val recentSymbols: Vector[String] = Vector.empty
):

  def withTab(tab: Option[String]): RibbonState =
    new RibbonState(tab, collapsed, mode, colours, recentColours, recentSymbols)

  def withCollapsed(collapsed: Boolean): RibbonState =
    new RibbonState(tab, collapsed, mode, colours, recentColours, recentSymbols)

  def withMode(mode: RibbonMode): RibbonState =
    new RibbonState(tab, collapsed, mode, colours, recentColours, recentSymbols)

  /** The state after `item` was given a colour: the one its main part applies from now on. `listed`
    * puts it among the recent ones as well, for a colour that is not in the swatches already.
    */
  def withColour(item: String, rgb: Int, listed: Boolean = true): RibbonState =
    val recent = recentColours.getOrElse(item, Vector.empty)
    val next   =
      if listed then (rgb +: recent.filterNot(_ == rgb)).take(RibbonState.RecentColours) else recent
    new RibbonState(
      tab,
      collapsed,
      mode,
      colours.updated(item, rgb),
      if next.isEmpty then recentColours else recentColours.updated(item, next),
      recentSymbols
    )

  /** The state after a symbol was used. */
  def withSymbol(symbol: String): RibbonState =
    new RibbonState(
      tab,
      collapsed,
      mode,
      colours,
      recentColours,
      (symbol +: recentSymbols.filterNot(_ == symbol)).take(RibbonState.RecentSymbols)
    )

  /** The state as one text, for an application's storage. */
  def encode: String =
    def rgb(value: Int) = BoundValue.show(value).drop(1)
    val lines           = Vector(RibbonState.Header) ++
      tab.map(id => s"tab=${RibbonState.escaped(id)}") ++
      Option.when(collapsed)("collapsed=true") ++
      Option.when(mode != RibbonMode.Auto)(s"mode=${mode.key}") ++
      colours.toVector
        .sortBy(_._1)
        .map((item, value) => s"colour.${RibbonState.escaped(item)}=${rgb(value)}") ++
      recentColours.toVector
        .sortBy(_._1)
        .map((item, values) =>
          s"recent.${RibbonState.escaped(item)}=${values.map(rgb).mkString(",")}"
        ) ++
      Option.when(recentSymbols.nonEmpty)(
        s"symbols=${recentSymbols.map(RibbonState.escaped).mkString(",")}"
      )
    lines.mkString("\n")

  override def equals(other: Any): Boolean = other match
    case that: RibbonState => that.encode == encode
    case _                 => false

  override def hashCode: Int = encode.hashCode

object RibbonState:

  /** Colours kept per item. */
  val RecentColours: Int = 8

  /** Symbols kept. */
  val RecentSymbols: Int = 9

  private val Header = "ember-ribbon 1"

  /** Reads what [[RibbonState.encode]] wrote. A line it does not know, of a later version, is
    * passed over; a text that is no state of a ribbon answers none.
    */
  def decode(text: String): Option[RibbonState] =
    val lines = text.split("\n").toVector.map(_.trim).filter(_.nonEmpty)
    Option.when(lines.headOption.exists(_.startsWith("ember-ribbon "))) {
      lines.tail.foldLeft(new RibbonState()) { (state, line) =>
        line.indexOf('=') match
          case -1 => state
          case at =>
            val (key, value) = (line.take(at), line.drop(at + 1))
            key match
              case "tab"       => state.withTab(Some(unescaped(value)).filter(_.nonEmpty))
              case "collapsed" => state.withCollapsed(value == "true")
              case "mode"      =>
                RibbonMode.values.find(_.key == value).fold(state)(state.withMode)
              case "symbols" =>
                value
                  .split(",")
                  .toVector
                  .map(unescaped)
                  .filter(_.nonEmpty)
                  .reverse
                  .foldLeft(state)(_.withSymbol(_))
              case _ if key.startsWith("recent.") =>
                val item = unescaped(key.drop("recent.".length))
                val last = state.colours.get(item)
                val read = value.split(",").toVector.flatMap(colour).reverse
                val next = read.foldLeft(state)(_.withColour(item, _))
                last.fold(next)(next.withColour(item, _, listed = false))
              case _ if key.startsWith("colour.") =>
                colour(value).fold(state)(rgb =>
                  state.withColour(unescaped(key.drop("colour.".length)), rgb, listed = false)
                )
              case _ => state
      }
    }

  private def colour(text: String): Option[Int] = BoundValue.hex("#" + text)

  // What the format itself uses, and what a storage might not keep, as `%xxxx`.
  private def escaped(text: String): String = text.flatMap { char =>
    if char > ' ' && char < 127 && !"%=,\n".contains(char) then char.toString
    else
      val digits = char.toInt.toHexString
      "%" + "0" * (4 - digits.length) + digits
  }

  private def unescaped(text: String): String =
    val out = new StringBuilder
    var at  = 0
    while at < text.length do
      val code =
        Option.when(text(at) == '%' && at + 5 <= text.length)(text.substring(at + 1, at + 5))
      code.filter(_.forall(Character.digit(_, 16) >= 0)) match
        case Some(digits) =>
          out.append(Integer.parseInt(digits, 16).toChar)
          at += 5
        case None =>
          out.append(text(at))
          at += 1
    out.toString
