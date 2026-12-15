package ember.editor.html

import ember.editor.core.*

/** What a `style` attribute held: the declarations Ember reads, typed, and each part it dropped
  * with the reason.
  *
  * @param declarations
  *   in the order of the attribute; a later declaration of a property replaces an earlier one, as
  *   in CSS
  * @param dropped
  *   `name: value` and why, for the loss report of an import
  */
final case class CssReading(declarations: Vector[CssDeclaration], dropped: Vector[String])

/** Reads the `style` attribute of pasted or imported HTML into [[CssDeclaration]]s
  * (docs/WORD-LEVEL-PLAN.md, 5.3.6 and C-WL9).
  *
  * ==What it reads==
  *
  * The properties of [[CssProperty]], with the values their builders in [[Css]] take: lengths in
  * `pt`, `px`, `in`, `cm`, `mm`, `pc` and a bare `0`; colours as `#rgb`, `#rrggbb`, `rgb(r, g, b)`
  * and the sixteen basic names; the keywords of each property; font family lists. A value is
  * rebuilt through the builder, so what comes out is what Ember would have written, not what came
  * in.
  *
  * ==What it drops==
  *
  * Everything else, each with a reason: a property outside the list (Word's `mso-*` ones,
  * `position`, `background-image`), a value the property's builder does not take (`em` and `%`,
  * which depend on a context the document does not have, `inherit`, `calc(…)`), and anything that
  * does not parse as a declaration. `!important` is read past: a document has no cascade for it to
  * win.
  */
