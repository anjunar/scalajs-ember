package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.html.*
import ember.editor.richtext.StandardMarks

/** Resolved formatting as typed CSS (docs/WORD-LEVEL-PLAN.md, 5.3.6): what a text block and a run
  * of the Word profile write as their presentation, in the editor and in the HTML export alike.
  *
  * ==Who writes what==
  *
  *   - A text block writes its paragraph formatting and the character formatting its runs inherit:
  *     the font, size and colour its style and the document defaults give (the formatting of Word's
  *     paragraph mark). Spacing is always written, so that the user agent's margins of `p` and `h1`
  *     never show, and a heading writes `font-weight: 400` against the user agent's bold.
  *   - A run writes what differs from its block, and what CSS does not inherit: its background, its
  *     position, the kind of its underline, hidden.
  *   - Bold, italic, a plain underline, strike-through and inline code stay the semantic inner tags
  *     of the rich-text profile (`strong`, `em`, `u`, `s`, `code`), so that a reader without
  *     styles, a mail client and a screen reader keep them. They are the run's resolved marks, not
  *     its own: a run that a style makes bold is `strong`, one whose "off" cancels its style's bold
  *     is not. An underline of another kind or colour is written as CSS instead, because the user
  *     agent's `u` would draw it single and in the text's colour (D-WL33).
  *
  * ==Line spacing==
  *
  * Word's "multiple" multiplies the font's own line height, CSS's a bare number the font size. In
  * the editor a multiple is written against the line height of the block's font ([[FontMetrics]]),
  * so that the browser shows the lines as Word and JavaFX do. The HTML export writes it as Word's
  * own HTML does, the multiple itself (`107%` for 1.07), so that what Word and Outlook read back is
  * the multiple they wrote (D-WL34). "At least" and "exactly" are a length.
  */
