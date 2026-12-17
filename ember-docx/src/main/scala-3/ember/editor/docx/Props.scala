package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.StandardMarks
import ember.editor.section.SuppressLineNumbers

/** The values of WordprocessingML's simple types (ECMA-376 part 1, 17.18 and 22.9). */
private[docx] object Values:

  /** `0xRRGGBB` of six hex digits. */
  def hex(value: String): Option[Int] =
    Option.when(value.length == 6 && value.forall(c => Character.digit(c, 16) >= 0))(
      Integer.parseInt(value, 16)
    )

  /** Six upper-case hex digits, as Word writes a colour. */
  def hexText(value: Int): String =
    val digits = "0123456789ABCDEF"
    (20 to 0 by -4).map(shift => digits.charAt((value >> shift) & 0xf)).mkString

  /** ST_OnOff: absent is on. */
  def onOff(value: Option[String]): Boolean = value match
    case None       => true
    case Some(text) =>
      Ascii.lower(text.trim) match
        case "false" | "0" | "off" => false
        case _                     => true

  private val units: Map[String, Double] = Map(
    "mm" -> Length.PerMillimetre.toDouble,
    "cm" -> Length.PerMillimetre * 10.0,
    "in" -> Length.PerInch.toDouble,
    "pt" -> Length.PerPoint.toDouble,
    "pc" -> Length.PerPoint * 12.0,
    "pi" -> Length.PerPoint * 12.0
  )

  /** A number, or a universal measure (`12.5pt`), as a length; a bare number counts in `perUnit`
    * EMU.
    */
  def measure(value: String, perUnit: Double): Option[Length] =
    val text          = value.trim
    val unit          = if text.length > 2 then units.get(Ascii.lower(text.takeRight(2))) else None
    val (number, per) = unit match
      case Some(scale) => (text.dropRight(2), scale)
      case None        => (text, perUnit)
    number.toDoubleOption
      .filter(n => !n.isNaN && !n.isInfinite)
      .flatMap(n => Length.ofUnits(n * per, 1))

  def twips(value: String): Option[Length]        = measure(value, Length.PerTwip)
  def halfPoints(value: String): Option[Length]   = measure(value, Length.PerPoint / 2.0)
  def eighthPoints(value: String): Option[Length] = measure(value, Length.PerPoint / 8.0)
  def points(value: String): Option[Length]       = measure(value, Length.PerPoint)

  def int(value: String): Option[Int] = value.trim.toIntOption

  private def count(length: Length, per: Double): String =
    math.round(length.toEmu / per).toString

  def twipsText(length: Length): String        = count(length, Length.PerTwip)
  def halfPointsText(length: Length): String   = count(length, Length.PerPoint / 2.0)
  def eighthPointsText(length: Length): String = count(length, Length.PerPoint / 8.0)
  def pointsText(length: Length): String       = count(length, Length.PerPoint)

  /** `camelCase` of an enum case: `ThinThickSmallGap` is `thinThickSmallGap`. */
  def camel(name: String): String = name.head.toLower.toString + name.tail

  /** The case of `values` that a WordprocessingML token names. */
  def token[E](values: Array[E], text: String): Option[E] =
    values.find(value => camel(value.toString) == text)

/** One element of `w:rPr` or `w:pPr` that Ember maps to values of type `V`, marks or properties
  * (docs/WORD-LEVEL-PLAN.md, 5.10, D-WL132).
  *
  * The export writes an element of the file back as it was while the values the element gives are
  * the values the node still has, so that what Ember does not model of it (a theme link, a twin
  * attribute) survives; an element whose values changed is written from the values, keeping the
  * attributes of the old one it does not own.
  */
private[docx] trait Field[V]:

  /** The local name in the WordprocessingML namespace. */
  def local: String

  /** Whether a value is one this element gives. */
  def owns(value: V): Boolean

  /** The values the element gives; none for a value Ember does not model. */
  def read(element: XElem): Vector[V]

  /** The element for `values`, all owned, `None` for none; `original` is the element the file had.
    */
  def write(values: Vector[V], original: Option[XElem]): Option[XElem]