object CssReader:

  /** One `style` attribute value read: the declarations kept and what was dropped and why, as
    * [[CssReading]] describes them. Never fails; what it cannot read it drops.
    */
  def read(style: String): CssReading =
    val kept    = Vector.newBuilder[CssDeclaration]
    val dropped = Vector.newBuilder[String]

    def single(name: String, value: String): Unit =
      CssProperty.named(aliases.getOrElse(name, name)) match
        // Word's own hints: what it needs to read its HTML back, nothing a document holds.
        case None if name.startsWith("mso-")  => ()
        case None                             => dropped += s"$name: not a property Ember reads"
        case Some(CssProperty.TextDecoration) =>
          decoration(value.toLowerCase) match
            case Some(read) => kept ++= read
            case None       => dropped += s"$name: $value: not a value Ember reads"
        case Some(property) =>
          valueOf(property, value) match
            case Some(declaration) => kept += declaration
            case None              => dropped += s"$name: $value: not a value Ember reads"

    declarations(style).foreach { raw =>
      raw.indexOf(':') match
        case -1 => dropped += s"${raw.trim}: not a declaration"
        case at =>
          val name  = raw.substring(0, at).trim.toLowerCase
          val value = withoutImportant(raw.substring(at + 1).trim)
          shorthand(name, value.toLowerCase) match
            case Some(Some(read)) => kept ++= read
            case Some(None)       => dropped += s"$name: $value: not a value Ember reads"
            case None             => single(name, value)
    }

    val all = kept.result()
    // A later declaration of a property replaces an earlier one, as in CSS.
    val last = all.reverse.distinctBy(_.property.name).reverse
    CssReading(last, dropped.result())

  /** Word's `mso-list` in a style text: `l0 level1 lfo1` on a paragraph of a list, `Ignore` on the
    * label Word writes for readers that do not know its lists. Letters, digits and spaces only.
    */
  def wordList(style: String): Option[String] =
    declarations(style).iterator
      .map(_.split(":", 2))
      .collectFirst {
        case Array(name, value) if name.trim.equalsIgnoreCase("mso-list") => value.trim
      }
      .filter(value =>
        value.nonEmpty && value.length <= 40 && value
          .forall(char => char.isLetterOrDigit || char == ' ')
      )

  /** The declarations of a style text, split at `;` outside strings and brackets. */
  private def declarations(style: String): Vector[String] =
    val parts   = Vector.newBuilder[String]
    val current = new StringBuilder
    var quote   = 0.toChar
    var depth   = 0
    var index   = 0
    while index < style.length do
      val char = style.charAt(index)
      if quote != 0 then
        current += char
        if char == '\\' && index + 1 < style.length then
          index += 1
          current += style.charAt(index)
        else if char == quote then quote = 0
      else
        char match
          case '"' | '\'' =>
            quote = char
            current += char
          case '(' =>
            depth += 1
            current += char
          case ')' =>
            depth = math.max(0, depth - 1)
            current += char
          case ';' if depth == 0 =>
            parts += current.result()
            current.clear()
          case other => current += other
      index += 1
    parts += current.result()
    parts.result().filter(_.trim.nonEmpty)

  private def withoutImportant(value: String): String =
    val lower = value.toLowerCase
    val at    = lower.lastIndexOf("!important")
    if at >= 0 && lower.substring(at + "!important".length).trim.isEmpty then
      value.substring(0, at).trim
    else value

  /** The shorthands Word writes for a cell and a bordered paragraph: `border` for its four sides
    * and `padding` with one to four lengths. `None` for another property, `Some(None)` for a value
    * Ember does not read.
    */
  private def shorthand(name: String, value: String): Option[Option[Vector[CssDeclaration]]] =
    name match
      case "border" =>
        Some(
          border(value).map(side =>
            Vector(
              Css.borderTop(side),
              Css.borderEnd(side),
              Css.borderBottom(side),
              Css.borderStart(side)
            )
          )
        )
      case "padding" =>
        val parts = value.split("\\s+").toVector.filter(_.nonEmpty).map(length)
        Some(
          Option.when(
            parts.nonEmpty && parts.length <= 4 && parts.forall(_.exists(!_.isNegative))
          ) {
            val Vector(top, end, bottom, start) = parts.flatten match
              case Vector(all)                  => Vector(all, all, all, all)
              case Vector(vertical, horizontal) =>
                Vector(vertical, horizontal, vertical, horizontal)
              case Vector(top, horizontal, bottom) => Vector(top, horizontal, bottom, horizontal)
              case four                            => four
            Vector(
              Css.paddingTop(top),
              Css.paddingEnd(end),
              Css.paddingBottom(bottom),
              Css.paddingStart(start)
            )
          }
        )
      case _ => None

  /** Older names of a property Ember reads: Word writes `page-break-before`. */
  private val aliases: Map[String, String] = Map(
    "page-break-before"    -> "break-before",
    "text-decoration-line" -> "text-decoration",
    // Word writes a highlight as the shorthand with a colour alone; anything more is dropped.
    "background" -> "background-color"
  )

  /** The `text-decoration` shorthand: its lines, and the style and colour it may carry, as up to
    * three declarations. `none` alone switches the lines off.
    */
  private def decoration(value: String): Option[Vector[CssDeclaration]] =
    val words = value.split("\\s+(?![^(]*\\))").toVector.filter(_.nonEmpty)
    if words == Vector("none") then Some(Vector(Css.textLines(Set.empty)))
    else
      val lines  = words.flatMap(word => CssTextLine.values.find(_.keyword == word))
      val styles = words.flatMap(word => CssDecorationStyle.values.find(_.keyword == word))
      val rest   = words.filterNot(word =>
        CssTextLine.values.exists(_.keyword == word) ||
          CssDecorationStyle.values.exists(_.keyword == word)
      )
      val colour = rest match
        case Vector(only) => color(only).map(Some(_))
        case Vector()     => Some(None)
        case _            => None
      for
        found <- colour
        if lines.nonEmpty && styles.length <= 1
      yield Vector(Css.textLines(lines.toSet)) ++ styles.map(Css.decorationStyle) ++
        found.map(Css.decorationColor)

  private def valueOf(property: CssProperty, raw: String): Option[CssDeclaration] =
    val value = raw.toLowerCase
    property match
      case CssProperty.BorderTop     => border(value).map(Css.borderTop)
      case CssProperty.BorderBottom  => border(value).map(Css.borderBottom)
      case CssProperty.BorderLeft    => border(value).map(Css.borderStart)
      case CssProperty.BorderRight   => border(value).map(Css.borderEnd)
      case CssProperty.PaddingTop    => length(value).filterNot(_.isNegative).map(Css.paddingTop)
      case CssProperty.PaddingBottom => length(value).filterNot(_.isNegative).map(Css.paddingBottom)
      case CssProperty.PaddingLeft   => length(value).filterNot(_.isNegative).map(Css.paddingStart)
      case CssProperty.PaddingRight  => length(value).filterNot(_.isNegative).map(Css.paddingEnd)
      case CssProperty.BreakBefore   =>
        value match
          case "page" | "always" | "left" | "right" => Some(Css.pageBreakBefore(true))
          case "auto"                               => Some(Css.pageBreakBefore(false))
          case _                                    => None
      case CssProperty.TextAlign =>
        value match
          case "left" | "start" => Some(Css.textAlign(CssTextAlign.Start))
          case "center"         => Some(Css.textAlign(CssTextAlign.Center))
          case "right" | "end"  => Some(Css.textAlign(CssTextAlign.End))
          case "justify"        => Some(Css.textAlign(CssTextAlign.Justify))
          case _                => None
      case CssProperty.MarginTop    => length(value).map(Css.marginTop)
      case CssProperty.MarginBottom => length(value).map(Css.marginBottom)
      case CssProperty.MarginLeft   =>
        if value == "auto" then Some(Css.marginAuto(true)) else length(value).map(Css.marginStart)
      case CssProperty.MarginRight =>
        if value == "auto" then Some(Css.marginAuto(false)) else length(value).map(Css.marginEnd)
      case CssProperty.TextIndent    => length(value).map(Css.textIndent)
      case CssProperty.FontSize      => length(value).filterNot(_.isNegative).map(Css.fontSize)
      case CssProperty.LetterSpacing => length(value).map(Css.letterSpacing)
      case CssProperty.LineHeight    =>
        if value == "normal" then None
        else
          // A percentage is a multiple of the font size, as a bare number is: Word writes `107%`.
          val multiple =
            if value.endsWith("%") then number(value.dropRight(1)).map(_ / 100) else number(value)
          multiple match
            case Some(multiple) if multiple > 0 && multiple < 100 =>
              Some(Css.lineHeight(CssLineHeight.Multiple(math.round(multiple * 1000).toInt)))
            case _ =>
              length(value)
                .filterNot(_.isNegative)
                .map(height => Css.lineHeight(CssLineHeight.Exactly(height)))
      case CssProperty.FontWeight =>
        value match
          case "normal" => Some(Css.fontWeight(CssFontWeight.Normal))
          case "bold"   => Some(Css.fontWeight(CssFontWeight.Bold))
          case other    => other.toIntOption.flatMap(CssFontWeight.of).map(Css.fontWeight)
      case CssProperty.FontStyle =>
        value match
          case "italic" | "oblique" => Some(Css.italic(true))
          case "normal"             => Some(Css.italic(false))
          case _                    => None
      case CssProperty.FontVariant =>
        value match
          case "small-caps" => Some(Css.smallCaps(true))
          case "normal"     => Some(Css.smallCaps(false))
          case _            => None
      case CssProperty.TextTransform =>
        value match
          case "uppercase" => Some(Css.allCaps(true))
          case "none"      => Some(Css.allCaps(false))
          case _           => None
      case CssProperty.DecorationStyle =>
        CssDecorationStyle.values.find(_.keyword == value).map(Css.decorationStyle)
      case CssProperty.DecorationColor => color(value).map(Css.decorationColor)
      case CssProperty.Display         => Option.when(value == "none")(Css.hidden)
      case CssProperty.VerticalAlign   =>
        CssVerticalAlign.values.find(_.keyword == value).map(Css.verticalAlign)
      case CssProperty.Color           => color(value).map(Css.color)
      case CssProperty.BackgroundColor => color(value).map(Css.backgroundColor)
      case CssProperty.FontFamily      => fontFamily(raw)
      case CssProperty.Width           =>
        if value.endsWith("%") then
          number(value.dropRight(1)).filter(p => p >= 0 && p <= 1000).map(Css.widthPercent)
        else length(value).filterNot(_.isNegative).map(Css.width)
      case CssProperty.Height         => length(value).filterNot(_.isNegative).map(Css.height)
      case CssProperty.BorderCollapse => Option.when(value == "collapse")(Css.borderCollapse)
      case CssProperty.TableLayout    =>
        value match
          case "fixed" => Some(Css.tableLayout(true))
          case "auto"  => Some(Css.tableLayout(false))
          case _       => None
      case _ => None

  private val units: Map[String, Int] = Map(
    "pt" -> Length.PerPoint,
    "px" -> Length.PerPixel,
    "in" -> Length.PerInch,
    "cm" -> Length.PerMillimetre * 10,
    "mm" -> Length.PerMillimetre,
    "pc" -> Length.PerPoint * 12
  )

  /** A plain decimal number: digits, at most one point, an optional sign. No exponent. */
  private def number(text: String): Option[Double] =
    val body = text.stripPrefix("-").stripPrefix("+")
    val ok   = body.nonEmpty && body.count(_ == '.') <= 1 && body.exists(_.isDigit) &&
      body.forall(char => char.isDigit || char == '.')
    if ok then text.toDoubleOption else None

  private def length(text: String): Option[Length] =
    if text == "0" then Some(Length.zero)
    else
      val unit = text.takeRight(2)
      units.get(unit).flatMap(per => number(text.dropRight(2)).flatMap(Length.ofUnits(_, per)))

  private val named: Map[String, Int] = Map(
    "black" -> 0x000000,
    // The system colour Word writes for every line it draws in black.
    "windowtext" -> 0x000000,
    "silver"     -> 0xc0c0c0,
    "gray"       -> 0x808080,
    "white"      -> 0xffffff,
    "maroon"     -> 0x800000,
    "red"        -> 0xff0000,
    "purple"     -> 0x800080,
    "fuchsia"    -> 0xff00ff,
    "green"      -> 0x008000,
    "lime"       -> 0x00ff00,
    "olive"      -> 0x808000,
    "yellow"     -> 0xffff00,
    "navy"       -> 0x000080,
    "blue"       -> 0x0000ff,
    "teal"       -> 0x008080,
    "aqua"       -> 0x00ffff
  )

  private def hexDigits(text: String): Boolean =
    text.forall(char => char.isDigit || (char >= 'a' && char <= 'f'))

  private def color(text: String): Option[CssColor] =
    if text.startsWith("#") then
      val digits = text.drop(1)
      if !hexDigits(digits) then None
      else if digits.length == 6 then Some(CssColor.rgb(Integer.parseInt(digits, 16)))
      else if digits.length == 3 then
        Some(CssColor.rgb(Integer.parseInt(digits.flatMap(char => s"$char$char"), 16)))
      else None
    else if text.startsWith("rgb(") && text.endsWith(")") then
      text.substring(4, text.length - 1).split(",").map(_.trim).toVector match
        case Vector(red, green, blue) =>
          for
            r      <- red.toIntOption
            g      <- green.toIntOption
            b      <- blue.toIntOption
            colour <- CssColor.of(r, g, b)
          yield colour
        case _ => None
    else named.get(text).map(CssColor.rgb)

  /** A border shorthand: `none`, or a width, a style and a colour in any order. A missing width is
    * CSS's `medium`, taken as 3 pixels; a missing colour is black. A style Ember does not draw
    * (`groove`, `ridge`, `inset`, `outset`) is read as solid.
    */
  private def border(text: String): Option[CssBorder] =
    val words = text.split("\\s+(?![^(]*\\))").toVector.filter(_.nonEmpty)
    if words == Vector("none") || words == Vector("hidden") then Some(CssBorder.None)
    else
      val styles = Map(
        "solid"  -> CssBorderStyle.Solid,
        "dotted" -> CssBorderStyle.Dotted,
        "dashed" -> CssBorderStyle.Dashed,
        "double" -> CssBorderStyle.Double,
        "groove" -> CssBorderStyle.Solid,
        "ridge"  -> CssBorderStyle.Solid,
        "inset"  -> CssBorderStyle.Solid,
        "outset" -> CssBorderStyle.Solid
      )
      val widths = Map("thin" -> 1, "medium" -> 3, "thick" -> 5)
      var style  = Option.empty[CssBorderStyle]
      var width  = Option.empty[Length]
      var colour = Option.empty[CssColor]
      var none   = false
      val known  = words.forall { word =>
        if word == "none" || word == "hidden" then
          none = true
          true
        else
          styles.get(word) match
            case Some(found) => style = Some(found); true
            case None        =>
              widths
                .get(word)
                .flatMap(px => Length.ofUnits(px, Length.PerPixel))
                .orElse(length(word)) match
                case Some(found) if !found.isNegative => width = Some(found); true
                case _                                =>
                  color(word) match
                    case Some(found) => colour = Some(found); true
                    case None        => false
      }
      if !known then None
      else if none then Some(CssBorder.None)
      else
        style.map(drawn =>
          CssBorder.Line(
            drawn,
            width.getOrElse(Length.ofUnits(3, Length.PerPixel).get),
            colour.getOrElse(CssColor.rgb(0))
          )
        )

  /** A family list of quoted or plain names; a generic family may close it. */
  private def fontFamily(raw: String): Option[CssDeclaration] =
    val parts = raw.split(",").toVector.map(_.trim)
    val names = parts.map { part =>
      if part.length >= 2 && (part.head == '"' || part.head == '\'') && part.last == part.head then
        Some(part.substring(1, part.length - 1).replace("\\\"", "\"").replace("\\\\", "\\"))
      else if part.nonEmpty && part.forall(char =>
          char.isLetterOrDigit || char == ' ' || char == '-' || char == '_'
        )
      then Some(part)
      else None
    }
    if names.isEmpty || names.contains(None) then None
    else
      val values  = names.flatten
      val generic = values.lastOption.flatMap(last =>
        CssGenericFamily.values.find(_.keyword == last.toLowerCase)
      )
      val families = if generic.isDefined then values.dropRight(1) else values
      val written  = families.forall(name => name.nonEmpty && !name.exists(_ < ' '))
      Option.when(written)(Css.fontFamily(families, generic))
