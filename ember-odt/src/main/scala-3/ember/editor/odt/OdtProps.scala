package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.{XElem, XName}
import ember.editor.format.*
import ember.editor.richtext.StandardMarks

/** Ember's formatting as OpenDocument's properties and back (docs/WORD-LEVEL-PLAN.md, 5.13): the
  * paragraph properties of `style:paragraph-properties` and the marks of `style:text-properties`.
  * Pure functions; the export and the import share them, so that what one writes the other reads.
  */
private[odt] object OdtProps:

  import Odf.*

  type Attributes = Vector[(XName, String)]

  // -------------------------------------------------------------------------------------------
  // Paragraphs
  // -------------------------------------------------------------------------------------------

  /** The paragraph properties OpenDocument has, as the attributes of `style:paragraph-properties`.
    * What it has not is left to the caller, which knows what to report.
    */
  def paragraphAttributes(properties: Vector[FormatProperty]): Attributes =
    properties.flatMap {
      case Alignment(align) =>
        align match
          case Align.Start      => Vector(fo("text-align") -> "start")
          case Align.Center     => Vector(fo("text-align") -> "center")
          case Align.End        => Vector(fo("text-align") -> "end")
          case Align.Justify    => Vector(fo("text-align") -> "justify")
          case Align.Distribute =>
            Vector(fo("text-align") -> "justify", fo("text-align-last") -> "justify")
      case TextDirection(direction) =>
        Vector(
          style("writing-mode") -> (if direction == Direction.RightToLeft then "rl-tb" else "lr-tb")
        )
      case IndentStart(value)     => Vector(fo("margin-left") -> length(value))
      case IndentEnd(value)       => Vector(fo("margin-right") -> length(value))
      case FirstLineIndent(value) => Vector(fo("text-indent") -> length(value))
      case SpaceBefore(value)     => Vector(fo("margin-top") -> length(value))
      case SpaceAfter(value)      => Vector(fo("margin-bottom") -> length(value))
      case LineSpacing(rule)      =>
        rule match
          case LineRule.Multiple(per240) =>
            Vector(fo("line-height") -> s"${math.round(per240 * 100.0 / 240)}%")
          case LineRule.AtLeast(height) => Vector(style("line-height-at-least") -> length(height))
          case LineRule.Exactly(height) => Vector(fo("line-height") -> length(height))
      case ContextualSpacing(on) => Vector(style("contextual-spacing") -> on.toString)
      case KeepWithNext(on)    => Vector(fo("keep-with-next") -> (if on then "always" else "auto"))
      case KeepLines(on)       => Vector(fo("keep-together") -> (if on then "always" else "auto"))
      case PageBreakBefore(on) => Vector(fo("break-before") -> (if on then "page" else "auto"))
      case WidowControl(on)    =>
        val lines = if on then "2" else "0"
        Vector(fo("widows") -> lines, fo("orphans") -> lines)
      case BorderTop(line)    => border("top", line)
      case BorderBottom(line) => border("bottom", line)
      case BorderStart(line)  => border("left", line)
      case BorderEnd(line)    => border("right", line)
      case Shading(fill)      => Vector(fo("background-color") -> background(fill))
      case _                  => Vector.empty
    }

  /** The paragraph properties OpenDocument writes elsewhere or not at all: the caller reports them.
    */
  def paragraphUnmapped(property: FormatProperty): Boolean = property match
    case _: Alignment | _: TextDirection | _: IndentStart | _: IndentEnd | _: FirstLineIndent |
        _: SpaceBefore | _: SpaceAfter | _: LineSpacing | _: ContextualSpacing | _: KeepWithNext |
        _: KeepLines | _: PageBreakBefore | _: WidowControl | _: BorderTop | _: BorderBottom |
        _: BorderStart | _: BorderEnd | _: Shading | _: TabStops | _: SuppressHyphenation |
        _: ParagraphStyle =>
      false
    case _ => true

  /** The tab stops of a paragraph as `style:tab-stops`, at positions from the margin, as Ember
    * counts them: the export says so in the settings (`TabsRelativeToIndent`).
    */
  def tabStops(stops: TabStops): Option[XElem] =
    Option.when(stops.stops.nonEmpty)(
      element(style("tab-stops"))(stops.stops.map { stop =>
        val (kind, char) = stop.align match
          case TabAlign.Center  => ("center", "")
          case TabAlign.End     => ("right", "")
          case TabAlign.Decimal => ("char", ".")
          case _                => ("left", "")
        val (leaderStyle, leaderText) = stop.leader match
          case TabLeader.Blank      => ("", "")
          case TabLeader.Dots       => ("dotted", ".")
          case TabLeader.MiddleDot  => ("dotted", "·")
          case TabLeader.Hyphens    => ("solid", "-")
          case TabLeader.Underscore => ("solid", "_")
          case TabLeader.Heavy      => ("solid", "_")
        element(
          style("tab-stop"),
          style("position")     -> length(stop.position),
          style("type")         -> (if kind == "left" then "" else kind),
          style("char")         -> char,
          style("leader-style") -> leaderStyle,
          style("leader-text")  -> leaderText
        )()
      }*)
    )

  private val borderStyles: Map[BorderStyle, String] = Map(
    BorderStyle.Dotted        -> "dotted",
    BorderStyle.Dashed        -> "dashed",
    BorderStyle.DashSmallGap  -> "dashed",
    BorderStyle.DotDash       -> "dashed",
    BorderStyle.DotDotDash    -> "dashed",
    BorderStyle.Double        -> "double",
    BorderStyle.Triple        -> "double",
    BorderStyle.ThreeDEmboss  -> "ridge",
    BorderStyle.ThreeDEngrave -> "groove",
    BorderStyle.Outset        -> "outset",
    BorderStyle.Inset         -> "inset"
  )

  /** A border as OpenDocument writes it: `0.5pt solid #000000`, or `none`. */
  def borderValue(line: Border): String =
    if line.style == BorderStyle.Nil || line.width.toEmu == 0 then "none"
    else
      val kind = borderStyles.getOrElse(
        line.style,
        if line.style.toString.startsWith("Thin") ||
          (line.style.toString.startsWith("Thick") && line.style != BorderStyle.Thick)
        then "double"
        else "solid"
      )
      val colour = line.color match
        case rgb: Color.Rgb => color(rgb)
        case Color.Auto     => "#000000"
      s"${length(line.width)} $kind $colour"

  private def border(side: String, line: Border): Attributes =
    Vector(fo(s"border-$side") -> borderValue(line)) ++
      Option.when(line.space.toEmu != 0)(fo(s"padding-$side") -> length(line.space))

  def background(fill: Color): String = fill match
    case rgb: Color.Rgb => color(rgb)
    case Color.Auto     => "transparent"

  /** A border read back; `none` is [[Border.none]]. */
  def readBorder(value: String, padding: Option[String]): Option[Border] =
    val parts = value.trim.split("\\s+").toVector.filter(_.nonEmpty)
    if parts.isEmpty then None
    else if parts.contains("none") || parts.contains("hidden") then Some(Border.none)
    else
      val width  = parts.flatMap(parseLength).headOption.getOrElse(Length.emu(Length.PerPoint / 2))
      val colour = parts.flatMap(parseColor).headOption.getOrElse(Color.Auto)
      val kind   = parts
        .collectFirst {
          case "dotted" => BorderStyle.Dotted
          case "dashed" => BorderStyle.Dashed
          case "double" => BorderStyle.Double
          case "ridge"  => BorderStyle.ThreeDEmboss
          case "groove" => BorderStyle.ThreeDEngrave
          case "outset" => BorderStyle.Outset
          case "inset"  => BorderStyle.Inset
          case "solid"  => BorderStyle.Single
        }
        .getOrElse(BorderStyle.Single)
      Some(
        Border(
          kind,
          if width.isNegative then Length.zero else width,
          colour,
          padding.flatMap(parseLength).filterNot(_.isNegative).getOrElse(Length.zero)
        )
      )

  /** The paragraph properties of `style:paragraph-properties`. `fo:break-before` of a column is not
    * among them: the caller reports it.
    */
  def readParagraph(element: XElem): Vector[FormatProperty] =
    def at(name: XName)        = element.attr(name)
    def lengthAt(name: XName)  = at(name).flatMap(parseLength)
    def borderAt(side: String) =
      at(fo(s"border-$side"))
        .orElse(at(fo("border")))
        .flatMap(readBorder(_, at(fo(s"padding-$side")).orElse(at(fo("padding")))))
    val align = at(fo("text-align")).flatMap {
      case "start" | "left" => Some(Align.Start)
      case "center"         => Some(Align.Center)
      case "end" | "right"  => Some(Align.End)
      case "justify"        =>
        Some(if at(fo("text-align-last")).contains("justify") then Align.Distribute
        else Align.Justify)
      case _ => None
    }
    val direction = at(style("writing-mode")).flatMap {
      case "rl-tb" | "rl" => Some(Direction.RightToLeft)
      case "lr-tb" | "lr" => Some(Direction.LeftToRight)
      case _              => None
    }
    val lineSpacing = at(fo("line-height"))
      .flatMap { value =>
        parsePercent(value)
          .filter(_ > 0)
          .map(percent =>
            LineSpacing(LineRule.Multiple(math.max(1, math.round(percent * 240 / 100).toInt)))
          )
          .orElse(
            parseLength(value)
              .filter(_.toEmu > 0)
              .map(height => LineSpacing(LineRule.Exactly(height)))
          )
      }
      .orElse(
        at(style("line-height-at-least"))
          .flatMap(parseLength)
          .filter(_.toEmu > 0)
          .map(height => LineSpacing(LineRule.AtLeast(height)))
      )
    def flag(name: XName, on: String, off: String*)(make: Boolean => FormatProperty) =
      at(name).flatMap(value =>
        if value == on then Some(make(true))
        else if off.contains(value) then Some(make(false))
        else None
      )
    val widows = at(fo("widows"))
      .orElse(at(fo("orphans")))
      .flatMap(_.trim.toIntOption)
      .map(lines => WidowControl(lines > 0))
    Vector(
      align.map(Alignment(_)),
      direction.map(TextDirection(_)),
      lengthAt(fo("margin-left")).map(IndentStart(_)),
      lengthAt(fo("margin-right")).map(IndentEnd(_)),
      lengthAt(fo("text-indent")).map(FirstLineIndent(_)),
      lengthAt(fo("margin-top")).filterNot(_.isNegative).map(SpaceBefore(_)),
      lengthAt(fo("margin-bottom")).filterNot(_.isNegative).map(SpaceAfter(_)),
      lineSpacing,
      at(style("contextual-spacing")).flatMap(parseBoolean).map(ContextualSpacing(_)),
      flag(fo("keep-with-next"), "always", "auto")(KeepWithNext(_)),
      flag(fo("keep-together"), "always", "auto")(KeepLines(_)),
      flag(fo("break-before"), "page", "auto")(PageBreakBefore(_)),
      widows,
      borderAt("top").map(BorderTop(_)),
      borderAt("bottom").map(BorderBottom(_)),
      borderAt("left").map(BorderStart(_)),
      borderAt("right").map(BorderEnd(_)),
      at(fo("background-color")).flatMap {
        case "transparent" => Some(Shading(Color.Auto))
        case other         => parseColor(other).map(Shading(_))
      },
      element.child(style("tab-stops")).flatMap(readTabStops)
    ).flatten

  private def readTabStops(stops: XElem): Option[TabStops] =
    val read = stops.childrenNamed(style("tab-stop")).flatMap { stop =>
      stop.attr(style("position")).flatMap(parseLength).map { position =>
        val align = stop.attr(style("type")) match
          case Some("center") => TabAlign.Center
          case Some("right")  => TabAlign.End
          case Some("char")   => TabAlign.Decimal
          case _              => TabAlign.Start
        val text   = stop.attr(style("leader-text")).getOrElse("")
        val leader = stop.attr(style("leader-style")) match
          case None | Some("none") if text.isEmpty => TabLeader.Blank
          case _                                   =>
            text match
              case "." | "" => TabLeader.Dots
              case "·"      => TabLeader.MiddleDot
              case "-"      => TabLeader.Hyphens
              case "_"      => TabLeader.Underscore
              case _        => TabLeader.Dots
        TabStop(position, align, leader)
      }
    }
    Some(TabStops.of(read*))

  // -------------------------------------------------------------------------------------------
  // Text
  // -------------------------------------------------------------------------------------------

  /** The marks OpenDocument has, as the attributes of `style:text-properties`. A font is written by
    * the name of its declaration, which `fonts` collects.
    */
  def textAttributes(marks: MarkSet, fonts: String => Unit): Attributes =
    def all(local: String, value: String, ns: String => XName = fo) =
      Vector(ns(local) -> value, style(s"$local-asian") -> value, style(s"$local-complex") -> value)
    marks.marks.flatMap {
      case StandardMarks.Strong    => all("font-weight", "bold")
      case StandardMarks.Emphasis  => all("font-style", "italic")
      case StandardMarks.Underline =>
        val detail =
          marks.get(UnderlineStyle.markId).collect { case found: UnderlineStyle => found }
        underline(detail.fold(UnderlineKind.Single)(_.kind), detail.fold(Color.Auto)(_.color))
      case StandardMarks.Strike =>
        Vector(
          style("text-line-through-style") -> "solid",
          style("text-line-through-type")  -> "single"
        )
      case StandardMarks.InlineCode =>
        fonts("Liberation Mono")
        Vector(style("font-name") -> "Liberation Mono")
      case MarkOff(target) =>
        if target == StandardMarks.Strong.markId then all("font-weight", "normal")
        else if target == StandardMarks.Emphasis.markId then all("font-style", "normal")
        else if target == StandardMarks.Underline.markId then
          Vector(style("text-underline-style") -> "none")
        else if target == StandardMarks.Strike.markId then
          Vector(style("text-line-through-style") -> "none")
        else if target == AllCaps.markId then Vector(fo("text-transform") -> "none")
        else if target == SmallCaps.markId then Vector(fo("font-variant") -> "normal")
        else if target == Hidden.markId then Vector(text("display") -> "true")
        else Vector.empty
      case FontFamily(font) =>
        fonts(font.name)
        font.eastAsian.foreach(fonts)
        font.complex.foreach(fonts)
        Vector(style("font-name") -> font.name) ++
          font.eastAsian.map(style("font-name-asian") -> _) ++
          font.complex.map(style("font-name-complex") -> _)
      case FontSize(size) =>
        all("font-size", length(size))
      case TextColor(colour) =>
        colour match
          case rgb: Color.Rgb => Vector(fo("color") -> color(rgb))
          case Color.Auto     => Vector(style("use-window-font-color") -> "true")
      case Highlight(colour)        => Vector(fo("background-color") -> background(colour))
      case VerticalPosition(script) =>
        Vector(
          style("text-position") -> (if script == Script.Superscript then "super 58%"
                                     else "sub 58%")
        )
      case CharacterSpacing(spacing) => Vector(fo("letter-spacing") -> length(spacing))
      case Language(tag)             => language(tag.value)
      case AllCaps                   => Vector(fo("text-transform") -> "uppercase")
      case SmallCaps                 => Vector(fo("font-variant") -> "small-caps")
      case Hidden                    => Vector(text("display") -> "none")
      case NoProof if !marks.contains(Language.markId) =>
        Vector(fo("language") -> "zxx", fo("country") -> "none")
      case _ => Vector.empty
    }

  /** Whether OpenDocument has a mark: what the caller need not report. */
  def textMapped(mark: TextMark): Boolean = mark match
    case StandardMarks.Strong | StandardMarks.Emphasis | StandardMarks.Underline |
        StandardMarks.Strike | StandardMarks.InlineCode | AllCaps | SmallCaps | Hidden | NoProof =>
      true
    case _: MarkOff | _: FontFamily | _: FontSize | _: TextColor | _: Highlight |
        _: VerticalPosition | _: CharacterSpacing | _: Language | _: UnderlineStyle |
        _: CharacterStyle =>
      true
    case _ => false

  private def language(tag: String): Attributes =
    val parts   = tag.split("-").toVector
    val primary = parts.head
    val region  =
      parts.drop(1).find(part => part.length == 2 || (part.length == 3 && part.forall(_.isDigit)))
    val simple = parts.length == 1 || (parts.length == 2 && region.isDefined)
    Vector(fo("language") -> primary, fo("country") -> region.getOrElse("none")) ++
      Option.when(!simple)(style("rfc-language-tag") -> tag)

  private def underline(kind: UnderlineKind, colour: Color): Attributes =
    val (line, kindType, width) = kind match
      case UnderlineKind.Double          => ("solid", "double", "auto")
      case UnderlineKind.Thick           => ("solid", "single", "bold")
      case UnderlineKind.Dotted          => ("dotted", "single", "auto")
      case UnderlineKind.DottedHeavy     => ("dotted", "single", "bold")
      case UnderlineKind.Dash            => ("dash", "single", "auto")
      case UnderlineKind.DashedHeavy     => ("dash", "single", "bold")
      case UnderlineKind.DashLong        => ("long-dash", "single", "auto")
      case UnderlineKind.DashLongHeavy   => ("long-dash", "single", "bold")
      case UnderlineKind.DotDash         => ("dot-dash", "single", "auto")
      case UnderlineKind.DashDotHeavy    => ("dot-dash", "single", "bold")
      case UnderlineKind.DotDotDash      => ("dot-dot-dash", "single", "auto")
      case UnderlineKind.DashDotDotHeavy => ("dot-dot-dash", "single", "bold")
      case UnderlineKind.Wave            => ("wave", "single", "auto")
      case UnderlineKind.WavyHeavy       => ("wave", "single", "bold")
      case UnderlineKind.WavyDouble      => ("wave", "double", "auto")
      case _                             => ("solid", "single", "auto")
    Vector(
      style("text-underline-style") -> line,
      style("text-underline-width") -> width,
      style("text-underline-color") -> (colour match
        case rgb: Color.Rgb => color(rgb)
        case Color.Auto     => "font-color")
    ) ++ Option.when(kindType == "double")(style("text-underline-type") -> "double") ++
      Option.when(kind == UnderlineKind.Words)(style("text-underline-mode") -> "skip-white-space")

  /** The marks of `style:text-properties`; `fonts` names a declared font's family. */
  def readText(element: XElem, fonts: String => Option[String]): Vector[TextMark] =
    def at(name: XName) = element.attr(name)
    val weight          = at(fo("font-weight")).flatMap {
      case "bold"   => Some(true)
      case "normal" => Some(false)
      case number   => number.toIntOption.map(_ >= 600)
    }
    val italic = at(fo("font-style")).flatMap {
      case "italic" | "oblique" => Some(true)
      case "normal"             => Some(false)
      case _                    => None
    }
    val underlined = at(style("text-underline-style")).map { line =>
      if line == "none" then Vector(MarkOff(StandardMarks.Underline.markId))
      else
        val double = at(style("text-underline-type")).contains("double")
        val bold   = at(style("text-underline-width")).exists(width =>
          width == "bold" || width == "thick" || width == "medium"
        )
        val words = at(style("text-underline-mode")).contains("skip-white-space")
        val kind  = line match
          case "dotted"    => if bold then UnderlineKind.DottedHeavy else UnderlineKind.Dotted
          case "dash"      => if bold then UnderlineKind.DashedHeavy else UnderlineKind.Dash
          case "long-dash" => if bold then UnderlineKind.DashLongHeavy else UnderlineKind.DashLong
          case "dot-dash"  => if bold then UnderlineKind.DashDotHeavy else UnderlineKind.DotDash
          case "dot-dot-dash" =>
            if bold then UnderlineKind.DashDotDotHeavy else UnderlineKind.DotDotDash
          case "wave" =>
            if double then UnderlineKind.WavyDouble
            else if bold then UnderlineKind.WavyHeavy
            else UnderlineKind.Wave
          case _ =>
            if double then UnderlineKind.Double
            else if bold then UnderlineKind.Thick
            else if words then UnderlineKind.Words
            else UnderlineKind.Single
        val colour = at(style("text-underline-color")).flatMap(parseColor).getOrElse(Color.Auto)
        Vector(StandardMarks.Underline) ++
          Option.when(kind != UnderlineKind.Single || colour != Color.Auto)(
            UnderlineStyle(kind, colour)
          )
    }
    val struck = at(style("text-line-through-style")).map(line =>
      if line == "none" then MarkOff(StandardMarks.Strike.markId) else StandardMarks.Strike
    )
    def fontOf(local: String) =
      at(style(local)).map(name => fonts(name).getOrElse(name)).filter(FontName.isValid)
    def family(value: String): Option[String] =
      value
        .split(",")
        .headOption
        .map(_.trim.stripPrefix("'").stripSuffix("'").stripPrefix("\"").stripSuffix("\""))
        .filter(FontName.isValid)
    val font = fontOf("font-name").orElse(at(fo("font-family")).flatMap(family)).map { name =>
      FontFamily(
        FontName(
          name,
          fontOf("font-name-asian")
            .orElse(at(style("font-family-asian")).flatMap(family))
            .filter(_ != name),
          fontOf("font-name-complex")
            .orElse(at(style("font-family-complex")).flatMap(family))
            .filter(_ != name)
        )
      )
    }
    val size   = at(fo("font-size")).flatMap(parseLength).filter(_.toEmu > 0).map(FontSize(_))
    val colour =
      if at(style("use-window-font-color")).contains("true") then Some(TextColor(Color.Auto))
      else at(fo("color")).flatMap(parseColor).map(TextColor(_))
    val highlight = at(fo("background-color")).flatMap {
      case "transparent" => Some(Highlight(Color.Auto))
      case other         => parseColor(other).map(Highlight(_))
    }
    val position = at(style("text-position")).flatMap { value =>
      val first = value.trim.split("\\s+").headOption.getOrElse("")
      first match
        case "super" => Some(VerticalPosition(Script.Superscript))
        case "sub"   => Some(VerticalPosition(Script.Subscript))
        case other   =>
          parsePercent(other).flatMap(percent =>
            if percent > 0 then Some(VerticalPosition(Script.Superscript))
            else if percent < 0 then Some(VerticalPosition(Script.Subscript))
            else None
          )
    }
    val spacing = at(fo("letter-spacing")).flatMap(parseLength).map(CharacterSpacing(_))
    val lang    = at(style("rfc-language-tag"))
      .flatMap(LanguageTag.parse)
      .orElse(at(fo("language")).filter(code => code != "zxx" && code != "none").flatMap { code =>
        val country = at(fo("country")).filter(found => found != "none" && found.nonEmpty)
        LanguageTag.parse(country.fold(code)(found => s"$code-$found"))
      })
      .map(Language(_))
    val noProof = Option.when(at(fo("language")).contains("zxx"))(NoProof)
    val caps    = at(fo("text-transform")).collect {
      case "uppercase" => AllCaps
      case "none"      => MarkOff(AllCaps.markId)
    }
    val small = at(fo("font-variant")).collect {
      case "small-caps" => SmallCaps
      case "normal"     => MarkOff(SmallCaps.markId)
    }
    val hidden = at(text("display")).collect {
      case "none" => Hidden
      case "true" => MarkOff(Hidden.markId)
    }
    Vector(
      weight.map(on => if on then StandardMarks.Strong else MarkOff(StandardMarks.Strong.markId)),
      italic.map(on =>
        if on then StandardMarks.Emphasis else MarkOff(StandardMarks.Emphasis.markId)
      )
    ).flatten ++ underlined.getOrElse(Vector.empty) ++
      Vector(
        struck,
        font,
        size,
        colour,
        highlight,
        position,
        spacing,
        lang,
        noProof,
        caps,
        small,
        hidden
      ).flatten

  /** Whether a paragraph's text-properties say it is not hyphenated (`fo:hyphenate`). */
  def readHyphenate(element: XElem): Option[SuppressHyphenation] =
    element.attr(fo("hyphenate")).flatMap(parseBoolean).map(on => SuppressHyphenation(!on))
