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
      priority = Some(99),
      hidden = true
    ),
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

  /** The nodes of the template's head part: the sheet first, then its styles. */
  val nodes: Vector[EditorNode] = sheetNode +: styles