object FormatCss:

  // ---------------------------------------------------------------------------------------
  // Values
  // ---------------------------------------------------------------------------------------

  def color(value: Color.Rgb): CssColor = CssColor.rgb(value.value)

  /** A border side as CSS draws it: the closest of CSS's four styles (D-WL33). */
  def border(value: Border): CssBorder =
    if value.style == BorderStyle.Nil then CssBorder.None
    else CssBorder.Line(borderStyle(value.style), value.width, borderColor(value.color))

  private def borderColor(value: Color): CssColor = value match
    case rgb: Color.Rgb => color(rgb)
    case Color.Auto     => CssColor.rgb(0)

  private def borderStyle(value: BorderStyle): CssBorderStyle =
    value match
      case BorderStyle.Dotted => CssBorderStyle.Dotted
      case BorderStyle.Dashed | BorderStyle.DashSmallGap | BorderStyle.DotDash |
          BorderStyle.DotDotDash | BorderStyle.DashDotStroked =>
        CssBorderStyle.Dashed
      case BorderStyle.Double | BorderStyle.Triple | BorderStyle.ThinThickSmallGap |
          BorderStyle.ThickThinSmallGap | BorderStyle.ThinThickThinSmallGap |
          BorderStyle.ThinThickMediumGap | BorderStyle.ThickThinMediumGap |
          BorderStyle.ThinThickThinMediumGap | BorderStyle.ThinThickLargeGap |
          BorderStyle.ThickThinLargeGap | BorderStyle.ThinThickThinLargeGap |
          BorderStyle.DoubleWave =>
        CssBorderStyle.Double
      case _ => CssBorderStyle.Solid

  /** The family list of a font: its name, its East Asian and complex-script names, and the generic
    * family that comes closest.
    */
  def fontFamily(font: FontName): CssDeclaration =
    val names = (Vector(font.name) ++ font.eastAsian ++ font.complex).distinct
    Css.fontFamily(names, Some(FontMetrics.genericOf(font.name)))

  /** How an underline is drawn, where it is not CSS's plain one. */
  def decorationStyle(kind: UnderlineKind): CssDecorationStyle = kind match
    case UnderlineKind.Double                             => CssDecorationStyle.Double
    case UnderlineKind.Dotted | UnderlineKind.DottedHeavy => CssDecorationStyle.Dotted
    case UnderlineKind.Wave | UnderlineKind.WavyHeavy | UnderlineKind.WavyDouble =>
      CssDecorationStyle.Wavy
    case UnderlineKind.Dash | UnderlineKind.DashedHeavy | UnderlineKind.DashLong |
        UnderlineKind.DashLongHeavy | UnderlineKind.DotDash | UnderlineKind.DashDotHeavy |
        UnderlineKind.DotDotDash | UnderlineKind.DashDotDotHeavy =>
      CssDecorationStyle.Dashed
    case UnderlineKind.Single | UnderlineKind.Words | UnderlineKind.Thick =>
      CssDecorationStyle.Solid

  /** Whether an underline needs CSS: of another kind than single, or in a colour of its own. */
  def styledUnderline(style: UnderlineStyle): Boolean =
    decorationStyle(style.kind) != CssDecorationStyle.Solid || style.color != Color.Auto

  // ---------------------------------------------------------------------------------------
  // Blocks
  // ---------------------------------------------------------------------------------------

  /** The paragraph formatting of a text block on its own, `font` its runs' font, for the line
    * height.
    */
  def block(
      format: ResolvedBlockFormat,
      font: Option[FontName],
      profile: RenderProfile
  ): Vector[CssDeclaration] = block(format, BlockBox.of(format), font, profile)

  /** The paragraph formatting of a text block whose box ([[BlockBox]]) its neighbours shaped. */
  def block(
      format: ResolvedBlockFormat,
      box: BlockBox,
      font: Option[FontName],
      profile: RenderProfile
  ): Vector[CssDeclaration] =
    val align = format.alignment match
      case Align.Start                      => None
      case Align.Center                     => Some(CssTextAlign.Center)
      case Align.End                        => Some(CssTextAlign.End)
      case Align.Justify | Align.Distribute => Some(CssTextAlign.Justify)

    val lineHeight = format.lineSpacing.map {
      case LineRule.Multiple(per240) =>
        val factor =
          if profile == RenderProfile.Editor then FontMetrics.lineFactor(font) else 1000
        CssLineHeight.Multiple(math.round(per240.toDouble * factor / 240).toInt)
      case LineRule.AtLeast(height) => CssLineHeight.Exactly(height)
      case LineRule.Exactly(height) => CssLineHeight.Exactly(height)
    }

    // Word draws a side's border `space` away from the text, which stays at its indent: the
    // border and its space go into the margin (see BlockBox).
    def padded(value: Length, write: Length => CssDeclaration, drawn: Boolean) =
      Option.when(drawn || value != Length.zero)(write(value))
    val borders =
      box.top.map(side => Css.borderTop(border(side))).toVector ++
        padded(box.paddingTop, Css.paddingTop, box.top.isDefined) ++
        box.bottom.map(side => Css.borderBottom(border(side))) ++
        padded(box.paddingBottom, Css.paddingBottom, box.bottom.isDefined) ++
        box.start.map(side => Css.borderStart(border(side))) ++
        padded(box.paddingStart, Css.paddingStart, box.start.isDefined) ++
        box.end.map(side => Css.borderEnd(border(side))) ++
        padded(box.paddingEnd, Css.paddingEnd, box.end.isDefined)

    align.map(Css.textAlign).toVector ++
      Vector(Css.marginTop(box.spaceBefore), Css.marginBottom(box.spaceAfter)) ++
      Option.when(box.marginStart != Length.zero)(Css.marginStart(box.marginStart)) ++
      Option.when(box.marginEnd != Length.zero)(Css.marginEnd(box.marginEnd)) ++
      Option.when(box.firstLine != Length.zero)(Css.textIndent(box.firstLine)) ++
      lineHeight.map(Css.lineHeight) ++
      borders ++
      box.shading.map(fill => Css.backgroundColor(color(fill))) ++
      Option.when(format.pageBreakBefore)(Css.pageBreakBefore(true))

  // ---------------------------------------------------------------------------------------
  // Runs
  // ---------------------------------------------------------------------------------------

  /** What a block's runs inherit from it: the formatting its own runs start from, without the marks
    * that are tags.
    */
  def inherited(run: ResolvedRunFormat): Vector[CssDeclaration] =
    run.font.map(fontFamily).toVector ++
      run.size.map(Css.fontSize) ++
      (run.color match
        case rgb: Color.Rgb => Some(Css.color(color(rgb)))
        case Color.Auto     => None) ++
      run.spacing.map(Css.letterSpacing) ++
      Option.when(run.allCaps)(Css.allCaps(true)) ++
      Option.when(run.smallCaps)(Css.smallCaps(true))

  /** The value that cancels an inherited declaration of this property. */
  private def reset(property: CssProperty): Option[CssDeclaration] = property match
    case CssProperty.Color         => Some(Css.color(CssColor.rgb(0)))
    case CssProperty.LetterSpacing => Some(Css.letterSpacing(Length.zero))
    case CssProperty.TextTransform => Some(Css.allCaps(false))
    case CssProperty.FontVariant   => Some(Css.smallCaps(false))
    case _                         => None

  /** A run's presentation in a block whose runs start from `base`.
    *
    * Hidden text is left out of the export (`display: none`). The editor shows it as Word does with
    * its formatting marks shown, with a dotted underline: text the caret cannot reach would be text
    * that cannot be edited.
    */
  def run(
      run: ResolvedRunFormat,
      base: ResolvedRunFormat,
      profile: RenderProfile = RenderProfile.Content
  ): Vector[CssDeclaration] =
    val mine   = inherited(run)
    val theirs = inherited(base)
    val differ = mine.filterNot(theirs.contains)
    val resets = theirs
      .filterNot(declaration => mine.exists(_.property eq declaration.property))
      .flatMap(declaration => reset(declaration.property))

    // A raised or lowered run is set smaller, as Word sets it: two thirds of its size.
    val shifted = run.script.map {
      case Script.Superscript => CssVerticalAlign.Super
      case Script.Subscript   => CssVerticalAlign.Sub
    }
    val sized = shifted.flatMap(_ => run.size) match
      case Some(size) =>
        (differ.filterNot(_.property eq CssProperty.FontSize) :+
          Css.fontSize(Length.emu(size.toEmu * 2 / 3)))
      case None => differ

    val marked    = run.hidden && profile == RenderProfile.Editor
    val underline = run.underlineStyle.filter(styledUnderline).toVector.flatMap { style =>
      Vector(Css.textLines(Set(CssTextLine.Underline))) ++
        Option.when(decorationStyle(style.kind) != CssDecorationStyle.Solid)(
          Css.decorationStyle(decorationStyle(style.kind))
        ) ++
        (style.color match
          case rgb: Color.Rgb => Some(Css.decorationColor(color(rgb)))
          case Color.Auto     => None)
    }

    sized ++ resets ++
      run.highlight.map(fill => Css.backgroundColor(color(fill))) ++
      shifted.map(Css.verticalAlign) ++
      underline ++
      Option.when(marked && underline.isEmpty)(Css.textLines(Set(CssTextLine.Underline))) ++
      Option.when(marked && underline.isEmpty)(Css.decorationStyle(CssDecorationStyle.Dotted)) ++
      Option.when(run.hidden && !marked)(Css.hidden)

  /** The inner tags of a run: its resolved bold, italic, plain underline, strike and code. */
  def tags(run: ResolvedRunFormat): MarkSet =
    val tagged = Vector(
      Option.when(run.bold)(StandardMarks.Strong),
      Option.when(run.italic)(StandardMarks.Emphasis),
      Option.when(run.underlineStyle.exists(style => !styledUnderline(style)))(
        StandardMarks.Underline
      ),
      Option.when(run.strike)(StandardMarks.Strike),
      Option.when(run.code)(StandardMarks.InlineCode)
    ).flatten
    MarkSet.from(tagged)

