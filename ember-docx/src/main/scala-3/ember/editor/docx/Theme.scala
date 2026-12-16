package ember.editor.docx

/** The fonts and colours of a document's theme (docs/WORD-LEVEL-PLAN.md, appendix B: the theme is
  * preserved, and its fonts and colours are resolved for display). Spike S-WL4 found it needed at
  * once: in the owner's documents 144 of 158 `w:rFonts` name a theme font and 516 of 534 `w:color`
  * a theme colour.
  *
  * @param colors
  *   the colour scheme by its slots, `dk1` to `folHlink`, as `0xRRGGBB`
  * @param mapping
  *   the settings' `w:clrSchemeMapping`: which slot the background and text colours take
  */
private[docx] final case class Theme(
    colors: Map[String, Int] = Map.empty,
    major: Theme.Fonts = Theme.Fonts(),
    minor: Theme.Fonts = Theme.Fonts(),
    mapping: Map[String, String] = Theme.defaultMapping
):

  /** The font a theme font name of `w:rFonts` stands for: `minorHAnsi` is the minor Latin font. */
  def font(name: String): Option[String] =
    val fonts    = if name.startsWith("major") then major else minor
    val typeface = name.stripPrefix("major").stripPrefix("minor") match
      case "Ascii" | "HAnsi" => fonts.latin
      case "EastAsia"        => fonts.eastAsian
      case "Bidi"            => fonts.complex
      case _                 => None
    typeface.filter(_.nonEmpty)

  /** The colour of a `w:themeColor` value with its tint and shade (0 is none), if the theme has the
    * slot.
    */
  def color(name: String, tint: Int, shade: Int): Option[Int] =
    val index = name match
      case "background1" => mapping.getOrElse("bg1", "light1")
      case "text1"       => mapping.getOrElse("t1", "dark1")
      case "background2" => mapping.getOrElse("bg2", "light2")
      case "text2"       => mapping.getOrElse("t2", "dark2")
      case other         => other
    Theme.slots
      .get(index)
      .flatMap(colors.get)
      .map(base => Theme.shaded(Theme.tinted(base, tint), shade))

private[docx] object Theme:

  final case class Fonts(
      latin: Option[String] = None,
      eastAsian: Option[String] = None,
      complex: Option[String] = None
  )

  /** The colour scheme index of WordprocessingML and the slot of DrawingML it names. */
  val slots: Map[String, String] = Map(
    "dark1"             -> "dk1",
    "light1"            -> "lt1",
    "dark2"             -> "dk2",
    "light2"            -> "lt2",
    "accent1"           -> "accent1",
    "accent2"           -> "accent2",
    "accent3"           -> "accent3",
    "accent4"           -> "accent4",
    "accent5"           -> "accent5",
    "accent6"           -> "accent6",
    "hyperlink"         -> "hlink",
    "followedHyperlink" -> "folHlink"
  )

  /** What Word takes when the settings name no mapping. */
  val defaultMapping: Map[String, String] =
    Map("bg1" -> "light1", "t1" -> "dark1", "bg2" -> "light2", "t2" -> "dark2")

  /** A tint of `tint`/255 keeps that share of the colour and fills the rest with white. */
  def tinted(rgb: Int, tint: Int): Int =
    if tint <= 0 || tint >= 255 then rgb
    else
      channels(rgb)(channel => math.round(channel * tint / 255.0 + 255 * (1 - tint / 255.0)).toInt)

  /** A shade of `shade`/255 keeps that share of the colour and fills the rest with black. */
  def shaded(rgb: Int, shade: Int): Int =
    if shade <= 0 || shade >= 255 then rgb
    else channels(rgb)(channel => math.round(channel * shade / 255.0).toInt)

  private def channels(rgb: Int)(change: Int => Int): Int =
    def one(shift: Int) = math.max(0, math.min(255, change((rgb >> shift) & 0xff))) << shift
    one(16) | one(8) | one(0)

  /** The theme of a theme part's tree, and the mapping of a settings part's tree. */
  def read(theme: Option[XElem], settings: Option[XElem]): Theme =
    val a        = Wml.A
    val elements = theme.flatMap(_.child(XName(a, "themeElements")))
    val scheme   = elements.flatMap(_.child(XName(a, "clrScheme")))
    val colors   = scheme.toVector
      .flatMap(_.elements)
      .flatMap { slot =>
        slot.elements.headOption.flatMap { color =>
          val value = color.name.local match
            case "srgbClr" => color.plain("val")
            case "sysClr"  => color.plain("lastClr")
            case _         => None
          value.flatMap(Values.hex).map(slot.name.local -> _)
        }
      }
      .toMap
    val fontScheme                  = elements.flatMap(_.child(XName(a, "fontScheme")))
    def fonts(which: String): Fonts =
      fontScheme.flatMap(_.child(XName(a, which))).fold(Fonts()) { font =>
        def face(local: String) = font.child(XName(a, local)).flatMap(_.plain("typeface"))
        Fonts(face("latin"), face("ea"), face("cs"))
      }
    val mapping = settings
      .flatMap(_.child(Wml.w("clrSchemeMapping")))
      .map(_.attributes.collect { case XAttr(XName(Wml.W, local), value) => local -> value }.toMap)
      .filter(_.nonEmpty)
    Theme(
      colors,
      fonts("majorFont"),
      fonts("minorFont"),
      defaultMapping ++ mapping.getOrElse(Map.empty)
    )