private[docx] object Field:

  def element(local: String, attributes: (String, String)*): XElem =
    XElem(Wml.w(local), attributes.toVector.map((name, value) => XAttr(Wml.w(name), value)))

  /** `element` with the attributes of `original` that are not in `replaced` and not among the
    * attributes it sets.
    */
  def keeping(element: XElem, original: Option[XElem], replaced: Set[String]): XElem =
    original.fold(element) { old =>
      val own  = element.attributes.map(_.name).toSet
      val kept = old.attributes.filterNot(attribute =>
        own(attribute.name) || (attribute.name.namespace == Wml.W && replaced(attribute.name.local))
      )
      element.copy(attributes = element.attributes ++ kept, children = old.children)
    }

  def value(element: XElem): Option[String] = element.attr(Wml.w("val"))

  /** A toggle or a switch: `<w:b/>` is the mark, `<w:b w:val="0"/>` its "off". */
  def presence(name: String, mark: TextMark): Field[TextMark] = new Field[TextMark]:
    val local                 = name
    def owns(value: TextMark) = value == mark || value == MarkOff(mark.markId)
    def read(element: XElem)  =
      Vector(if Values.onOff(value(element)) then mark else MarkOff(mark.markId))
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values.headOption.map { value =>
        if value == mark then Field.element(local) else Field.element(local, "val" -> "0")
      }

  /** A switch of a paragraph: `<w:keepNext/>` is on, with `w:val="0"` off. */
  def switch[P <: FormatProperty](
      name: String,
      key: FormatPropertyType[P],
      make: Boolean => P,
      on: P => Boolean
  ): Field[FormatProperty] =
    new Field[FormatProperty]:
      val local                       = name
      def owns(value: FormatProperty) = value.propertyId == key.propertyId
      def read(element: XElem)        = Vector(make(Values.onOff(value(element))))
      def write(values: Vector[FormatProperty], original: Option[XElem]) =
        values.flatMap(key.project).headOption.map { property =>
          if on(property) then Field.element(local) else Field.element(local, "val" -> "0")
        }

  /** Merges the elements of `original` with what `values` say now, in `order` (D-WL132). Returns
    * the children and the values no field owns.
    */
  def merge[V](
      original: Vector[XElem],
      values: Vector[V],
      fields: Vector[Field[V]],
      order: Map[String, Int]
  ): (Vector[XElem], Vector[V]) =
    val byLocal = fields.map(field => field.local -> field).toMap
    val done    = scala.collection.mutable.HashSet.empty[String]
    val out     = Vector.newBuilder[XElem]
    original.foreach { child =>
      val field = if child.name.namespace == Wml.W then byLocal.get(child.name.local) else None
      field match
        case None                             => out += child
        case Some(found) if done(found.local) => () // a second of a kind: the first stands
        case Some(found)                      =>
          done += found.local
          val now = values.filter(found.owns)
          if found.read(child).toSet == now.toSet then out += child
          else found.write(now, Some(child)).foreach(out += _)
    }
    fields.filterNot(field => done(field.local)).foreach { field =>
      val now = values.filter(field.owns)
      if now.nonEmpty then field.write(now, None).foreach(out += _)
    }
    val unowned = values.filterNot(value => fields.exists(_.owns(value)))
    val last    = order.size
    val sorted  = out.result().zipWithIndex.sortBy { (element, index) =>
      val rank =
        if element.name.namespace == Wml.W then order.getOrElse(element.name.local, last) else last
      (rank, index)
    }
    (sorted.map(_._1), unowned)

/** Run and paragraph properties: `w:rPr` to marks and `w:pPr` to properties, and back
  * (docs/WORD-LEVEL-PLAN.md, appendix B; D-WL132).
  */
