package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*

/** What the font dialog shows and sets: the character formatting of the selection. Each field is
  * `None` where the selection holds more than one value, as Word leaves a field empty; a dialog
  * sets the fields the user changed and leaves the others.
  *
  * @param size
  *   in points
  * @param underline
  *   the kind of underline, `Some(None)` for none
  * @param script
  *   super- or subscript, `Some(None)` for neither
  */
final case class FontSettings(
    family: Option[String] = None,
    size: Option[Double] = None,
    bold: Option[Boolean] = None,
    italic: Option[Boolean] = None,
    underline: Option[Option[UnderlineKind]] = None,
    underlineColor: Option[Color] = None,
    color: Option[Color] = None,
    strike: Option[Boolean] = None,
    script: Option[Option[Script]] = None,
    smallCaps: Option[Boolean] = None,
    allCaps: Option[Boolean] = None,
    hidden: Option[Boolean] = None
)

object FontSettings:

  /** The settings of resolved runs: a field where all of them agree. */
  def of(runs: Vector[ResolvedRunFormat]): FontSettings =
    def common[A](value: ResolvedRunFormat => A): Option[A] =
      runs.headOption.map(value).filter(first => runs.forall(value(_) == first))
    FontSettings(
      family = common(_.font.fold("")(_.name)).filter(_.nonEmpty),
      size = common(_.size).flatten.map(points),
      bold = common(_.bold),
      italic = common(_.italic),
      underline = common(_.underlineStyle.map(_.kind)),
      underlineColor = common(_.underlineStyle.fold[Color](Color.Auto)(_.color)),
      color = common(_.color),
      strike = common(_.strike),
      script = common(_.script),
      smallCaps = common(_.smallCaps),
      allCaps = common(_.allCaps),
      hidden = common(_.hidden)
    )

  private[actions] def points(length: Length): Double =
    math.round(length.toEmu.toDouble / Length.PerPoint * 100) / 100.0

/** What the paragraph dialog shows and sets: the paragraph formatting of the selection, `None`
  * where its paragraphs differ.
  *
  * @param firstLine
  *   the first line's indent, negative for a hanging indent
  * @param lineSpacing
  *   the rule, `Some(None)` for the style's
  */
final case class ParagraphSettings(
    alignment: Option[Align] = None,
    indentStart: Option[Length] = None,
    indentEnd: Option[Length] = None,
    firstLine: Option[Length] = None,
    spaceBefore: Option[Length] = None,
    spaceAfter: Option[Length] = None,
    lineSpacing: Option[Option[LineRule]] = None,
    contextualSpacing: Option[Boolean] = None
)

object ParagraphSettings:

  /** The settings of resolved paragraphs: a field where all of them agree. */
  def of(blocks: Vector[ResolvedBlockFormat]): ParagraphSettings =
    def common[A](value: ResolvedBlockFormat => A): Option[A] =
      blocks.headOption.map(value).filter(first => blocks.forall(value(_) == first))
    ParagraphSettings(
      alignment = common(_.alignment),
      indentStart = common(_.indentStart),
      indentEnd = common(_.indentEnd),
      firstLine = common(_.firstLineIndent),
      spaceBefore = common(_.spaceBefore),
      spaceAfter = common(_.spaceAfter),
      lineSpacing = common(_.lineSpacing),
      contextualSpacing = common(_.contextualSpacing)
    )
