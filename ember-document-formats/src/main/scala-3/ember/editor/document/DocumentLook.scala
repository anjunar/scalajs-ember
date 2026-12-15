package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*

/** One side of a block's border as it is drawn: its width in pixels and its colour. */
final case class EdgeLook(width: Double, color: Int)

/** How a block of the Word profile looks, in CSS pixels, 96 to the inch, as the browser's CSS box
  * model has it: margins outside the border, padding inside it, the first line's indent from the
  * text's edge.
  *
  * @param align
  *   `left`, `center`, `right` or `justify` (distributed text is justified)
  * @param linePitch
  *   from one line to the next, for the block's own font; its single line is the font's metrics
  *   ([[FontMetrics]])
  * @param color
  *   colours are `0xRRGGBB`
  */
final case class BlockLook(
    align: String,
    marginTop: Double,
    marginRight: Double,
    marginBottom: Double,
    marginLeft: Double,
    paddingTop: Double,
    paddingRight: Double,
    paddingBottom: Double,
    paddingLeft: Double,
    borderTop: Option[EdgeLook],
    borderRight: Option[EdgeLook],
    borderBottom: Option[EdgeLook],
    borderLeft: Option[EdgeLook],
    background: Option[Int],
    firstLine: Double,
    linePitch: Double
)

/** How a run of the Word profile looks.
  *
  * @param family
  *   the font's name, without a fallback
  * @param size
  *   in pixels, before a raised or lowered run is set smaller
  * @param underline
  *   `single`, `double`, `thick`, `dotted`, `dashed` or `wavy`: the closest of these to Word's
  *   seventeen kinds; hidden text shows a dotted one
  * @param script
  *   `baseline`, `super` or `sub`
  * @param caps
  *   `none`, `all` or `small`
  */
final case class RunLook(
    family: String,
    size: Double,
    bold: Boolean,
    italic: Boolean,
    underline: Option[String],
    underlineColor: Option[Int],
    strike: Boolean,
    color: Int,
    background: Option[Int],
    script: String,
    caps: String,
    hidden: Boolean
)

/** What every view of the Word profile shows, worked out from the model alone (WL2 of
  * docs/WORD-LEVEL-PLAN.md: a document formatted on one platform shows the same formatting on the
  * other). The browser's tests hold its computed styles against it, JavaFX's tests its nodes; so
  * the two views agree with each other by agreeing with this.
  *
  * It is a yardstick, not a renderer: `FormatCss` writes the CSS and `ember-fx-document` sets the
  * nodes, each in its own terms.
  */
object DocumentLook:

  /** A length in pixels, 96 to the inch. */
  def px(length: Length): Double = length.toEmu.toDouble / Length.PerPixel

  /** Word's default font size, where nothing names one: 11 points. */
  val defaultSize: Double = px(Length.points(11))

  private def rgb(color: Color): Int = color match
    case value: Color.Rgb => value.value
    case Color.Auto       => 0x000000

  private def edge(side: Option[Border]): Option[EdgeLook] =
    side.map(border => EdgeLook(px(border.width), rgb(border.color)))

  /** The closest common stroke to an underline kind. */
  def stroke(kind: UnderlineKind): String = kind match
    case UnderlineKind.Single | UnderlineKind.Words                              => "single"
    case UnderlineKind.Thick                                                     => "thick"
    case UnderlineKind.Double                                                    => "double"
    case UnderlineKind.Dotted | UnderlineKind.DottedHeavy                        => "dotted"
    case UnderlineKind.Wave | UnderlineKind.WavyHeavy | UnderlineKind.WavyDouble => "wavy"
    case _                                                                       => "dashed"

  /** The distance between lines of a font at a size under a rule of line spacing. */
  def linePitch(rule: Option[LineRule], font: Option[FontName], size: Double): Double =
    val single = size * FontMetrics.lineFactor(font) / 1000
    rule match
      case None                         => single
      case Some(LineRule.Multiple(m))   => single * m / 240
      case Some(LineRule.Exactly(line)) => px(line)
      case Some(LineRule.AtLeast(line)) => math.max(px(line), single)

  /** How a text block looks in a document. */
  def block(document: DocumentRead, id: NodeId, context: FormatContext): BlockLook =
    val format = context.block(document, id)
    val box    = BlockBox.of(document, id, context)
    val base   = context.textWith(document, id, MarkSet.empty)
    BlockLook(
      align = format.alignment match
        case Align.Start                      => "left"
        case Align.Center                     => "center"
        case Align.End                        => "right"
        case Align.Justify | Align.Distribute => "justify"
      ,
      marginTop = px(box.spaceBefore),
      marginRight = px(box.marginEnd),
      marginBottom = px(box.spaceAfter),
      marginLeft = px(box.marginStart),
      paddingTop = px(box.paddingTop),
      paddingRight = px(box.paddingEnd),
      paddingBottom = px(box.paddingBottom),
      paddingLeft = px(box.paddingStart),
      borderTop = edge(box.top),
      borderRight = edge(box.end),
      borderBottom = edge(box.bottom),
      borderLeft = edge(box.start),
      background = box.shading.map(_.value),
      firstLine = px(box.firstLine),
      linePitch = linePitch(format.lineSpacing, base.font, base.size.map(px).getOrElse(defaultSize))
    )

  /** How a run looks in a document. */
  def run(document: DocumentRead, run: TextNode, context: FormatContext): RunLook =
    val format = context.textWith(document, run.id, run.marks)
    RunLook(
      family = format.font.fold("")(_.name),
      size = format.size.map(px).getOrElse(defaultSize),
      bold = format.bold,
      italic = format.italic,
      underline = format.underlineStyle
        .map(style => stroke(style.kind))
        .orElse(Option.when(format.hidden)("dotted")),
      underlineColor = format.underlineStyle.map(_.color).collect { case value: Color.Rgb =>
        value.value
      },
      strike = format.strike,
      color = rgb(format.color),
      background = format.highlight.map(_.value),
      script = format.script match
        case Some(Script.Superscript) => "super"
        case Some(Script.Subscript)   => "sub"
        case None                     => "baseline"
      ,
      caps =
        if format.allCaps then "all"
        else if format.smallCaps then "small"
        else "none",
      hidden = format.hidden
    )
