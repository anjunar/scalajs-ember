package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.image.MediaUrlPolicy
import ember.editor.link.LinkUrlPolicy
import ember.editor.richtext.{HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.standard.{StandardHtmlImport, TableFormats}
import ember.editor.table.TableCellNode

/** HTML into the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3.6 and 5.10): the rules of the standard
  * profile, and an element's `style` and class read into formatting.
  *
  * ==What a declaration becomes==
  *
  * The parser has read `style` into typed declarations of the closed list and reported what it
  * dropped; here they become marks and properties:
  *
  *   - on any element, the character formatting its content carries: `font-family`, `font-size`,
  *     `font-weight`, `font-style`, `text-decoration` with its style and colour, `font-variant`,
  *     `text-transform`, `vertical-align`, `letter-spacing`, `color`, `display: none`; and
  *     `background-color` on an inline element. A value that switches a mark off (`font-weight:
  *     400`) takes the open mark away;
  *   - on a paragraph or heading, its paragraph formatting: `text-align`, the margins and
  *     `text-indent`, `line-height`, the borders with their padding as the border's space,
  *     `background-color` and `break-before`; on a table cell `background-color`.
  *
  * What [[FormatCss]] writes comes back as it was, against the same template: the round trip of the
  * gate of WL2. A style comes back as the formatting it gave, as direct formatting, since HTML
  * carries no style; Word's class names are the exception.
  *
  * ==Word's dialect==
  *
  * Word's HTML names its styles by class, `MsoTitle`, `MsoQuote`; a class of a style the default
  * template has becomes that style ([[policy]] keeps the classes). Its `mso-` declarations are
  * hints for Word and are left out silently; its `o:p` and other namespaced elements are unwrapped.
  * Lists from `mso-list` come with WL3.
  */
object DocumentHtmlImport:

  /** The policy of the Word profile: the standard one that also keeps Word's style classes. */
  val policy: HtmlImportPolicy =
    HtmlImportPolicy(classPrefixes = HtmlImportPolicy().classPrefixes + "Mso")

  private val blockTags =
    Set("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "td", "th", "blockquote", "pre")

  private val known: Map[String, StyleNode] =
    DefaultTemplate.styles.map(style => style.styleId.value -> style).toMap

  /** The style a class of Word's names, where the default template has it in this kind. */
  private def styleOf(element: HtmlFragment.Element, kind: StyleKind): Option[StyleId] =
    element.attributes
      .find(_.name == "class")
      .iterator
      .flatMap(_.value.split(' '))
      .filter(_.startsWith("Mso"))
      .map(_.stripPrefix("Mso"))
      .flatMap(known.get)
      .find(_.kind == kind)
      .map(_.styleId)
      .filterNot(_ == DefaultTemplate.Normal)

  private def declared(element: HtmlFragment.Element): Map[CssProperty, CssValue] =
    element.presentation.map(declaration => declaration.property -> declaration.typed).toMap

  // ---------------------------------------------------------------------------------------
  // Marks
  // ---------------------------------------------------------------------------------------

  private def switched(marks: MarkSet, mark: TextMark, on: Boolean): MarkSet =
    if on then marks + mark else marks - mark.markId

  private def rgb(value: CssColor): Color.Rgb =
    Color.rgb((value.red << 16) | (value.green << 8) | value.blue)

  private def kindOf(style: CssDecorationStyle): UnderlineKind = style match
    case CssDecorationStyle.Solid  => UnderlineKind.Single
    case CssDecorationStyle.Double => UnderlineKind.Double
    case CssDecorationStyle.Dotted => UnderlineKind.Dotted
    case CssDecorationStyle.Dashed => UnderlineKind.Dash
    case CssDecorationStyle.Wavy   => UnderlineKind.Wave

  /** Half points, Word's step of a font size: a size written as two thirds comes back whole. */
  private def halfPoints(size: Length): Length =
    val step = Length.PerPoint / 2
    Length.emu(math.round(size.toEmu.toDouble / step).toInt * step)

  /** What an element's declarations do to the marks open at it. */
  def marks(element: HtmlFragment.Element, open: MarkSet): MarkSet =
    val values = declared(element)
    if values.isEmpty && !element.attributes.exists(attribute =>
        attribute.name == "class" || attribute.name == "lang"
      )
    then open
    else
      var marks   = open
      val inline  = !blockTags.contains(element.tag)
      val shifted = values.get(CssProperty.VerticalAlign).collect {
        case CssValue.Vertical(CssVerticalAlign.Super) => Script.Superscript
        case CssValue.Vertical(CssVerticalAlign.Sub)   => Script.Subscript
      }

      values.get(CssProperty.FontFamily).foreach {
        case CssValue.Families(name +: _, _) if FontName.isValid(name) =>
          marks += FontFamily(FontName(name))
        case _ => ()
      }
      values.get(CssProperty.FontSize).foreach {
        case CssValue.Size(size) if size.toEmu > 0 =>
          // FormatCss sets a raised or lowered run at two thirds of its size.
          val whole =
            if shifted.isDefined then halfPoints(Length.emu(size.toEmu / 2 * 3)) else size
          marks += FontSize(whole)
        case _ => ()
      }
      values.get(CssProperty.FontWeight).foreach {
        case CssValue.Weight(weight) =>
          marks = switched(marks, StandardMarks.Strong, weight.value >= 600)
        case _ => ()
      }
      values.get(CssProperty.FontStyle).foreach {
        case CssValue.Switch(on) => marks = switched(marks, StandardMarks.Emphasis, on)
        case _                   => ()
      }
      values.get(CssProperty.TextDecoration).foreach {
        case CssValue.Lines(lines) =>
          marks = switched(marks, StandardMarks.Underline, lines.contains(CssTextLine.Underline))
          marks = switched(marks, StandardMarks.Strike, lines.contains(CssTextLine.LineThrough))
        case _ => ()
      }
      val decorationKind = values.get(CssProperty.DecorationStyle).collect {
        case CssValue.Decoration(style) => kindOf(style)
      }
      val decorationColour = values.get(CssProperty.DecorationColor).collect {
        case CssValue.Colour(colour) => rgb(colour)
      }
      if decorationKind.exists(_ != UnderlineKind.Single) || decorationColour.isDefined then
        marks += UnderlineStyle(
          decorationKind.getOrElse(UnderlineKind.Single),
          decorationColour.getOrElse(Color.Auto)
        )
      values.get(CssProperty.FontVariant).foreach {
        case CssValue.Switch(on) => marks = switched(marks, SmallCaps, on)
        case _                   => ()
      }
      values.get(CssProperty.TextTransform).foreach {
        case CssValue.Switch(on) => marks = switched(marks, AllCaps, on)
        case _                   => ()
      }
      values.get(CssProperty.VerticalAlign).foreach {
        case CssValue.Vertical(CssVerticalAlign.Baseline) => marks -= VerticalPosition.markId
        case _                                            => ()
      }
      shifted.foreach(script => marks += VerticalPosition(script))
      values.get(CssProperty.LetterSpacing).foreach {
        case CssValue.Size(spacing) if spacing == Length.zero => marks -= CharacterSpacing.markId
        case CssValue.Size(spacing)                           => marks += CharacterSpacing(spacing)
        case _                                                => ()
      }
      values.get(CssProperty.Color).foreach {
        case CssValue.Colour(colour) => marks += TextColor(rgb(colour))
        case _                       => ()
      }
      if inline then
        values.get(CssProperty.BackgroundColor).foreach {
          case CssValue.Colour(colour) => marks += Highlight(rgb(colour))
          case _                       => ()
        }
        styleOf(element, StyleKind.Character).foreach(style => marks += CharacterStyle(style))
      values.get(CssProperty.Display).foreach(_ => marks += Hidden)
      element.attributes
        .find(_.name == "lang")
        .flatMap(attribute => LanguageTag.parse(attribute.value))
        .foreach(tag => marks += Language(tag))
      withoutBase(element, open, marks)

  private val template: FormatResolver =
    new FormatResolver(StyleSheet(DefaultTemplate.defaults, DefaultTemplate.styles))

  private val headingTags: Map[String, Int] = (1 to 6).map(level => s"h$level" -> level).toMap

  /** The marks a text block's style gives its text in the default template, for a `p` or a heading:
    * what the block's own presentation repeats ([[FormatCss.inherited]]).
    */
  private def baseOf(element: HtmlFragment.Element): Option[MarkSet] =
    val style =
      if element.tag == "p" then
        Some(styleOf(element, StyleKind.Paragraph).getOrElse(DefaultTemplate.Normal))
      else
        headingTags.get(element.tag).map { level =>
          styleOf(element, StyleKind.Paragraph).getOrElse(StyleId(s"Heading$level"))
        }
    style.map(id =>
      template.run(ParagraphInput(FormatSet.of(ParagraphStyle(id))), RunInput()).marks
    )

  /** A colour as HTML carries it: without the theme slot it came from. */
  private def plain(mark: TextMark): TextMark = mark match
    case TextColor(Color.Rgb(value, _))            => TextColor(Color.rgb(value))
    case Highlight(Color.Rgb(value, _))            => Highlight(Color.rgb(value))
    case UnderlineStyle(kind, Color.Rgb(value, _)) => UnderlineStyle(kind, Color.rgb(value))
    case other                                     => other

  /** Leaves out what a block's presentation says only because its style says it: a paragraph of the
    * export writes its style's font for its runs, and the runs would carry it as direct formatting.
    * Measured against the default template, the styles the import knows: pasted into a document
    * whose styles differ, the text takes that document's styles, as text typed there would.
    */
  private def withoutBase(element: HtmlFragment.Element, open: MarkSet, marks: MarkSet): MarkSet =
    baseOf(element) match
      case None       => marks
      case Some(base) =>
        MarkSet.from(marks.marks.toVector.filterNot { mark =>
          !open.contains(mark.markId) &&
          base.get(mark.markId).exists(styled => plain(styled) == plain(mark))
        })

  // ---------------------------------------------------------------------------------------
  // Blocks
  // ---------------------------------------------------------------------------------------

  private def length(values: Map[CssProperty, CssValue], property: CssProperty): Option[Length] =
    values.get(property).collect { case CssValue.Size(value) => value }

  private def borderOf(value: CssBorder, padding: Option[Length]): Border = value match
    case CssBorder.None                       => Border.none
    case CssBorder.Line(style, width, colour) =>
      val kind = style match
        case CssBorderStyle.Solid  => BorderStyle.Single
        case CssBorderStyle.Dotted => BorderStyle.Dotted
        case CssBorderStyle.Dashed => BorderStyle.Dashed
        case CssBorderStyle.Double => BorderStyle.Double
      Border(kind, width, rgb(colour), padding.getOrElse(Length.zero))

  private def side(
      values: Map[CssProperty, CssValue],
      border: CssProperty,
      padding: CssProperty
  ): Option[Border] =
    values.get(border).collect { case CssValue.Edge(value) =>
      borderOf(value, length(values, padding))
    }

  /** The paragraph formatting of a text block's declarations. */
  def blockFormat(element: HtmlFragment.Element): FormatSet =
    val values = declared(element)
    val top    = side(values, CssProperty.BorderTop, CssProperty.PaddingTop)
    val bottom = side(values, CssProperty.BorderBottom, CssProperty.PaddingBottom)
    val start  = side(values, CssProperty.BorderLeft, CssProperty.PaddingLeft)
    val end    = side(values, CssProperty.BorderRight, CssProperty.PaddingRight)

    // The inverse of FormatCss.block: a side's border and space stand in its margin.
    def indent(margin: CssProperty, border: Option[Border]): Option[Length] =
      val reach = border
        .filter(_.style != BorderStyle.Nil)
        .fold(Length.zero)(found => found.space + found.width)
      length(values, margin).map(_ + reach).orElse(Option.when(reach != Length.zero)(reach))

    val align = values.get(CssProperty.TextAlign).collect {
      case CssValue.Align(CssTextAlign.Start)   => Align.Start
      case CssValue.Align(CssTextAlign.Center)  => Align.Center
      case CssValue.Align(CssTextAlign.End)     => Align.End
      case CssValue.Align(CssTextAlign.Justify) => Align.Justify
    }
    val spacing = values.get(CssProperty.LineHeight).collect {
      case CssValue.Height(CssLineHeight.Multiple(thousandths)) if thousandths > 0 =>
        LineSpacing(LineRule.Multiple(math.max(1, math.round(thousandths * 240.0 / 1000).toInt)))
      case CssValue.Height(CssLineHeight.Exactly(height)) if height.toEmu > 0 =>
        LineSpacing(LineRule.Exactly(height))
    }
    val properties: Vector[FormatProperty] =
      align.map(Alignment(_)).toVector ++
        length(values, CssProperty.MarginTop).filterNot(_.isNegative).map(SpaceBefore(_)) ++
        length(values, CssProperty.MarginBottom).filterNot(_.isNegative).map(SpaceAfter(_)) ++
        indent(CssProperty.MarginLeft, start).map(IndentStart(_)) ++
        indent(CssProperty.MarginRight, end).map(IndentEnd(_)) ++
        length(values, CssProperty.TextIndent).map(FirstLineIndent(_)) ++
        spacing ++
        top.map(BorderTop(_)) ++
        bottom.map(BorderBottom(_)) ++
        start.map(BorderStart(_)) ++
        end.map(BorderEnd(_)) ++
        values.get(CssProperty.BackgroundColor).collect { case CssValue.Colour(colour) =>
          Shading(rgb(colour))
        } ++
        values.get(CssProperty.BreakBefore).collect { case CssValue.Switch(true) =>
          PageBreakBefore(true)
        }
    FormatSet.from(properties)

  /** The node a rule made for an element, with the element's paragraph or cell formatting. */
  def node(element: HtmlFragment.Element, created: EditorNode): EditorNode = created match
    case paragraph: ParagraphNode =>
      val style  = styleOf(element, StyleKind.Paragraph).map(ParagraphStyle(_)).toVector
      val format = blockFormat(element)
      if format.isEmpty && style.isEmpty then paragraph
      else paragraph.copy(format = style.foldLeft(paragraph.format.overlaid(format))(_ + _))
    case heading: HeadingNode =>
      val format = blockFormat(element)
      if format.isEmpty then heading else heading.copy(format = heading.format.overlaid(format))
    case cell: TableCellNode =>
      val values  = declared(element)
      val shading = values.get(CssProperty.BackgroundColor).collect {
        case CssValue.Colour(colour) => CellShading(rgb(colour))
      }
      val align = values.get(CssProperty.VerticalAlign).collect {
        case CssValue.Vertical(CssVerticalAlign.Middle) =>
          CellVerticalAlignment(VerticalAlign.Center)
        case CssValue.Vertical(CssVerticalAlign.Bottom) =>
          CellVerticalAlignment(VerticalAlign.Bottom)
      }
      val added = shading.toVector ++ align
      if added.isEmpty then cell else cell.copy(format = added.foldLeft(cell.format)(_ + _))
    case other => other

  /** The two methods above as the import's presentation reader. */
  val presentation: HtmlPresentationImport = new HtmlPresentationImport:
    def marks(element: HtmlFragment.Element, open: MarkSet, scope: HtmlImportScope): MarkSet =
      DocumentHtmlImport.marks(element, open)
    def node(
        element: HtmlFragment.Element,
        created: EditorNode,
        scope: HtmlImportScope
    ): EditorNode = DocumentHtmlImport.node(element, created)

  // ---------------------------------------------------------------------------------------
  // Rules
  // ---------------------------------------------------------------------------------------

  /** `<sup>` and `<sub>`: raised and lowered text. */
  val superscript: HtmlImportRule =
    HtmlImportRule.mark("html.sup", Set("sup"), VerticalPosition(Script.Superscript))
  val subscript: HtmlImportRule =
    HtmlImportRule.mark("html.sub", Set("sub"), VerticalPosition(Script.Subscript))

  /** Word's namespaced elements, `<o:p>` above all: their text stays, they go without a report. */
  val officeElements: HtmlImportRule = new HtmlImportRule:
    val name                                            = "word.namespaced"
    def handles(element: HtmlFragment.Element): Boolean = element.tag.contains(':')
    def decide(element: HtmlFragment.Element, scope: HtmlImportScope): HtmlImportDecision =
      HtmlImportDecision.Unwrap

  /** The rules this profile adds to the standard ones. */
  val rules: Vector[HtmlImportRule] = Vector(superscript, subscript, officeElements)

  /** The Word profile's import: every standard rule, tables, Word's dialect and the presentation.
    */
  def everything(
      links: LinkUrlPolicy = LinkUrlPolicy.default,
      media: MediaUrlPolicy = MediaUrlPolicy.default
  ): HtmlImportSupport =
    StandardHtmlImport
      .everything(links, media)
      .withRules((TableFormats.htmlImport ++ rules)*)
      .withPresentation(presentation)