/** What CSS needs to know of a font and cannot ask: its generic family, and the height of its line
  * against its size (docs/WORD-LEVEL-PLAN.md, 5.3.6, D-WL34).
  *
  * The line heights are the fonts' own metrics, ascender plus descender plus line gap over the em:
  * Calibri 2500 / 2048, Arial and Times New Roman 2355 / 2048, Courier New 2320 / 2048. A font not
  * listed is taken as 1.2. The page view of WL5 measures the font instead.
  */
object FontMetrics:

  private val serif = Set(
    "times new roman",
    "cambria",
    "georgia",
    "garamond",
    "book antiqua",
    "palatino linotype",
    "constantia",
    "century schoolbook"
  )

  private val monospace = Set("courier new", "consolas", "lucida console", "courier")

  private val factors: Map[String, Int] = Map(
    "calibri"         -> 1221,
    "calibri light"   -> 1221,
    "arial"           -> 1150,
    "times new roman" -> 1150,
    "courier new"     -> 1133
  )

  /** The generic family a font falls back to. */
  def genericOf(name: String): CssGenericFamily =
    val key = name.toLowerCase
    if serif(key) then CssGenericFamily.Serif
    else if monospace(key) then CssGenericFamily.Monospace
    else CssGenericFamily.SansSerif

  /** The height of the font's line in thousandths of its size. */
  def lineFactor(font: Option[FontName]): Int =
    font.flatMap(found => factors.get(found.name.toLowerCase)).getOrElse(1200)
