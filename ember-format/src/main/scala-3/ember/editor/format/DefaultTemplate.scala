package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.StandardMarks

/** The styles a Word user expects, under Word's own style ids (docs/WORD-LEVEL-PLAN.md, 5.3.4), so
  * that an exported file behaves natively in Word. A template is nothing but a document whose head
  * is copied; this is the head a new document of the Word profile starts with.
  *
  * ==The values==
  *
  * Modelled on the default template of Word 2013 to 2021 ("Normal.dotm"): Calibri 11 pt in the
  * document defaults, 8 pt after a paragraph, a line of 1.08; headings in Calibri Light in the blue
  * of the theme's first accent, kept with the next paragraph (D-WL29). The theme is not modelled
  * yet, so the fonts and colours are the values the theme gives. Nothing here was checked against
  * Word itself (Q-WL5); DX1 compares it with a file Word writes.
  */
object DefaultTemplate:

  private def pt(value: Int): Length     = Length.points(value)
  private def tw(value: Int): Length     = Length.twips(value)
  private def id(value: String): StyleId = StyleId(value)
  private def rgb(value: Int): Color.Rgb = Color.rgb(value)
  private val body: FontName             = FontName("Calibri")
  private val headings: FontName         = FontName("Calibri Light")
  private val accent: Color     = Color.Rgb(0x2f5496, Some(ThemeColor("accent1", shade = 0xbf)))
  private val accentDark: Color = Color.Rgb(0x1f3763, Some(ThemeColor("accent1", shade = 0x7f)))
  private def block(properties: FormatProperty*) = FormatSet.of(properties*)
  private def marks(values: TextMark*)           = MarkSet.of(values*)

  /** The style every paragraph that names none uses. */
  val Normal: StyleId = id("Normal")

  /** The style every run that names none uses: Word's empty "Default Paragraph Font". */
  val DefaultParagraphFont: StyleId = id("DefaultParagraphFont")

  /** The default table style. */
  val TableNormal: StyleId = id("TableNormal")

  /** Word's "Table Grid": a single half-point line around every cell; the style of a new table. */
  val TableGrid: StyleId = id("TableGrid")

  /** Word's "Grid Table 4 - Accent 1": a grid in the accent's tint, a first row in the accent,
    * banded rows.
    */
  val GridTable4: StyleId = id("GridTable4-Accent1")

  /** Word's "Plain Table 1": a light grid without a header row of its own, banded rows. */
  val PlainTable1: StyleId = id("PlainTable1")

  /** The style a heading of this level implies (D-WL8): `Heading1` to `Heading6`. */
  def heading(level: Int): StyleId = id(s"Heading$level")

  /** The document defaults (`w:docDefaults`). */
  val defaults: StyleFormat = StyleFormat(
    block(SpaceAfter(pt(8)), LineSpacing(LineRule.Multiple(259))),
    marks(FontFamily(body), FontSize.points(11), Language(LanguageTag("en-US")))
  )

  private def headingStyle(
      level: Int,
      size: Option[FontSize],
      before: Length,
      color: Color,
      italic: Boolean = false
  ): StyleNode =
    StyleNode.of(
      heading(level),
      StyleKind.Paragraph,
      name = s"Heading $level",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(
        block(
          KeepWithNext(true),
          KeepLines(true),
          SpaceBefore(before),
          SpaceAfter(Length.zero),
          OutlineLevel(level)
        ),
        MarkSet.from(
          Vector(FontFamily(headings), TextColor(color)) ++ size ++
            Option.when(italic)(StandardMarks.Emphasis)
        )
      ),
      gallery = true,
      priority = Some(9)
    )

  private val gridLine: Border =
    Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), Color.Auto)

  private val tableGrid: StyleNode = StyleNode.of(
    TableGrid,
    StyleKind.Table,
    name = "Table Grid",
    basedOn = Some(TableNormal),
    format = StyleFormat(
      block(SpaceAfter(Length.zero), LineSpacing.single),
      table = FormatSet.of(TableBorders.grid(gridLine))
    ),
    gallery = true,
    priority = Some(39)
  )

  private val accentLight: Color =
    Color.Rgb(0x8eaadb, Some(ThemeColor("accent1", tint = 0x99)))
  private val accentPale: Color =
    Color.Rgb(0xd9e2f3, Some(ThemeColor("accent1", tint = 0x33)))
  private val accentFill: Color = Color.Rgb(0x4472c4, Some(ThemeColor("accent1")))

  private val gridTable4: StyleNode = StyleNode.of(
    GridTable4,
    StyleKind.Table,
    name = "Grid Table 4 - Accent 1",
    basedOn = Some(TableNormal),
    format = StyleFormat(
      block(SpaceAfter(Length.zero), LineSpacing.single),
      table = FormatSet.of(
        TableBorders.grid(Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), accentLight))
      )
    ),
    regions = Map(
      TableRegion.FirstRow -> StyleFormat(
        marks = marks(
          StandardMarks.Strong,
          TextColor(Color.Rgb(0xffffff, Some(ThemeColor("background1"))))
        ),
        cell = FormatSet.of(
          CellShading(accentFill),
          CellBorders(
            Some(Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), accentFill)),
            Some(Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), accentFill)),
            Some(Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), accentFill)),
            Some(Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), accentFill))
          )
        )
      ),
      TableRegion.LastRow -> StyleFormat(
        marks = marks(StandardMarks.Strong),
        cell = FormatSet.of(
          CellBorders(top =
            Some(Border(BorderStyle.Double, Length.emu(Length.PerPoint / 2), accentFill))
          )
        )
      ),
      TableRegion.FirstColumn     -> StyleFormat(marks = marks(StandardMarks.Strong)),
      TableRegion.LastColumn      -> StyleFormat(marks = marks(StandardMarks.Strong)),
      TableRegion.Band1Vertical   -> StyleFormat(cell = FormatSet.of(CellShading(accentPale))),
      TableRegion.Band1Horizontal -> StyleFormat(cell = FormatSet.of(CellShading(accentPale)))
    ),
    rowBand = Some(1),
    columnBand = Some(1),
    gallery = true,
    priority = Some(49)
  )

  private val plainTable1: StyleNode = StyleNode.of(
    PlainTable1,
    StyleKind.Table,
    name = "Plain Table 1",
    basedOn = Some(TableNormal),
    format = StyleFormat(
      block(SpaceAfter(Length.zero), LineSpacing.single),
      table = FormatSet.of(
        TableBorders.grid(
          Border(BorderStyle.Single, Length.emu(Length.PerPoint / 2), rgb(0xbfbfbf))
        )
      )
    ),
    regions = Map(
      TableRegion.FirstRow        -> StyleFormat(marks = marks(StandardMarks.Strong)),
      TableRegion.LastRow         -> StyleFormat(marks = marks(StandardMarks.Strong)),
      TableRegion.FirstColumn     -> StyleFormat(marks = marks(StandardMarks.Strong)),
      TableRegion.LastColumn      -> StyleFormat(marks = marks(StandardMarks.Strong)),
      TableRegion.Band1Vertical   -> StyleFormat(cell = FormatSet.of(CellShading(rgb(0xf2f2f2)))),
      TableRegion.Band1Horizontal -> StyleFormat(cell = FormatSet.of(CellShading(rgb(0xf2f2f2))))
    ),
    rowBand = Some(1),
    columnBand = Some(1),
    gallery = true,
    priority = Some(41)
  )

  /** The styles, in the order of the sheet. */
  val styles: Vector[StyleNode] = Vector(
    StyleNode.of(
      Normal,
      StyleKind.Paragraph,
      name = "Normal",
      isDefault = true,
      gallery = true,
      priority = Some(0)
    ),
    StyleNode.of(
      DefaultParagraphFont,
      StyleKind.Character,
      name = "Default Paragraph Font",
      isDefault = true,
      priority = Some(1),
      hidden = true
    ),
    StyleNode.of(
      TableNormal,
      StyleKind.Table,
      name = "Normal Table",
      isDefault = true,
      format = StyleFormat(table = FormatSet.of(TableCellMargins(TableLooks.defaultMargins))),
      priority = Some(99),
      hidden = true
    ),
    tableGrid,
    gridTable4,
    plainTable1,
    headingStyle(1, Some(FontSize.points(16)), pt(12), accent),
    headingStyle(2, Some(FontSize.points(13)), pt(2), accent),
    headingStyle(3, Some(FontSize.points(12)), pt(2), accentDark),
    headingStyle(4, None, pt(2), accent, italic = true),
    headingStyle(5, None, pt(2), accent),
    headingStyle(6, None, pt(2), accentDark),
    StyleNode.of(
      id("Title"),
      StyleKind.Paragraph,
      name = "Title",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(
        block(SpaceAfter(Length.zero), LineSpacing.single, ContextualSpacing(true)),
        marks(FontFamily(headings), FontSize.points(28), CharacterSpacing(Length.emu(-6350)))
      ),
      gallery = true,
      priority = Some(10)
    ),
    StyleNode.of(
      id("Subtitle"),
      StyleKind.Paragraph,
      name = "Subtitle",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(
        block(SpaceAfter(pt(8))),
        marks(TextColor(rgb(0x5a5a5a)), CharacterSpacing(Length.emu(9525)))
      ),
      gallery = true,
      priority = Some(11)
    ),
    StyleNode.of(
      id("Quote"),
      StyleKind.Paragraph,
      name = "Quote",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(
        block(
          SpaceBefore(pt(10)),
          SpaceAfter(pt(8)),
          IndentStart(tw(864)),
          IndentEnd(tw(864)),
          Alignment(Align.Center)
        ),
        marks(StandardMarks.Emphasis, TextColor(rgb(0x404040)))
      ),
      gallery = true,
      priority = Some(29)
    ),
    StyleNode.of(
      id("ListParagraph"),
      StyleKind.Paragraph,
      name = "List Paragraph",
      basedOn = Some(Normal),
      format = StyleFormat(block(IndentStart(tw(720)), ContextualSpacing(true))),
      gallery = true,
      priority = Some(34)
    ),
    StyleNode.of(
      id("Caption"),
      StyleKind.Paragraph,
      name = "Caption",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(
        block(SpaceAfter(pt(10)), LineSpacing.single),
        marks(StandardMarks.Emphasis, TextColor(rgb(0x44546a)), FontSize.points(9))
      ),
      priority = Some(35)
    ),
    StyleNode.of(
      id("Header"),
      StyleKind.Paragraph,
      name = "Header",
      basedOn = Some(Normal),
      format = StyleFormat(
        block(
          TabStops.of(TabStop(tw(4680), TabAlign.Center), TabStop(tw(9360), TabAlign.End)),
          SpaceAfter(Length.zero),
          LineSpacing.single
        )
      ),
      priority = Some(99)
    ),
    StyleNode.of(
      id("Footer"),
      StyleKind.Paragraph,
      name = "Footer",
      basedOn = Some(Normal),
      format = StyleFormat(
        block(
          TabStops.of(TabStop(tw(4680), TabAlign.Center), TabStop(tw(9360), TabAlign.End)),
          SpaceAfter(Length.zero),
          LineSpacing.single
        )
      ),
      priority = Some(99)
    ),
    StyleNode.of(
      id("FootnoteText"),
      StyleKind.Paragraph,
      name = "Footnote Text",
      basedOn = Some(Normal),
      format = StyleFormat(
        block(SpaceAfter(Length.zero), LineSpacing.single),
        marks(FontSize.points(10))
      ),
      priority = Some(99)
    ),
    StyleNode.of(
      id("Hyperlink"),
      StyleKind.Character,
      name = "Hyperlink",
      basedOn = Some(DefaultParagraphFont),
      format = StyleFormat(marks = marks(TextColor(rgb(0x0563c1)), StandardMarks.Underline)),
      priority = Some(99)
    ),
    StyleNode.of(
      id("TOC1"),
      StyleKind.Paragraph,
      name = "TOC 1",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(block(SpaceAfter(pt(5)))),
      priority = Some(39)
    ),
    StyleNode.of(
      id("TOC2"),
      StyleKind.Paragraph,
      name = "TOC 2",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(block(SpaceAfter(pt(5)), IndentStart(tw(220)))),
      priority = Some(39)
    ),
    StyleNode.of(
      id("TOC3"),
      StyleKind.Paragraph,
      name = "TOC 3",
      basedOn = Some(Normal),
      next = Some(Normal),
      format = StyleFormat(block(SpaceAfter(pt(5)), IndentStart(tw(440)))),
      priority = Some(39)
    )
  )

  /** The style sheet of a new document: the defaults and the styles. */
  val sheet: StyleSheet = StyleSheet(defaults, styles)

  /** The head part that holds them. */
  val sheetNode: StyleSheetNode = StyleSheetNode.of(defaults, styles)

  // -------------------------------------------------------------------------------------------
  // Numbering (docs/WORD-LEVEL-PLAN.md, 5.4)
  // -------------------------------------------------------------------------------------------

  /** The bullets of the toolbar: a dot, a circle, a square, and again. */
  val Bullets: NumberingId = NumberingId("bullets")

  /** The numbers of the toolbar: 1., a., i., and again. */
  val Numbers: NumberingId = NumberingId("numbers")

  /** A multilevel list: 1., 1.1., 1.1.1. */
  val Outline: NumberingId = NumberingId("outline")

  /** Numbered headings: 1, 1.1, 1.1.1, each level linked to its heading style. */
  val Headings: NumberingId = NumberingId("headings")

  private def indents(start: Int, hanging: Int): FormatSet =
    block(IndentStart(tw(start)), FirstLineIndent(tw(-hanging)))

  private val bulletCharacters = Vector("\u2022", "\u25e6", "\u25aa")

  private val listFormats =
    Vector(NumberFormat.Decimal, NumberFormat.LowerLetter, NumberFormat.LowerRoman)

  // Word's multilevel list "1. 1.1. 1.1.1." indents its levels by these, in twips.
  private val outlineStarts   = Vector(360, 792, 1224, 1728, 2232, 2736, 3240, 3744, 4320)
  private val outlineHangings = Vector(360, 432, 504, 648, 792, 936, 1080, 1224, 1440)

  private def outlinePattern(level: Int, end: String): String =
    (1 to level + 1).map(n => s"%$n").mkString(".") + end

  /** The definitions of a new document. */
  val definitions: Vector[NumberingDefinitionNode] = Vector(
    NumberingDefinitionNode.of(
      Bullets,
      Vector.tabulate(9)(level =>
        NumberingLevel(
          NumberFormat.Bullet,
          bulletCharacters(level % 3),
          block = indents(720 * (level + 1), 360)
        )
      ),
      "Bullets"
    ),
    NumberingDefinitionNode.of(
      Numbers,
      Vector.tabulate(9)(level =>
        NumberingLevel(
          listFormats(level % 3),
          s"%${level + 1}.",
          block = indents(720 * (level + 1), 360)
        )
      ),
      "Numbers"
    ),
    NumberingDefinitionNode.of(
      Outline,
      Vector.tabulate(9)(level =>
        NumberingLevel(
          NumberFormat.Decimal,
          outlinePattern(level, "."),
          block = indents(outlineStarts(level), outlineHangings(level))
        )
      ),
      "Outline"
    ),
    NumberingDefinitionNode.of(
      Headings,
      Vector.tabulate(9)(level =>
        NumberingLevel(
          NumberFormat.Decimal,
          outlinePattern(level, ""),
          block = indents(432 + 144 * level, 432 + 144 * level),
          // The template has six heading styles, as the rich-text profile has six levels.
          linkedStyle = Option.when(level < 6)(heading(level + 1))
        )
      ),
      "Numbered headings"
    )
  )

  /** The head part that holds the definitions. */
  val numberingNode: NumberingSheetNode = NumberingSheetNode.of(definitions)

  /** The nodes of the template's head parts: the style sheet and its styles, then the numbering
    * sheet and its definitions.
    */
  val nodes: Vector[EditorNode] = (sheetNode +: styles) ++ (numberingNode +: definitions)

  /** The template's head parts, in the order of [[nodes]]. */
  val parts: Vector[NodeId] = Vector(sheetNode.id, numberingNode.id)

  /** A head with this id that holds the template's parts: with [[nodes]], the head of a new
    * document.
    */
  def headOf(id: NodeId): HeadNode = HeadNode(id, parts)
