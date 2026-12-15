package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.StandardMarks

/** What the resolver met that a document should not hold. None of it stops the resolution. */
enum FormatDiagnostic:

  /** A block or run names a style that is not there, or is of another kind. */
  case MissingStyle(kind: StyleKind, id: StyleId)

  /** A style is based on one that is not there or is of another kind: it is a root. */
  case BasedOnIgnored(style: StyleId, parent: StyleId)

  /** A chain of styles closes on itself; the resolver ends it where it would. */
  case BasedOnCycle(style: StyleId)

  /** A numbering names a definition or a level that is not there. */
  case MissingNumbering(definition: NumberingId, level: Int)

/** A paragraph as the resolver sees it: its own formatting, with the style and the numbering it
  * names in it, its place in a table if it has one, and the numbered list it is an item of.
  */
final case class ParagraphInput(
    format: FormatSet = FormatSet.empty,
    place: Option[TablePlace] = None,
    list: Option[ListPlace] = None
)

/** A run as the resolver sees it: its own marks, the character style it names and its "offs" among
  * them.
  */
final case class RunInput(marks: MarkSet = MarkSet.empty)

/** The block formatting of a paragraph with every level of the hierarchy laid in
  * (docs/WORD-LEVEL-PLAN.md, 5.3.5): what the views and the composer read.
  *
  * The accessors give the standard vocabulary with its defaults, closed and typed; [[format]] keeps
  * the open set, for what other extensions contribute. It holds no style reference, no numbering
  * and no tab stops: those are the fields beside it.
  *
  * @param style
  *   the paragraph style that applies: the one the paragraph names, or the default
  * @param tabStops
  *   the stops of every level, and the one a hanging indent brings with it
  * @param labelMarks
  *   the marks of the numbering label, if the paragraph is numbered
  */
final case class ResolvedBlockFormat(
    format: FormatSet,
    style: Option[StyleId],
    numbering: Option[Numbering.Numbered],
    tabStops: Vector[TabStop],
    labelMarks: MarkSet,
    diagnostics: Vector[FormatDiagnostic]
):

  def alignment: Align        = format.get(Alignment).fold(Align.Start)(_.align)
  def direction: Direction    = format.get(TextDirection).fold(Direction.LeftToRight)(_.direction)
  def indentStart: Length     = format.get(IndentStart).fold(Length.zero)(_.length)
  def indentEnd: Length       = format.get(IndentEnd).fold(Length.zero)(_.length)
  def firstLineIndent: Length = format.get(FirstLineIndent).fold(Length.zero)(_.length)
  def spaceBefore: Length     = format.get(SpaceBefore).fold(Length.zero)(_.length)
  def spaceAfter: Length      = format.get(SpaceAfter).fold(Length.zero)(_.length)
  def lineSpacing: Option[LineRule] = format.get(LineSpacing).map(_.rule)
  def contextualSpacing: Boolean    = format.get(ContextualSpacing).exists(_.on)
  def keepWithNext: Boolean         = format.get(KeepWithNext).exists(_.on)
  def keepLines: Boolean            = format.get(KeepLines).exists(_.on)
  def pageBreakBefore: Boolean      = format.get(PageBreakBefore).exists(_.on)
  def widowControl: Boolean         = format.get(WidowControl).exists(_.on)
  def suppressHyphenation: Boolean  = format.get(SuppressHyphenation).exists(_.on)
  def outlineLevel: Option[Int]     = format.get(OutlineLevel).map(_.level)

  /** A side's border, where it has a line. */
  def borderTop: Option[Border]     = drawn(format.get(BorderTop).map(_.border))
  def borderBottom: Option[Border]  = drawn(format.get(BorderBottom).map(_.border))
  def borderStart: Option[Border]   = drawn(format.get(BorderStart).map(_.border))
  def borderEnd: Option[Border]     = drawn(format.get(BorderEnd).map(_.border))
  def borderBetween: Option[Border] = drawn(format.get(BorderBetween).map(_.border))

  /** The background, where it has one. */
  def shading: Option[Color.Rgb] = format.get(Shading).map(_.fill).collect { case rgb: Color.Rgb =>
    rgb
  }

  private def drawn(border: Option[Border]): Option[Border] =
    border.filter(_.style != BorderStyle.Nil)

/** The marks of a run with every level laid in (docs/WORD-LEVEL-PLAN.md, 5.3.5): no "off" and no
  * style reference is left. The accessors read the standard vocabulary; [[marks]] keeps the open
  * set.
  */
final case class ResolvedRunFormat(marks: MarkSet, diagnostics: Vector[FormatDiagnostic]):

  def bold: Boolean      = marks.contains(StandardMarks.Strong.markId)
  def italic: Boolean    = marks.contains(StandardMarks.Emphasis.markId)
  def underline: Boolean = marks.contains(StandardMarks.Underline.markId)
  def strike: Boolean    = marks.contains(StandardMarks.Strike.markId)
  def code: Boolean      = marks.contains(StandardMarks.InlineCode.markId)
  def allCaps: Boolean   = marks.contains(AllCaps.markId)
  def smallCaps: Boolean = marks.contains(SmallCaps.markId)
  def hidden: Boolean    = marks.contains(Hidden.markId)
  def noProof: Boolean   = marks.contains(NoProof.markId)

  /** How the run is underlined, where it is: single in the text's colour unless a style says. */
  def underlineStyle: Option[UnderlineStyle] =
    Option.when(underline)(
      marks
        .get(UnderlineStyle.markId)
        .collect { case style: UnderlineStyle => style }
        .getOrElse(
          UnderlineStyle(UnderlineKind.Single)
        )
    )

  def font: Option[FontName] =
    marks.get(FontFamily.markId).collect { case FontFamily(font) => font }
  def size: Option[Length] = marks.get(FontSize.markId).collect { case FontSize(size) => size }

  /** The colour of the text; `Auto` where nothing says. */
  def color: Color = marks
    .get(TextColor.markId)
    .collect { case TextColor(color) => color }
    .getOrElse(
      Color.Auto
    )

  /** The background, where it has one. */
  def highlight: Option[Color.Rgb] =
    marks.get(Highlight.markId).collect { case Highlight(rgb: Color.Rgb) => rgb }

  def script: Option[Script] =
    marks.get(VerticalPosition.markId).collect { case VerticalPosition(script) => script }

  def spacing: Option[Length] =
    marks.get(CharacterSpacing.markId).collect { case CharacterSpacing(spacing) => spacing }

  def language: Option[LanguageTag] = marks.get(Language.markId).collect { case Language(tag) =>
    tag
  }

/** The formatting of a table with its style's laid in. */
final case class ResolvedTableFormat(format: FormatSet, diagnostics: Vector[FormatDiagnostic])

/** The formatting of a table cell with the table style's regions laid in. */
final case class ResolvedCellFormat(format: FormatSet, diagnostics: Vector[FormatDiagnostic]):

  /** The background, where it has one. */
  def shading: Option[Color.Rgb] =
    format.get(CellShading).map(_.fill).collect { case rgb: Color.Rgb => rgb }

  def verticalAlign: VerticalAlign =
    format.get(CellVerticalAlignment).fold(VerticalAlign.Top)(_.align)
