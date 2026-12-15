package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.image.MediaUrlPolicy
import ember.editor.link.LinkUrlPolicy
import ember.editor.list.{ListNode, ListNumbering}
import ember.editor.richtext.{HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.standard.{StandardHtmlImport, TableFormats}
import ember.editor.table.{ColumnSpan, Covered, RowSpan, TableCellNode, TableNode, TableRowNode}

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
  * Its lists, paragraphs with `mso-list`, become lists with a numbering definition ([[wordLists]]).
  * A list in a profile of numbering becomes one with its definition where it names one of the
  * default template's.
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
      // Word names the first, middle and last paragraph of a run of list paragraphs apart.
      .map(
        _.stripPrefix("Mso")
          .stripSuffix("CxSpFirst")
          .stripSuffix("CxSpMiddle")
          .stripSuffix("CxSpLast")
      )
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
    case list: ListNode =>
      element.attributes
        .find(_.name == Numbered)
        .flatMap(found => NumberingId.parse(found.value))
        .filter(definitionIds.contains)
        .fold(list)(id => list.copy(format = list.format + ListNumbering(id)))
    case cell: TableCellNode =>
      val added = cellFormat(element)
      if added.isEmpty then cell else cell.copy(format = cell.format.overlaid(added))
    case table: TableNode =>
      val added = tableFormat(element)
      if added.isEmpty then table else table.copy(format = table.format.overlaid(added))
    case row: TableRowNode =>
      declared(element)
        .get(CssProperty.Height)
        .collect { case CssValue.Size(height) =>
          row.copy(format = row.format + RowHeight(height))
        }
        .getOrElse(row)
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
    override def fragments(parsed: Vector[HtmlFragment]): Vector[HtmlFragment] =
      DocumentHtmlImport.denseTables(DocumentHtmlImport.wordLists(parsed))

  // ---------------------------------------------------------------------------------------
  // Word's lists
  // ---------------------------------------------------------------------------------------

  /** The attribute through which a list rewritten from Word's paragraphs names its definition. */
  private val Numbered = "data-ember-numbering"

  private val definitionIds: Set[NumberingId] = DefaultTemplate.definitions.map(_.definition).toSet

  /** A paragraph of a Word list, without its label: its list, its level (0 to 8) and the label. */
  private final case class WordItem(
      list: String,
      level: Int,
      label: String,
      paragraph: HtmlFragment.Element
  )

  private def wordList(element: HtmlFragment.Element): Option[String] =
    element.attributes.find(_.name == HtmlFragmentParser.WordList).map(_.value)

  private def isLabel(fragment: HtmlFragment): Boolean = fragment match
    case element: HtmlFragment.Element => wordList(element).exists(_.equalsIgnoreCase("ignore"))
    case _                             => false

  /** An element without Word's labels in it and without its `mso-list`; the first label's text. */
  private def unlabelled(element: HtmlFragment.Element): (HtmlFragment.Element, String) =
    val label                                                        = new StringBuilder
    def strip(fragments: Vector[HtmlFragment]): Vector[HtmlFragment] = fragments.flatMap {
      case found: HtmlFragment.Element if isLabel(found) =>
        if label.isEmpty then label ++= HtmlFragmentParser.textOf(found)
        Vector.empty
      case inner: HtmlFragment.Element => Vector(inner.copy(children = strip(inner.children)))
      case other                       => Vector(other)
    }
    val attributes = element.attributes.filterNot(_.name == HtmlFragmentParser.WordList)
    (element.copy(attributes = attributes, children = strip(element.children)), label.toString)

  private def itemOf(element: HtmlFragment.Element): Option[WordItem] =
    if element.tag != "p" then None
    else
      wordList(element).flatMap { value =>
        val parts           = value.split(' ').toVector.filter(_.nonEmpty)
        val (levels, names) = parts.partition(_.toLowerCase.startsWith("level"))
        levels.headOption.flatMap(_.drop(5).toIntOption).filter(l => l >= 1 && l <= 9).map {
          level =>
            val (paragraph, label) = unlabelled(element)
            WordItem(names.mkString(" "), level - 1, label, paragraph)
        }
      }

  /** What a label says: whether it counts, its number and whether it writes the levels above. */
  private final case class LabelKind(ordered: Boolean, start: Int, multilevel: Boolean)

  private def kindOf(label: String): LabelKind =
    val raw     = label.filterNot(char => char.isWhitespace || char == ' ')
    val body    = raw.stripSuffix(".").stripSuffix(")").stripPrefix("(")
    val parts   = body.split('.').toVector
    val digits  = body.nonEmpty && parts.forall(part => part.nonEmpty && part.forall(_.isDigit))
    val letters = body.length < raw.length && body.nonEmpty && body.length <= 5 &&
      body.forall(char => char.isLetter && char < '\u0080')
    val start =
      if digits then parts.last.toIntOption.getOrElse(1)
      else if letters && body.length == 1 && !"iI".contains(body) then
        body.toLowerCase.head - 'a' + 1
      else 1
    LabelKind(digits || letters, math.max(1, start), digits && parts.length > 1)

  /** The list of the items from `items.head` on whose level is at least `level`. */
  private def listAt(
      items: List[WordItem],
      level: Int,
      top: Boolean
  ): (HtmlFragment.Element, List[WordItem]) =
    val kind    = kindOf(items.head.label)
    val entries = scala.collection.mutable.ArrayBuffer.empty[HtmlFragment.Element]
    var rest    = items
    while rest.nonEmpty && rest.head.level >= level do
      val item = rest.head
      if item.level == level then
        entries += HtmlFragment.Element("li", children = Vector(item.paragraph))
        rest = rest.tail
      else
        val (inner, after) = listAt(rest, item.level, top = false)
        if entries.isEmpty then entries += HtmlFragment.Element("li")
        entries(entries.length - 1) = entries.last.copy(children = entries.last.children :+ inner)
        rest = after
    val definition =
      if !top then None
      else if !kind.ordered then Some(DefaultTemplate.Bullets)
      else if kind.multilevel then Some(DefaultTemplate.Outline)
      else Some(DefaultTemplate.Numbers)
    val attributes =
      Option.when(kind.ordered && kind.start != 1)(HtmlAttribute("start", kind.start.toString)) ++
        definition.map(id => HtmlAttribute(Numbered, id.value))
    (
      HtmlFragment.Element(
        if kind.ordered then "ol" else "ul",
        attributes.toVector,
        entries.toVector
      ),
      rest
    )

  private def nested(items: Vector[WordItem]): Vector[HtmlFragment] =
    val lists = Vector.newBuilder[HtmlFragment]
    var rest  = items.toList
    while rest.nonEmpty do
      val (list, after) = listAt(rest, rest.head.level, top = true)
      lists += list
      rest = after
    lists.result()

  /** Word's list paragraphs as the lists they are (docs/WORD-LEVEL-PLAN.md, 5.4 and 5.10).
    *
    * Word writes a list as paragraphs with `mso-list:l0 level1 lfo1` in their style, each with its
    * label in a span marked `mso-list:Ignore` for readers that do not know its lists. Runs of such
    * paragraphs of one list become nested `ol` and `ul` elements, by level; the labels go, and tell
    * the kind, the start and the definition: bullets, numbers or the outline where a label writes
    * the levels above it ("1.1."). A heading Word numbers loses its label: it is numbered through
    * its style, which HTML does not carry.
    */
  def wordLists(fragments: Vector[HtmlFragment]): Vector[HtmlFragment] =
    val out           = Vector.newBuilder[HtmlFragment]
    var pending       = Vector.empty[WordItem]
    def flush(): Unit =
      if pending.nonEmpty then
        out ++= nested(pending)
        pending = Vector.empty
    fragments.foreach {
      case element: HtmlFragment.Element =>
        itemOf(element) match
          case Some(item) =>
            if pending.nonEmpty && pending.head.list != item.list then flush()
            pending :+= item
          case None if isLabel(element) => ()
          case None                     =>
            flush()
            val (cleaned, _) =
              if wordList(element).isDefined || element.children.exists(isLabel) then
                unlabelled(element)
              else (element, "")
            out += cleaned.copy(children = wordLists(cleaned.children))
      case HtmlFragment.Text(value) if pending.nonEmpty && value.forall(_.isWhitespace) => ()
      case other                                                                        =>
        flush()
        out += other
    }
    flush()
    out.result()

  // ---------------------------------------------------------------------------------------
  // Tables
  // ---------------------------------------------------------------------------------------

  /** The attribute of a cell that a merged area covers, which [[denseTables]] writes in. */
  private val CoveredCell = "data-ember-covered"

  /** The attribute through which a table names its column widths in EMU, from [[denseTables]]. */
  private val Widths = "data-ember-widths"

  private def isCell(fragment: HtmlFragment): Boolean = fragment match
    case element: HtmlFragment.Element => element.tag == "td" || element.tag == "th"
    case _                             => false

  /** A `colspan` or `rowspan`, 1 where it is missing or not a number, at most 1000. */
  private def spanOf(element: HtmlFragment.Element, name: String): Int =
    element.attributes
      .find(_.name == name)
      .flatMap(_.value.trim.toIntOption)
      .fold(1)(value => math.max(1, math.min(value, 1000)))

  /** The width a cell states: its `width` in points, or its `width` attribute in pixels. */
  private def widthOf(element: HtmlFragment.Element): Option[Length] =
    declared(element)
      .get(CssProperty.Width)
      .collect { case CssValue.Size(value) => value }
      .orElse(
        element.attributes
          .find(_.name == "width")
          .flatMap(_.value.trim.toIntOption)
          .filter(_ > 0)
          .flatMap(px => Length.ofUnits(px, Length.PerPixel))
      )

  /** The rows of a table, through `thead`, `tbody` and `tfoot`, in order. */
  private def rowsIn(element: HtmlFragment.Element): Vector[HtmlFragment.Element] =
    element.children.flatMap {
      case row: HtmlFragment.Element if row.tag == "tr" => Vector(row)
      case group: HtmlFragment.Element if Set("thead", "tbody", "tfoot").contains(group.tag) =>
        rowsIn(group)
      case _ => Vector.empty
    }

  /** The table with its rows replaced, in order, by `rows`. */
  private def withRows(
      element: HtmlFragment.Element,
      rows: Iterator[HtmlFragment.Element]
  ): HtmlFragment.Element =
    element.copy(children = element.children.map {
      case row: HtmlFragment.Element if row.tag == "tr" => rows.next()
      case group: HtmlFragment.Element if Set("thead", "tbody", "tfoot").contains(group.tag) =>
        withRows(group, rows)
      case other => other
    })

  /** One table as Ember holds it: every row with a cell for each column (D-WL10). */
  private def dense(table: HtmlFragment.Element): HtmlFragment.Element =
    val rows  = rowsIn(table)
    val taken = scala.collection.mutable.HashMap.empty[(Int, Int), String]
    val slots = rows.indices.map(_ => scala.collection.mutable.TreeMap.empty[Int, HtmlFragment])
    val found = scala.collection.mutable.HashMap.empty[Int, Length]
    rows.zipWithIndex.foreach { (row, index) =>
      var column = 0
      // A cell written hidden is one Ember wrote for an area: the area's spans stand for it.
      row.children
        .filter(isCell)
        .collect { case cell: HtmlFragment.Element => cell }
        .filterNot(_.attributes.exists(_.name == "hidden"))
        .foreach { cell =>
          while taken.contains((index, column)) do column += 1
          val across = spanOf(cell, "colspan")
          val down   = math.min(spanOf(cell, "rowspan"), rows.length - index)
          slots(index)(column) = cell
          if across == 1 then widthOf(cell).foreach(width => found.getOrElseUpdate(column, width))
          for
            r <- index until index + down
            c <- column until column + across
            if (r, c) != (index, column)
          do taken((r, c)) = cell.tag
          column += across
        }
    }
    taken.foreach { case ((row, column), tag) =>
      slots(row)(column) = HtmlFragment.Element(tag, Vector(HtmlAttribute(CoveredCell, "")))
    }
    val rewritten = rows.zipWithIndex.map { (row, index) =>
      row.copy(children = slots(index).values.toVector)
    }
    val columns = slots.map(_.keys.maxOption.fold(0)(_ + 1)).maxOption.getOrElse(0)
    val widths  =
      if columns > 0 && (0 until columns).forall(found.contains) then
        Some(HtmlAttribute(Widths, (0 until columns).map(found(_).toEmu).mkString(",")))
      else None
    val result = withRows(table, rewritten.iterator)
    result.copy(attributes = result.attributes ++ widths)

  /** Tables as Ember holds them (docs/WORD-LEVEL-PLAN.md, 5.5 and D-WL10): HTML writes a merged
    * area once, with `colspan` and `rowspan`, and leaves the places it covers out; Ember keeps a
    * covered cell in each of them. The places are written in as empty cells marked covered, and the
    * widths of the columns, where a cell of each states one, go to the table.
    */
  def denseTables(fragments: Vector[HtmlFragment]): Vector[HtmlFragment] = fragments.map {
    case element: HtmlFragment.Element =>
      val inner = element.copy(children = denseTables(element.children))
      if inner.tag == "table" then dense(inner) else inner
    case other => other
  }

  /** The table formatting of an element `dense` and the parser have read. */
  private def tableFormat(element: HtmlFragment.Element): FormatSet =
    val values = declared(element)
    val widths = element.attributes
      .find(_.name == Widths)
      .map(_.value.split(',').toVector.flatMap(_.toIntOption).map(Length.emu))
      .filter(_.nonEmpty)
    val width = values.get(CssProperty.Width).collect {
      case CssValue.Size(value)    => TableWidth(TableMeasure.Fixed(value))
      case CssValue.Percent(share) => TableWidth(TableMeasure.Percent(share))
    }
    val align = element.attributes
      .find(_.name == "align")
      .map(_.value.toLowerCase)
      .collect {
        case "center" => TableAlignment(TableAlign.Center)
        case "right"  => TableAlignment(TableAlign.End)
      }
      .orElse(
        (values.get(CssProperty.MarginLeft), values.get(CssProperty.MarginRight)) match
          case (Some(CssValue.Layout("auto")), Some(CssValue.Layout("auto"))) =>
            Some(TableAlignment(TableAlign.Center))
          case (Some(CssValue.Layout("auto")), _) => Some(TableAlignment(TableAlign.End))
          case _                                  => None
      )
    val indent = length(values, CssProperty.MarginLeft).map(TableIndent(_))
    val layout = values.get(CssProperty.TableLayout).collect { case CssValue.Layout("fixed") =>
      TableLayout(TableLayoutKind.Fixed)
    }
    FormatSet.from(widths.map(ColumnWidths(_)).toVector ++ width ++ align ++ indent ++ layout)

  private def cellFormat(element: HtmlFragment.Element): FormatSet =
    val values  = declared(element)
    val shading = values.get(CssProperty.BackgroundColor).collect { case CssValue.Colour(colour) =>
      CellShading(rgb(colour))
    }
    val valign = element.attributes.find(_.name == "valign").map(_.value.toLowerCase).collect {
      case "middle" | "center" => CssVerticalAlign.Middle
      case "bottom"            => CssVerticalAlign.Bottom
    }
    val align = values
      .get(CssProperty.VerticalAlign)
      .collect { case CssValue.Vertical(found) => found }
      .orElse(valign)
      .collect {
        case CssVerticalAlign.Middle => CellVerticalAlignment(VerticalAlign.Center)
        case CssVerticalAlign.Bottom => CellVerticalAlignment(VerticalAlign.Bottom)
      }
    def edge(property: CssProperty): Option[Border] =
      values.get(property).collect { case CssValue.Edge(value) => borderOf(value, None) }
    val borders = CellBorders(
      edge(CssProperty.BorderTop),
      edge(CssProperty.BorderBottom),
      edge(CssProperty.BorderLeft),
      edge(CssProperty.BorderRight)
    )
    val paddings = Vector(
      CssProperty.PaddingTop,
      CssProperty.PaddingLeft,
      CssProperty.PaddingBottom,
      CssProperty.PaddingRight
    ).map(length(values, _))
    // Word's default margins, which every cell of Ember's output writes, are no margins of the cell.
    val margins = Option
      .when(paddings.exists(_.isDefined)) {
        val Vector(top, start, bottom, end) = paddings.map(_.getOrElse(Length.zero)): @unchecked
        CellSpace(top, start, bottom, end)
      }
      .filterNot(_ == TableLooks.defaultMargins)
      .map(CellMargins(_))
    val spans =
      Option.when(element.attributes.exists(_.name == CoveredCell))(Covered).toVector ++
        Option.when(spanOf(element, "colspan") > 1)(ColumnSpan(spanOf(element, "colspan"))) ++
        Option.when(spanOf(element, "rowspan") > 1)(RowSpan(spanOf(element, "rowspan")))
    FormatSet.from(
      shading.toVector ++ align ++
        Option.when(borders != CellBorders())(borders) ++ margins ++ spans
    )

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