private[docx] final class Props(theme: Theme):

  import Field.{element, keeping, presence, switch, value}

  // -------------------------------------------------------------------------------------------
  // Colours
  // -------------------------------------------------------------------------------------------

  private def byte(text: Option[String]): Int =
    text
      .flatMap(t => Option.when(t.length == 2)(t))
      .flatMap(t => scala.util.Try(Integer.parseInt(t, 16)).toOption)
      .getOrElse(0)

  /** A colour with a theme link: the theme's value where it has the slot, else the RGB beside it.
    */
  def color(
      rgb: Option[String],
      slot: Option[String],
      tint: Option[String],
      shade: Option[String]
  ): Option[Color] =
    val link = slot.filter(_.nonEmpty).flatMap { name =>
      val (t, s) = (byte(tint), byte(shade))
      scala.util.Try(ThemeColor(name, t, s)).toOption.map(link => (link, theme.color(name, t, s)))
    }
    rgb.map(Ascii.lower) match
      case Some("auto") if link.isEmpty => Some(Color.Auto)
      case written                      =>
        val fallback = written.flatMap(Values.hex)
        link match
          case Some((theme, resolved)) =>
            resolved.orElse(fallback).map(value => Color.Rgb(value, Some(theme)))
          case None => fallback.map(Color.Rgb(_))

  def colorAttributes(color: Color, prefix: String): Vector[(String, String)] = color match
    case Color.Auto             => Vector(prefix -> "auto")
    case Color.Rgb(value, link) =>
      val themed = if prefix == "val" then "themeColor" else "theme" + prefix.capitalize
      Vector(prefix -> Values.hexText(value)) ++ link.toVector.flatMap { theme =>
        Vector(themed -> theme.slot) ++
          Option.when(theme.tint > 0)(
            (themed.replace("Color", "") + "Tint") -> Values.hexText(theme.tint).takeRight(2)
          ) ++
          Option.when(theme.shade > 0)(
            (themed.replace("Color", "") + "Shade") -> Values.hexText(theme.shade).takeRight(2)
          )
      }

  // -------------------------------------------------------------------------------------------
  // Run properties
  // -------------------------------------------------------------------------------------------

  private val highlights: Vector[(String, Int)] = Vector(
    "black"       -> 0x000000,
    "blue"        -> 0x0000ff,
    "cyan"        -> 0x00ffff,
    "green"       -> 0x00ff00,
    "magenta"     -> 0xff00ff,
    "red"         -> 0xff0000,
    "yellow"      -> 0xffff00,
    "white"       -> 0xffffff,
    "darkBlue"    -> 0x000080,
    "darkCyan"    -> 0x008080,
    "darkGreen"   -> 0x008000,
    "darkMagenta" -> 0x800080,
    "darkRed"     -> 0x800000,
    "darkYellow"  -> 0x808000,
    "darkGray"    -> 0x808080,
    "lightGray"   -> 0xc0c0c0
  )

  /** The name of the highlight nearest to a colour: Word's highlights are sixteen names. */
  def highlightName(rgb: Int): String =
    def distance(other: Int) =
      val dr = ((rgb >> 16) & 0xff) - ((other >> 16) & 0xff)
      val dg = ((rgb >> 8) & 0xff) - ((other >> 8) & 0xff)
      val db = (rgb & 0xff) - (other & 0xff)
      dr * dr + dg * dg + db * db
    highlights.minBy((_, value) => distance(value))._1

  private val styleField: Field[TextMark] = new Field[TextMark]:
    val local                 = "rStyle"
    def owns(value: TextMark) = value.markId == CharacterStyle.markId
    def read(e: XElem)        = value(e).flatMap(StyleId.parse).map(CharacterStyle(_)).toVector
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values
        .flatMap(CharacterStyle.project)
        .headOption
        .map(style => element(local, "val" -> style.style.value))

  private def font(e: XElem, plain: String, themed: String): Option[String] =
    e.attr(Wml.w(plain))
      .filter(FontName.isValid)
      .orElse(e.attr(Wml.w(themed)).flatMap(theme.font))

  /** The font of a `w:sym` in a run with this `w:rFonts`: the symbol's font for the Latin text, the
    * run's own for East Asian and complex script, as the run's font family would have them.
    */
  def symbolFont(name: String, rFonts: Option[XElem]): FontFamily =
    FontFamily(
      FontName(
        name,
        rFonts.flatMap(font(_, "eastAsia", "eastAsiaTheme")),
        rFonts.flatMap(font(_, "cs", "cstheme"))
      )
    )

  /** `rPr` as the export writes it for the text of a `w:sym` in `family`: its `w:rFonts` the
    * family's, keeping what the run's own had besides, the other properties as they are.
    */
  def withSymbolFont(rPr: XElem, family: FontFamily): XElem =
    val fonts  = Wml.w("rFonts")
    val others = rPr.children.filter {
      case child: XElem => child.name != fonts
      case _            => true
    }
    val now = fontsField.write(
      Vector(family),
      rPr.children.collectFirst {
        case child: XElem if child.name == fonts => child
      }
    )
    rPr.copy(children = Props.sorted(others ++ now.toVector, Props.runOrder))

  private val fontsField: Field[TextMark] = new Field[TextMark]:
    val local                 = "rFonts"
    def owns(value: TextMark) = value.markId == FontFamily.markId
    def read(e: XElem)        =
      val latin = font(e, "ascii", "asciiTheme").orElse(font(e, "hAnsi", "hAnsiTheme"))
      latin
        .map(name =>
          FontFamily(FontName(name, font(e, "eastAsia", "eastAsiaTheme"), font(e, "cs", "cstheme")))
        )
        .toVector
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values.flatMap(FontFamily.project).headOption.map { family =>
        val font = family.font
        val own  = Vector("ascii" -> font.name, "hAnsi" -> font.name) ++
          font.eastAsian.map("eastAsia" -> _) ++ font.complex.map("cs" -> _)
        keeping(
          element(local, own*),
          original,
          Set("asciiTheme", "hAnsiTheme") ++
            Option.when(font.eastAsian.isDefined)("eastAsiaTheme") ++
            Option.when(font.complex.isDefined)("cstheme")
        )
      }

  private val colorField: Field[TextMark] = new Field[TextMark]:
    val local                 = "color"
    def owns(value: TextMark) = value.markId == TextColor.markId
    def read(e: XElem)        =
      color(
        value(e),
        e.attr(Wml.w("themeColor")),
        e.attr(Wml.w("themeTint")),
        e.attr(Wml.w("themeShade"))
      )
        .map(TextColor(_))
        .toVector
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values
        .flatMap(TextColor.project)
        .headOption
        .map(text => element(local, colorAttributes(text.color, "val")*))

  private val spacingField: Field[TextMark] = new Field[TextMark]:
    val local                 = "spacing"
    def owns(value: TextMark) = value.markId == CharacterSpacing.markId
    def read(e: XElem)        = value(e).flatMap(Values.twips).map(CharacterSpacing(_)).toVector
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values
        .flatMap(CharacterSpacing.project)
        .headOption
        .map(spacing => element(local, "val" -> Values.twipsText(spacing.spacing)))

  private val sizeField: Field[TextMark] = new Field[TextMark]:
    val local                 = "sz"
    def owns(value: TextMark) = value.markId == FontSize.markId
    def read(e: XElem)        =
      value(e).flatMap(Values.halfPoints).filter(_.toEmu > 0).map(FontSize(_)).toVector
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values
        .flatMap(FontSize.project)
        .headOption
        .map(size => element(local, "val" -> Values.halfPointsText(size.size)))

  private val highlightField: Field[TextMark] = new Field[TextMark]:
    val local                 = "highlight"
    def owns(value: TextMark) =
      value.markId == Highlight.markId || value == MarkOff(Highlight.markId)
    // A run cannot switch a valued mark off (F-WL5-12): "none" stays in the extras, as written.
    def read(e: XElem) = value(e) match
      case Some("none") => Vector.empty
      case Some(name)   =>
        highlights.find(_._1 == name).map((_, rgb) => Highlight(Color.Rgb(rgb))).toVector
      case None => Vector.empty
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values.headOption.map {
        case Highlight(Color.Rgb(rgb, _)) => element(local, "val" -> highlightName(rgb))
        case _                            => element(local, "val" -> "none")
      }

  private val underlineField: Field[TextMark] = new Field[TextMark]:
    val local                 = "u"
    def owns(value: TextMark) =
      value == StandardMarks.Underline || value == MarkOff(StandardMarks.Underline.markId) ||
        value.markId == UnderlineStyle.markId
    def read(e: XElem) =
      value(e).getOrElse("single") match
        case "none" => Vector(MarkOff(StandardMarks.Underline.markId))
        case name   =>
          val kind  = Values.token(UnderlineKind.values, name)
          val color = this.color(e)
          kind match
            case None                                              => Vector.empty
            case Some(UnderlineKind.Single) if color == Color.Auto =>
              Vector(StandardMarks.Underline)
            case Some(found) => Vector(StandardMarks.Underline, UnderlineStyle(found, color))
    private def color(e: XElem): Color =
      Props.this
        .color(
          e.attr(Wml.w("color")),
          e.attr(Wml.w("themeColor")),
          e.attr(Wml.w("themeTint")),
          e.attr(Wml.w("themeShade"))
        )
        .getOrElse(Color.Auto)
    def write(values: Vector[TextMark], original: Option[XElem]) =
      if values.contains(MarkOff(StandardMarks.Underline.markId)) then
        Some(element(local, "val" -> "none"))
      else if !values.contains(StandardMarks.Underline) then None
      else
        val style = values.flatMap(UnderlineStyle.project).headOption
        val kind  = style.fold(UnderlineKind.Single)(_.kind)
        val tint  = style.fold(Vector.empty[(String, String)])(found =>
          if found.color == Color.Auto then Vector.empty else colorAttributes(found.color, "color")
        )
        Some(element(local, (Vector("val" -> Values.camel(kind.toString)) ++ tint)*))

  private val vertAlignField: Field[TextMark] = new Field[TextMark]:
    val local                 = "vertAlign"
    def owns(value: TextMark) =
      value.markId == VerticalPosition.markId || value == MarkOff(VerticalPosition.markId)
    def read(e: XElem) = value(e) match
      case Some("superscript") => Vector(VerticalPosition(Script.Superscript))
      case Some("subscript")   => Vector(VerticalPosition(Script.Subscript))
      case _                   => Vector.empty
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values.headOption.map {
        case VerticalPosition(Script.Superscript) => element(local, "val" -> "superscript")
        case VerticalPosition(Script.Subscript)   => element(local, "val" -> "subscript")
        case _                                    => element(local, "val" -> "baseline")
      }

  private val languageField: Field[TextMark] = new Field[TextMark]:
    val local                 = "lang"
    def owns(value: TextMark) = value.markId == Language.markId
    def read(e: XElem)        = value(e).flatMap(LanguageTag.parse).map(Language(_)).toVector
    def write(values: Vector[TextMark], original: Option[XElem]) =
      values
        .flatMap(Language.project)
        .headOption
        .map(language => keeping(element(local, "val" -> language.tag.value), original, Set.empty))

  /** The run properties Ember maps, in the order of CT_RPr. */
  val runFields: Vector[Field[TextMark]] = Vector(
    styleField,
    fontsField,
    presence("b", StandardMarks.Strong),
    presence("i", StandardMarks.Emphasis),
    presence("caps", AllCaps),
    presence("smallCaps", SmallCaps),
    presence("strike", StandardMarks.Strike),
    presence("noProof", NoProof),
    presence("vanish", Hidden),
    colorField,
    spacingField,
    sizeField,
    highlightField,
    underlineField,
    vertAlignField,
    languageField
  )

  /** The marks a `w:rPr` gives; of two elements of one kind the first, as the export keeps it. */
  def marks(rPr: Option[XElem]): Vector[TextMark] = Props.values(rPr, runFields)

  /** What a run's extras keep of its `w:rPr`: what the marks do not write again as it is. */
  def runResidue(rPr: XElem): XElem = Props.residue(rPr, runFields, Props.runOrder)

  /** The `w:rPr` for `marks`, merged with the one the file had. Returns it, `None` when empty, and
    * the marks it cannot say.
    */
  def runProperties(
      marks: Vector[TextMark],
      original: Option[XElem]
  ): (Option[XElem], Vector[TextMark]) =
    val (children, unowned) =
      Field.merge(original.toVector.flatMap(_.elements), marks, runFields, Props.runOrder)
    val shell = original.getOrElse(element("rPr"))
    (
      Option.when(children.nonEmpty || shell.attributes.nonEmpty)(shell.copy(children = children)),
      unowned
    )

  // -------------------------------------------------------------------------------------------
  // Paragraph properties
  // -------------------------------------------------------------------------------------------

  private val pStyleField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "pStyle"
    def owns(value: FormatProperty) = value.propertyId == ParagraphStyle.propertyId
    def read(e: XElem) = value(e).flatMap(StyleId.parse).map(ParagraphStyle(_)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values
        .flatMap(ParagraphStyle.project)
        .headOption
        .map(style => element(local, "val" -> style.style.value))

  private val sides: Vector[(String, PropertyId, Border => FormatProperty)] = Vector(
    ("top", BorderTop.propertyId, BorderTop(_)),
    ("left", BorderStart.propertyId, BorderStart(_)),
    ("bottom", BorderBottom.propertyId, BorderBottom(_)),
    ("right", BorderEnd.propertyId, BorderEnd(_)),
    ("between", BorderBetween.propertyId, BorderBetween(_))
  )

  private val sideAliases = Map("start" -> "left", "end" -> "right")

  def border(e: XElem): Option[Border] =
    value(e).flatMap { name =>
      (if name == "none" then Some(BorderStyle.Nil) else Values.token(BorderStyle.values, name))
        .map { style =>
          Border(
            style,
            e.attr(Wml.w("sz"))
              .flatMap(Values.eighthPoints)
              .filterNot(_.isNegative)
              .getOrElse(Length.emu(Length.PerPoint / 2)),
            color(
              e.attr(Wml.w("color")),
              e.attr(Wml.w("themeColor")),
              e.attr(Wml.w("themeTint")),
              e.attr(Wml.w("themeShade"))
            )
              .getOrElse(Color.Auto),
            e.attr(Wml.w("space"))
              .flatMap(Values.points)
              .filterNot(_.isNegative)
              .getOrElse(Length.zero)
          )
        }
    }

  def borderElement(local: String, border: Border): XElem =
    if border.style == BorderStyle.Nil then element(local, "val" -> "nil")
    else
      element(
        local,
        (Vector(
          "val"   -> Values.camel(border.style.toString),
          "sz"    -> Values.eighthPointsText(border.width),
          "space" -> Values.pointsText(border.space)
        ) ++ colorAttributes(border.color, "color"))*
      )

  private def borderValue(property: FormatProperty): Option[Border] = property match
    case BorderTop(border)     => Some(border)
    case BorderBottom(border)  => Some(border)
    case BorderStart(border)   => Some(border)
    case BorderEnd(border)     => Some(border)
    case BorderBetween(border) => Some(border)
    case _                     => None

  private val bordersField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "pBdr"
    def owns(value: FormatProperty) = sides.exists(_._2 == value.propertyId)
    def read(e: XElem)              =
      e.elements.flatMap { side =>
        val name = sideAliases.getOrElse(side.name.local, side.name.local)
        sides.find(_._1 == name).flatMap((_, _, make) => border(side).map(make))
      }
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      val own = sides.flatMap { (name, id, _) =>
        values.find(_.propertyId == id).flatMap(borderValue).map(borderElement(name, _))
      }
      val kept = original.toVector
        .flatMap(_.elements)
        .filterNot(side =>
          sides.exists(_._1 == sideAliases.getOrElse(side.name.local, side.name.local))
        )
      val order = Vector("top", "left", "bottom", "right", "between", "bar")
      val all   = (own ++ kept).sortBy(side =>
        order.indexOf(side.name.local) match
          case -1    => order.size
          case index => index
      )
      Option.when(all.nonEmpty)(element(local).copy(children = all))

  private val shadingField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "shd"
    def owns(value: FormatProperty) = value.propertyId == Shading.propertyId
    def read(e: XElem)              =
      value(e) match
        case Some("clear") | Some("nil") | None =>
          color(
            e.attr(Wml.w("fill")),
            e.attr(Wml.w("themeFill")),
            e.attr(Wml.w("themeFillTint")),
            e.attr(Wml.w("themeFillShade"))
          )
            .map(Shading(_))
            .toVector
        case _ => Vector.empty
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values
        .flatMap(Shading.project)
        .headOption
        .map(shading =>
          element(
            local,
            (Vector("val" -> "clear", "color" -> "auto") ++ colorAttributes(shading.fill, "fill"))*
          )
        )

  private val tabAligns: Map[String, TabAlign] = Map(
    "left"    -> TabAlign.Start,
    "start"   -> TabAlign.Start,
    "center"  -> TabAlign.Center,
    "right"   -> TabAlign.End,
    "end"     -> TabAlign.End,
    "decimal" -> TabAlign.Decimal,
    "bar"     -> TabAlign.Bar,
    "num"     -> TabAlign.Number
  )

  private val leaders: Map[String, TabLeader] = Map(
    "none"       -> TabLeader.Blank,
    "dot"        -> TabLeader.Dots,
    "hyphen"     -> TabLeader.Hyphens,
    "underscore" -> TabLeader.Underscore,
    "heavy"      -> TabLeader.Heavy,
    "middleDot"  -> TabLeader.MiddleDot
  )

  private val tabsField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "tabs"
    def owns(value: FormatProperty) = value.propertyId == TabStops.propertyId
    def read(e: XElem)              =
      val tabs = e
        .childrenNamed(Wml.w("tab"))
        .flatMap(tab =>
          tab.attr(Wml.w("pos")).flatMap(Values.twips).map(position => (tab, position))
        )
      val cleared = tabs.collect {
        case (tab, position) if value(tab).contains("clear") => position
      }
      val stops = tabs.flatMap { (tab, position) =>
        value(tab).flatMap(tabAligns.get).map { align =>
          TabStop(
            position,
            align,
            tab.attr(Wml.w("leader")).flatMap(leaders.get).getOrElse(TabLeader.Blank)
          )
        }
      }
      Vector(TabStops(stops.sortBy(_.position), cleared.distinct.sorted))
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(TabStops.project).headOption.map { tabs =>
        val stops = tabs.stops.map { stop =>
          val align = stop.align match
            case TabAlign.Start   => "left"
            case TabAlign.Center  => "center"
            case TabAlign.End     => "right"
            case TabAlign.Decimal => "decimal"
            case TabAlign.Bar     => "bar"
            case TabAlign.Number  => "num"
          val leader = leaders.find(_._2 == stop.leader).map(_._1).filterNot(_ == "none")
          element(
            "tab",
            (Vector("val" -> align) ++ leader.map("leader" -> _) ++ Vector(
              "pos" -> Values.twipsText(stop.position)
            ))*
          )
        }
        val clears = tabs.cleared
          .map(position => element("tab", "val" -> "clear", "pos" -> Values.twipsText(position)))
        element(local).copy(children =
          (stops ++ clears)
            .sortBy(tab => tab.attr(Wml.w("pos")).flatMap(_.toIntOption).getOrElse(0))
        )
      }

  private val paragraphSpacingField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "spacing"
    def owns(value: FormatProperty) =
      value.propertyId == SpaceBefore.propertyId || value.propertyId == SpaceAfter.propertyId ||
        value.propertyId == LineSpacing.propertyId
    def read(e: XElem) =
      def auto(name: String)  = e.attr(Wml.w(name)).exists(v => Values.onOff(Some(v)))
      def lines(name: String) = e.attr(Wml.w(name)).flatMap(Values.int).exists(_ != 0)
      val before              =
        if auto("beforeAutospacing") || lines("beforeLines") then None
        else
          e.attr(Wml.w("before")).flatMap(Values.twips).filterNot(_.isNegative).map(SpaceBefore(_))
      val after =
        if auto("afterAutospacing") || lines("afterLines") then None
        else e.attr(Wml.w("after")).flatMap(Values.twips).filterNot(_.isNegative).map(SpaceAfter(_))
      val line = e.attr(Wml.w("line")).flatMap { text =>
        e.attr(Wml.w("lineRule")).getOrElse("auto") match
          case "auto" =>
            Values.int(text).filter(_ > 0).map(per => LineSpacing(LineRule.Multiple(per)))
          // "At least nothing" is no rule Ember has: the element stays in the extras.
          case "atLeast" =>
            Values.twips(text).filter(_.toEmu > 0).map(h => LineSpacing(LineRule.AtLeast(h)))
          case "exact" =>
            Values.twips(text).filter(_.toEmu > 0).map(h => LineSpacing(LineRule.Exactly(h)))
          case _ => None
      }
      before.toVector ++ after ++ line
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      val before = values
        .flatMap(SpaceBefore.project)
        .headOption
        .map(space => "before" -> Values.twipsText(space.length))
      val after = values
        .flatMap(SpaceAfter.project)
        .headOption
        .map(space => "after" -> Values.twipsText(space.length))
      val line = values
        .flatMap(LineSpacing.project)
        .headOption
        .toVector
        .flatMap(_.rule match
          case LineRule.Multiple(per)   => Vector("line" -> per.toString, "lineRule" -> "auto")
          case LineRule.AtLeast(height) =>
            Vector("line" -> Values.twipsText(height), "lineRule" -> "atLeast")
          case LineRule.Exactly(height) =>
            Vector("line" -> Values.twipsText(height), "lineRule" -> "exact"))
      val own      = before.toVector ++ after ++ line
      val replaced = Set("before", "after", "line", "lineRule") ++
        Option
          .when(before.isDefined)(Vector("beforeAutospacing", "beforeLines"))
          .toVector
          .flatten ++
        Option.when(after.isDefined)(Vector("afterAutospacing", "afterLines")).toVector.flatten
      val result = keeping(element(local, own*), original, replaced)
      Option.when(result.attributes.nonEmpty)(result)

  private val indentField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "ind"
    def owns(value: FormatProperty) =
      value.propertyId == IndentStart.propertyId || value.propertyId == IndentEnd.propertyId ||
        value.propertyId == FirstLineIndent.propertyId
    def read(e: XElem) =
      def chars(name: String)    = e.attr(Wml.w(name)).flatMap(Values.int).exists(_ != 0)
      def length(names: String*) =
        names.iterator.flatMap(name => e.attr(Wml.w(name))).nextOption().flatMap(Values.twips)
      val start =
        if chars("leftChars") || chars("startChars") then None
        else length("start", "left").map(IndentStart(_))
      val end =
        if chars("rightChars") || chars("endChars") then None
        else length("end", "right").map(IndentEnd(_))
      val first =
        if chars("hangingChars") || chars("firstLineChars") then None
        else
          length("hanging")
            .map(hanging => FirstLineIndent(-hanging))
            .orElse(length("firstLine").map(FirstLineIndent(_)))
      start.toVector ++ end ++ first
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      val start = values
        .flatMap(IndentStart.project)
        .headOption
        .map(i => "left" -> Values.twipsText(i.length))
      val end =
        values.flatMap(IndentEnd.project).headOption.map(i => "right" -> Values.twipsText(i.length))
      val first = values
        .flatMap(FirstLineIndent.project)
        .headOption
        .map(i =>
          if i.length.isNegative then "hanging" -> Values.twipsText(-i.length)
          else "firstLine"                      -> Values.twipsText(i.length)
        )
      val replaced = Set.empty[String] ++
        Option
          .when(start.isDefined)(Vector("left", "start", "leftChars", "startChars"))
          .toVector
          .flatten ++
        Option
          .when(end.isDefined)(Vector("right", "end", "rightChars", "endChars"))
          .toVector
          .flatten ++
        Option
          .when(first.isDefined)(Vector("hanging", "firstLine", "hangingChars", "firstLineChars"))
          .toVector
          .flatten
      val result = keeping(element(local, (start.toVector ++ end ++ first)*), original, replaced)
      Option.when(result.attributes.nonEmpty)(result)

  private val jcField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "jc"
    def owns(value: FormatProperty) = value.propertyId == Alignment.propertyId
    def read(e: XElem)              = value(e).collect {
      case "left" | "start" => Alignment(Align.Start)
      case "center"         => Alignment(Align.Center)
      case "right" | "end"  => Alignment(Align.End)
      case "both"           => Alignment(Align.Justify)
      case "distribute"     => Alignment(Align.Distribute)
    }.toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(Alignment.project).headOption.map { alignment =>
        element(
          local,
          "val" -> (alignment.align match
            case Align.Start      => "left"
            case Align.Center     => "center"
            case Align.End        => "right"
            case Align.Justify    => "both"
            case Align.Distribute => "distribute")
        )
      }

  private val outlineField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "outlineLvl"
    def owns(value: FormatProperty) = value.propertyId == OutlineLevel.propertyId
    // Word's 9 is body text, which stands against a style's level (D-WL187).
    def read(e: XElem) = value(e)
      .flatMap(Values.int)
      .collect {
        case level if level >= 0 && level <= 8 => OutlineLevel(level + 1)
        case 9                                 => OutlineLevel.BodyText
      }
      .toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values
        .find(owns)
        .map {
          case level: OutlineLevel => element(local, "val" -> (level.level - 1).toString)
          case _                   => element(local, "val" -> "9")
        }

  /** The paragraph properties Ember maps, in the order of CT_PPrBase. */
  val paragraphFields: Vector[Field[FormatProperty]] = Vector(
    pStyleField,
    switch("keepNext", KeepWithNext, KeepWithNext(_), _.on),
    switch("keepLines", KeepLines, KeepLines(_), _.on),
    switch("pageBreakBefore", PageBreakBefore, PageBreakBefore(_), _.on),
    switch("widowControl", WidowControl, WidowControl(_), _.on),
    switch("suppressLineNumbers", SuppressLineNumbers, SuppressLineNumbers(_), _.on),
    bordersField,
    shadingField,
    tabsField,
    switch("suppressAutoHyphens", SuppressHyphenation, SuppressHyphenation(_), _.on),
    switch(
      "bidi",
      TextDirection,
      on => TextDirection(if on then Direction.RightToLeft else Direction.LeftToRight),
      _.direction == Direction.RightToLeft
    ),
    paragraphSpacingField,
    indentField,
    switch("contextualSpacing", ContextualSpacing, ContextualSpacing(_), _.on),
    jcField,
    outlineField
  )

  /** The properties a `w:pPr` gives; of two elements of one kind the first. */
  def format(pPr: Option[XElem]): Vector[FormatProperty] = Props.values(pPr, paragraphFields)

  /** What a paragraph's extras keep of its `w:pPr`. */
  def paragraphResidue(pPr: XElem): XElem =
    Props.residue(pPr, paragraphFields, Props.paragraphOrder)

  /** The `w:pPr` for `format`, merged with the one the file had. */
  def paragraphProperties(
      format: Vector[FormatProperty],
      original: Option[XElem]
  ): (Option[XElem], Vector[FormatProperty]) =
    val (children, unowned) =
      Field.merge(
        original.toVector.flatMap(_.elements),
        format,
        paragraphFields,
        Props.paragraphOrder
      )
    val shell = original.getOrElse(element("pPr"))
    (
      Option.when(children.nonEmpty || shell.attributes.nonEmpty)(shell.copy(children = children)),
      unowned
    )

private[docx] object Props:

  private def fieldOf[V](child: XElem, fields: Vector[Field[V]]): Option[Field[V]] =
    if child.name.namespace != Wml.W then None else fields.find(_.local == child.name.local)

  /** The values the elements of `container` give, each kind read once: the first, which is the one
    * the export keeps ([[Field.merge]]).
    */
  def values[V](container: Option[XElem], fields: Vector[Field[V]]): Vector[V] =
    val seen = scala.collection.mutable.HashSet.empty[String]
    container.toVector.flatMap(_.elements).flatMap { child =>
      fieldOf(child, fields) match
        case Some(field) if seen.add(field.local) => field.read(child)
        case _                                    => Vector.empty
    }

  /** `container` with what an extras carrier need not keep (F-DX1-4): an element a field writes
    * again as it is from the values it gives, and a second element of a kind, which the mapping
    * reads past and the export leaves out. What stays is what Ember does not model of the
    * container, and the elements it models only in part; the export writes the rest from the
    * values, so a carrier is the same text after a round trip.
    */
  def residue[V](container: XElem, fields: Vector[Field[V]], order: Map[String, Int]): XElem =
    val seen = scala.collection.mutable.HashSet.empty[String]
    val kept = container.children.filter {
      case child: XElem =>
        fieldOf(child, fields) match
          case Some(field) if seen.add(field.local) =>
            val values = field.read(child)
            !(values.nonEmpty && field.write(values, None).exists(_.same(child)))
          case Some(_) => false
          case None    => true
      // Property elements hold elements only: text between them is white space or a mistake, and
      // the export writes elements alone.
      case _: XText => false
    }
    // In the order the export writes them, the schema's: a file that had them in another order
    // has them so after the first export too.
    container.copy(children = sorted(kept, order))

  /** Elements in the order of a schema's sequence, the ones it does not name last, each group in
    * the order it had. An alternative content stands where the element it offers does (Part 3,
    * 10.2): the first one its choices and its fallback name.
    */
  def sorted(children: Vector[XNode], order: Map[String, Int]): Vector[XNode] =
    val last                      = order.size
    def rank(element: XElem): Int =
      if element.name.namespace == Wml.W then order.getOrElse(element.name.local, last)
      else if element.name == XName(XmlTree.Mc, "AlternateContent") then
        element.elements
          .flatMap(_.elements)
          .collectFirst { case offered if offered.name.namespace == Wml.W => rank(offered) }
          .getOrElse(last)
      else last
    children.zipWithIndex
      .sortBy {
        case (element: XElem, index) => (rank(element), index)
        case (_, index)              => (last, index)
      }
      .map(_._1)

  /** Whether a container holds nothing: no attribute and no child. */
  def isEmpty(container: XElem): Boolean =
    container.attributes.isEmpty && container.children.isEmpty

  def ranks(names: String): Map[String, Int] =
    names.split(" ").iterator.filter(_.nonEmpty).zipWithIndex.toMap

  /** CT_ParaRPr and CT_RPr: the order of a run's properties. */
  val runOrder: Map[String, Int] = ranks(
    "ins del moveFrom moveTo rStyle rFonts b bCs i iCs caps smallCaps strike dstrike outline shadow emboss " +
      "imprint noProof snapToGrid vanish webHidden color spacing w kern position sz szCs highlight u effect " +
      "bdr shd fitText vertAlign rtl cs em lang eastAsianLayout specVanish oMath rPrChange"
  )

  /** CT_PPr: the order of a paragraph's properties. */
  val paragraphOrder: Map[String, Int] = ranks(
    "pStyle keepNext keepLines pageBreakBefore framePr widowControl numPr suppressLineNumbers pBdr shd " +
      "tabs suppressAutoHyphens kinsoku wordWrap overflowPunct topLinePunct autoSpaceDE autoSpaceDN bidi " +
      "adjustRightInd snapToGrid spacing ind contextualSpacing mirrorIndents suppressOverlap jc " +
      "textDirection textAlignment textboxTightWrap outlineLvl divId cnfStyle rPr sectPr pPrChange"
  )
