package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.{XAttr, XElem, XName, XNode, XText}
import ember.editor.format.*

/** The vocabulary of OpenDocument that the mapping speaks (OASIS OpenDocument 1.3, part 3): the
  * namespaces, the names of the package's files, and the values of lengths, colours and names.
  */
private[odt] object Odf:

  val Office   = "urn:oasis:names:tc:opendocument:xmlns:office:1.0"
  val Style    = "urn:oasis:names:tc:opendocument:xmlns:style:1.0"
  val Text     = "urn:oasis:names:tc:opendocument:xmlns:text:1.0"
  val Table    = "urn:oasis:names:tc:opendocument:xmlns:table:1.0"
  val Draw     = "urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
  val Fo       = "urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"
  val XLink    = "http://www.w3.org/1999/xlink"
  val Dc       = "http://purl.org/dc/elements/1.1/"
  val Meta     = "urn:oasis:names:tc:opendocument:xmlns:meta:1.0"
  val Svg      = "urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0"
  val Config   = "urn:oasis:names:tc:opendocument:xmlns:config:1.0"
  val Manifest = "urn:oasis:names:tc:opendocument:xmlns:manifest:1.0"
  val Loext    = "urn:org:documentfoundation:names:experimental:office:xmlns:loext:1.0"
  val Number   = "urn:oasis:names:tc:opendocument:xmlns:datastyle:1.0"

  /** The prefixes the export declares, as LibreOffice writes them. */
  val prefixes: Vector[(String, String)] = Vector(
    "office" -> Office,
    "style"  -> Style,
    "text"   -> Text,
    "table"  -> Table,
    "draw"   -> Draw,
    "fo"     -> Fo,
    "xlink"  -> XLink,
    "dc"     -> Dc,
    "meta"   -> Meta,
    "svg"    -> Svg,
    "config" -> Config,
    "number" -> Number,
    "loext"  -> Loext
  )

  /** The version the export writes. */
  val Version = "1.3"

  /** The media type of a text document and of a text template: the content of `mimetype`. */
  val TextType     = "application/vnd.oasis.opendocument.text"
  val TemplateType = "application/vnd.oasis.opendocument.text-template"

  def office(local: String): XName   = XName(Office, local)
  def style(local: String): XName    = XName(Style, local)
  def text(local: String): XName     = XName(Text, local)
  def table(local: String): XName    = XName(Table, local)
  def draw(local: String): XName     = XName(Draw, local)
  def fo(local: String): XName       = XName(Fo, local)
  def xlink(local: String): XName    = XName(XLink, local)
  def dc(local: String): XName       = XName(Dc, local)
  def meta(local: String): XName     = XName(Meta, local)
  def svg(local: String): XName      = XName(Svg, local)
  def config(local: String): XName   = XName(Config, local)
  def manifest(local: String): XName = XName(Manifest, local)
  def loext(local: String): XName    = XName(Loext, local)
  def number(local: String): XName   = XName(Number, local)

  /** An element with attributes, the empty values left out and a later value of a name taking the
    * place of an earlier one, and children.
    */
  def element(name: XName, attributes: (XName, String)*)(children: XNode*): XElem =
    XElem(
      name,
      attributes.reverse
        .distinctBy(_._1)
        .reverse
        .collect { case (key, value) if value.nonEmpty => XAttr(key, value) }
        .toVector,
      children.toVector
    )

  def textNode(value: String): XText = XText(value)

  // -------------------------------------------------------------------------------------------
  // Lengths
  // -------------------------------------------------------------------------------------------

  /** A length as OpenDocument writes one: in the unit that says it exactly where there is one
    * (points for points and twips, millimetres, centimetres, inches), else in points to four
    * places. A round trip through the file keeps a length of Word's units as it was.
    */
  def length(value: Length): String =
    val emu = value.toEmu.toLong
    if emu == 0 then "0cm"
    else if emu % 914400 == 0 then s"${emu / 914400}in"
    else if emu % 360000 == 0 then s"${emu / 360000}cm"
    else if emu % 36000 == 0 then s"${emu / 36000}mm"
    else if emu % 635 == 0 then decimal(emu * 100 / 12700, 2) + "pt"
    else decimal(math.round(emu.toDouble * 10000 / 12700), 4) + "pt"

  /** `units` hundredths (`places` 2) or ten-thousandths (4) as a decimal without trailing zeros. */
  private def decimal(units: Long, places: Int): String =
    val scale    = if places == 2 then 100L else 10000L
    val sign     = if units < 0 then "-" else ""
    val absolute = math.abs(units)
    val whole    = absolute / scale
    val fraction = absolute % scale
    if fraction == 0 then s"$sign$whole"
    else
      val padded = ("0" * (places - fraction.toString.length)) + fraction.toString
      s"$sign$whole.${padded.reverse.dropWhile(_ == '0').reverse}"

  private val units: Map[String, Double] = Map(
    "in" -> 914400.0,
    "cm" -> 360000.0,
    "mm" -> 36000.0,
    "pt" -> 12700.0,
    "pc" -> 152400.0,
    "px" -> 9525.0
  )

  /** A length of OpenDocument (`2.5cm`, `-0.5in`, `12pt`), or `None` for anything else, a
    * percentage too.
    */
  def parseLength(value: String): Option[Length] =
    val trimmed = value.trim
    val unit    = trimmed.reverse.takeWhile(_.isLetter).reverse
    units.get(Ascii.lower(unit)).flatMap { per =>
      trimmed.dropRight(unit.length).toDoubleOption.filter(!_.isNaN).flatMap { number =>
        val emu = math.rint(number * per)
        Option.when(math.abs(emu) <= Int.MaxValue)(Length.emu(emu.toInt))
      }
    }

  /** A percentage (`115%`) as a number, or `None`. */
  def parsePercent(value: String): Option[Double] =
    val trimmed = value.trim
    Option
      .when(trimmed.endsWith("%"))(trimmed.dropRight(1).trim.toDoubleOption)
      .flatten
      .filter(!_.isNaN)

  // -------------------------------------------------------------------------------------------
  // Colours
  // -------------------------------------------------------------------------------------------

  def color(value: Color.Rgb): String = value.hex

  def parseColor(value: String): Option[Color.Rgb] =
    if value.startsWith("#") then Color.parseHex(value) else None

  // -------------------------------------------------------------------------------------------
  // Names
  // -------------------------------------------------------------------------------------------

  private def nameStart(c: Char): Boolean = c.isLetter || c == '_'
  private def nameChar(c: Char): Boolean  =
    c.isLetterOrDigit || c == '_' || c == '-' || c == '.'

  /** A style's key as the name of a style of OpenDocument, an XML name without a colon: a character
    * a name cannot hold written as LibreOffice writes a space, `_20_`, its code in hexadecimal
    * between two underscores. An underscore stays itself, so that `Heading_20_1` reads back.
    */
  def styleName(id: StyleId): String =
    val value = id.value
    val out   = new java.lang.StringBuilder
    value.indices.foreach { index =>
      val c  = value.charAt(index)
      val ok = if index == 0 then nameStart(c) else nameChar(c)
      if ok then out.append(c)
      else out.append('_').append(Integer.toHexString(c.toInt)).append('_')
    }
    out.toString

  /** The key of a style of OpenDocument's name: the name itself, as Ember keeps the names it reads
    * (`Text_20_body`), so that a document goes back with the names it came with.
    */
  def styleId(name: String): Option[StyleId] = StyleId.parse(name)

  /** A boolean of OpenDocument. */
  def parseBoolean(value: String): Option[Boolean] = value.trim match
    case "true"  => Some(true)
    case "false" => Some(false)
    case _       => None

  /** Case mapping of ASCII letters only, as `ember-docx` compares names. */
  object Ascii:
    def lower(value: String): String =
      value.map(c => if c >= 'A' && c <= 'Z' then (c + 32).toChar else c)

  // -------------------------------------------------------------------------------------------
  // Built-in names
  // -------------------------------------------------------------------------------------------

  /** LibreOffice's default paragraph style, which Word's "Normal" is (D-WL254). */
  val Standard = "Standard"

  /** LibreOffice's graphic styles of pictures and of frames, which inline frames are based on
    * (D-WL251).
    */
  val Graphics = "Graphics"
  val Frame    = "Frame"

  /** The name a list style shows: not LibreOffice's name of its chapter numbering, which
    * LibreOffice would take the list style for, numbering the headings with it.
    */
  def listDisplayName(name: String): String =
    if name.trim.equalsIgnoreCase("Outline") then s"$name list" else name

  def frameStyles: Vector[XElem] =
    def placed(name: String, relation: String) =
      element(style("style"), style("name") -> name, style("family") -> "graphic")(
        element(
          style("graphic-properties"),
          text("anchor-type") -> "paragraph",
          svg("x")            -> "0cm",
          svg("y")            -> "0cm",
          style("wrap")       -> (if name == Graphics then "dynamic" else "parallel"),
          style("number-wrapped-paragraphs") -> "no-limit",
          style("wrap-contour")              -> "false",
          style("vertical-pos")              -> "top",
          style("vertical-rel")              -> relation,
          style("horizontal-pos")            -> "center",
          style("horizontal-rel")            -> relation
        )()
      )
    Vector(placed(Graphics, "paragraph"), placed(Frame, "paragraph-content"))

  /** LibreOffice's heading styles, `Heading_20_1` to `Heading_20_9`, which Word's `Heading1` to
    * `Heading9` are.
    */
  def heading(level: Int): String = s"Heading_20_$level"

  /** The level of one of LibreOffice's heading styles. */
  def headingLevel(name: String): Option[Int] =
    if name.startsWith("Heading_20_") then
      name.substring("Heading_20_".length).toIntOption.filter(level => level >= 1 && level <= 9)
    else None

  // -------------------------------------------------------------------------------------------
  // Date patterns
  // -------------------------------------------------------------------------------------------

  /** A piece of a date and time pattern: a part of the date or the time, or literal text. */
  enum DatePart:
    case Day(long: Boolean)
    case Weekday(long: Boolean)
    case Month(long: Boolean, textual: Boolean)
    case Year(long: Boolean)
    case Hours(long: Boolean)
    case Minutes(long: Boolean)
    case Seconds(long: Boolean)
    case AmPm
    case Literal(text: String)

  /** Word's date and time picture (`\@ "dd.MM.yyyy"`) in its parts; what it does not know is text.
    */
  def dateParts(pattern: String): Vector[DatePart] =
    val out           = Vector.newBuilder[DatePart]
    val literal       = new java.lang.StringBuilder
    def flush(): Unit =
      if literal.length > 0 then
        out += DatePart.Literal(literal.toString)
        literal.setLength(0)
    def part(value: DatePart): Unit =
      flush()
      out += value
    var at = 0
    while at < pattern.length do
      val c   = pattern.charAt(at)
      var run = 1
      while at + run < pattern.length && pattern.charAt(at + run) == c do run += 1
      c match
        case '\'' =>
          val end = pattern.indexOf('\'', at + 1)
          val to  = if end < 0 then pattern.length else end
          literal.append(pattern.substring(at + 1, to))
          at = to + 1
        case 'd' | 'D' =>
          part(if run >= 3 then DatePart.Weekday(run >= 4) else DatePart.Day(run >= 2))
          at += run
        case 'M' =>
          part(DatePart.Month(run == 2 || run >= 4, run >= 3))
          at += run
        case 'y' | 'Y' =>
          part(DatePart.Year(run >= 3))
          at += run
        case 'h' | 'H' =>
          part(DatePart.Hours(run >= 2))
          at += run
        case 'm' =>
          part(DatePart.Minutes(run >= 2))
          at += run
        case 's' | 'S' =>
          part(DatePart.Seconds(run >= 2))
          at += run
        case 'a' | 'A' if pattern.regionMatches(true, at, "am/pm", 0, 5) =>
          part(DatePart.AmPm)
          at += 5
        case other =>
          literal.append(other)
          at += 1
    flush()
    out.result()

  /** Whether a picture counts its hours from 1 to 12: `h` with an AM/PM. */
  def twelveHours(pattern: String): Boolean =
    pattern.contains('h') && dateParts(pattern).contains(DatePart.AmPm)

  /** The parts as Word's picture again. */
  def datePattern(parts: Vector[DatePart], twelve: Boolean): String =
    parts.map {
      case DatePart.Day(long)            => if long then "dd" else "d"
      case DatePart.Weekday(long)        => if long then "dddd" else "ddd"
      case DatePart.Month(long, textual) =>
        if textual then (if long then "MMMM" else "MMM") else if long then "MM" else "M"
      case DatePart.Year(long)  => if long then "yyyy" else "yy"
      case DatePart.Hours(long) =>
        if twelve then (if long then "hh" else "h") else if long then "HH" else "H"
      case DatePart.Minutes(long) => if long then "mm" else "m"
      case DatePart.Seconds(long) => if long then "ss" else "s"
      case DatePart.AmPm          => "AM/PM"
      case DatePart.Literal(text) =>
        if text.exists(_.isLetter) || text.contains('\'') then s"'${text.replace("'", "")}'"
        else text
    }.mkString
