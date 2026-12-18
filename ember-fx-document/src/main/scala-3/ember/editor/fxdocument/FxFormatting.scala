package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.document.FormatCss
import ember.editor.format.*
import ember.editor.fx.*
import javafx.geometry.Insets
import javafx.scene.layout.{BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii}
import javafx.scene.paint.Color as FxColor
import javafx.scene.text.{Font, Text, TextAlignment, TextFlow}

import scala.collection.mutable

/** Resolved formatting as JavaFX draws it (docs/WORD-LEVEL-PLAN.md, section 8): the twin of
  * `FormatCss`, which writes the same formatting as CSS for the browser.
  *
  * ==Units==
  *
  * JavaFX measures in CSS pixels, 96 to the inch, and so does the browser: a length of the model
  * becomes the same number of pixels on both, and a font of 11 points is 14.67 pixels on both.
  *
  * ==What is native, what is emulated==
  *
  * Font, size, colour, bold, italic, a plain underline and strike-through are the `Text`'s own. The
  * block's alignment, padding, background, border and line spacing are the flow's. The rest is
  * section 8's emulations, done by a decorated [[FxTextBlock]]: an underline of another kind or
  * colour and a run's background as paths, a raised or lowered run as a smaller font shifted by
  * `translateY`, capitals mapped at render time, small capitals synthetic, the first line's indent
  * as a spacer. Character spacing waits: JavaFX has no API for it. A double border is drawn single,
  * at its width: JavaFX's border has no double stroke.
  */
object FxFormatting:

  /** A length in pixels, 96 to the inch. */
  def px(length: Length): Double = length.toEmu.toDouble / Length.PerPixel

  def color(rgb: Color.Rgb): FxColor =
    FxColor.rgb((rgb.value >> 16) & 0xff, (rgb.value >> 8) & 0xff, rgb.value & 0xff)

  /** The closest of the decorated block's strokes to an underline kind. */
  def stroke(kind: UnderlineKind): FxStroke = kind match
    case UnderlineKind.Single | UnderlineKind.Words                              => FxStroke.Single
    case UnderlineKind.Thick                                                     => FxStroke.Thick
    case UnderlineKind.Double                                                    => FxStroke.Double
    case UnderlineKind.Dotted | UnderlineKind.DottedHeavy                        => FxStroke.Dotted
    case UnderlineKind.Wave | UnderlineKind.WavyHeavy | UnderlineKind.WavyDouble => FxStroke.Wavy
    case _                                                                       => FxStroke.Dashed

  /** How far a raised run's baseline goes up and a lowered one's down, in its full size: about
    * where the browser's `vertical-align` puts them.
    */
  private val raised  = 0.33
  private val lowered = 0.14

  /** The style of a run's text, inside text of the style `around`: a block's, or a link's inside a
    * block. A run whose colour is automatic takes the link's colour inside a link and the theme's
    * text colour otherwise.
    */
  def text(run: ResolvedRunFormat, around: FxTextStyle): FxTextStyle =
    val size           = run.size.map(px).orElse(around.size)
    val (shown, shift) = (run.script, size) match
      case (Some(Script.Superscript), Some(full)) => (Some(full * 2 / 3), full * raised)
      case (Some(Script.Subscript), Some(full))   => (Some(full * 2 / 3), -full * lowered)
      case _                                      => (size, 0.0)
    val styled = run.underlineStyle.filter(FormatCss.styledUnderline)
    val shade  = run.color match
      case rgb: Color.Rgb => FxTextColor.Custom(color(rgb))
      case Color.Auto     =>
        around.color match
          case FxTextColor.Custom(_) => FxTextColor.Text
          case other                 => other
    around.copy(
      bold = run.bold,
      italic = run.italic,
      underline = around.underline || run.underlineStyle.exists(!FormatCss.styledUnderline(_)),
      strikethrough = run.strike,
      monospace = around.monospace || run.code,
      family = run.font.map(_.name).orElse(around.family),
      size = shown,
      color = shade,
      background = run.highlight.map(color),
      decoration = styled
        .map(style =>
          FxDecoration(
            stroke(style.kind),
            style.color match
              case rgb: Color.Rgb => Some(color(rgb))
              case Color.Auto     => None
          )
        )
        // Hidden text as Word shows it with its formatting marks: dotted.
        .orElse(Option.when(run.hidden && !run.underline)(FxDecoration(FxStroke.Dotted))),
      shift = shift,
      caps =
        if run.allCaps then FxCaps.All
        else if run.smallCaps then FxCaps.Small
        else FxCaps.Normal
    )

  private def alignment(align: Align): TextAlignment = align match
    case Align.Start                      => TextAlignment.LEFT
    case Align.Center                     => TextAlignment.CENTER
    case Align.End                        => TextAlignment.RIGHT
    case Align.Justify | Align.Distribute => TextAlignment.JUSTIFY

  /** The border of a box: one stroke per side, none where a side has no border. */
  def border(box: BlockBox): Option[javafx.scene.layout.Border] =
    border(box, FxDocumentViews.theme)

  /** The border of a box on a theme's page. */
  def border(box: BlockBox, theme: FxTheme): Option[javafx.scene.layout.Border] =
    sides(box.top, box.start, box.bottom, box.end, theme)

  /** A border of four sides: one stroke per side, none where a side has no border. */
  def sides(
      top: Option[Border],
      start: Option[Border],
      bottom: Option[Border],
      end: Option[Border]
  ): Option[javafx.scene.layout.Border] =
    sides(top, start, bottom, end, FxDocumentViews.theme)

  /** A border of four sides on a theme's page: a side whose colour is automatic is black, on a dark
    * page in the colour of the text.
    */
  def sides(
      top: Option[Border],
      start: Option[Border],
      bottom: Option[Border],
      end: Option[Border],
      theme: FxTheme
  ): Option[javafx.scene.layout.Border] =
    if top.isEmpty && bottom.isEmpty && start.isEmpty && end.isEmpty then None
    else
      def paint(side: Option[Border]): FxColor = side.fold(FxColor.TRANSPARENT)(found =>
        found.color match
          case rgb: Color.Rgb => theme.ink(color(rgb))
          case Color.Auto     => if theme.isDark then theme.textColor else FxColor.BLACK
      )
      def style(side: Option[Border]): BorderStrokeStyle =
        side.fold(BorderStrokeStyle.NONE)(found =>
          found.style match
            case BorderStyle.Dotted => BorderStrokeStyle.DOTTED
            case BorderStyle.Dashed | BorderStyle.DashSmallGap | BorderStyle.DotDash |
                BorderStyle.DotDotDash | BorderStyle.DashDotStroked =>
              BorderStrokeStyle.DASHED
            case _ => BorderStrokeStyle.SOLID
        )
      def width(side: Option[Border]): Double = side.fold(0.0)(found => px(found.width))
      Some(
        new javafx.scene.layout.Border(
          new BorderStroke(
            paint(top),
            paint(end),
            paint(bottom),
            paint(start),
            style(top),
            style(end),
            style(bottom),
            style(start),
            CornerRadii.EMPTY,
            new BorderWidths(width(top), width(end), width(bottom), width(start)),
            Insets.EMPTY
          )
        )
      )

  private val metrics = mutable.HashMap.empty[Font, (Double, Double)]

  /** How a `TextFlow` lays out lines of a font: the distance from one line to the next, which is
    * the font's line with its leading and what Word calls single spacing, and the height of the
    * last line, which JavaFX ends below the descent, without the leading.
    */
  def lineMetrics(font: Font): (Double, Double) =
    metrics.getOrElseUpdate(
      font, {
        def height(lines: String): Double =
          val probe = new Text(lines)
          probe.setFont(font)
          new TextFlow(probe).prefHeight(-1)
        val one = height("Ag")
        (height("Ag\nAg") - one, one)
      }
    )

  /** The height of a single-spaced line of a font. */
  def lineHeight(font: Font): Double = lineMetrics(font)._1

  /** The extra space below each line that makes the font's lines as far apart as the rule says
    * (`TextFlow.lineSpacing`): a multiple of the font's own line, at least a height, exactly a
    * height (negative below the font's own).
    */
  def lineSpacing(rule: Option[LineRule], font: Font): Double = rule match
    case None       => 0.0
    case Some(rule) =>
      val natural = lineHeight(font)
      rule match
        case LineRule.Multiple(per240) => natural * (per240 / 240.0 - 1)
        case LineRule.AtLeast(height)  => math.max(0.0, px(height) - natural)
        case LineRule.Exactly(height)  => px(height) - natural

  /** Word's default tab stops: every half inch from the column's edge. */
  val tabInterval: Double = px(Length.emu(Length.PerInch / 2))

  /** Word's widest page, as far as default stops are laid out (22 inches). */
  private val widest: Double = px(Length.emu(Length.PerInch * 22))

  /** A paragraph's tab stops in the coordinates of its flow, whose left edge is `flowLeft` and
    * whose text starts at `contentLeft`, both from the column's edge: its own stops (with the one a
    * hanging indent brings), then Word's default stops after the last of them.
    *
    * JavaFX counts stops from the flow's left edge, padding included, and tabs only to a stop past
    * where the text starts: a stop before it is dropped, and the hanging indent's stop, right
    * there, moves a hundredth of a pixel along. Its default stops count from where the text starts,
    * so Word's are laid out here, counting from the column's edge.
    */
  def tabs(stops: Vector[Length], flowLeft: Double, contentLeft: Double): Vector[Double] =
    val own      = stops.map(px).sorted
    val last     = own.lastOption.getOrElse(0.0)
    val defaults = Iterator
      .iterate(tabInterval)(_ + tabInterval)
      .takeWhile(_ <= widest)
      .filter(_ > last + 0.5)
      .toVector
    (own ++ defaults)
      .filter(_ > contentLeft - 0.5)
      .map(stop => math.max(stop, contentLeft + 0.01) - flowLeft)
      .distinct

  /** The stops among a paragraph's own that JavaFX cannot show, in the coordinates of [[tabs]]:
    * centred, end and decimal stops, and stops with a leader. A list tab is a start stop; bar stops
    * are no stops.
    */
  def drawnTabs(stops: Vector[TabStop], flowLeft: Double, contentLeft: Double): Vector[FxTabStop] =
    stops
      .filter(stop =>
        stop.align != TabAlign.Bar &&
          (stop.leader != TabLeader.Blank || (stop.align != TabAlign.Start && stop.align != TabAlign.Number))
      )
      .filter(stop => px(stop.position) > contentLeft - 0.5)
      .map { stop =>
        FxTabStop(
          math.max(px(stop.position), contentLeft + 0.01) - flowLeft,
          stop.align match
            case TabAlign.Center  => FxTabAlign.Center
            case TabAlign.End     => FxTabAlign.End
            case TabAlign.Decimal => FxTabAlign.Decimal
            case _                => FxTabAlign.Start
          ,
          stop.leader match
            case TabLeader.Blank      => FxTabLeader.Blank
            case TabLeader.Dots       => FxTabLeader.Dots
            case TabLeader.Hyphens    => FxTabLeader.Dashes
            case TabLeader.Underscore => FxTabLeader.Line
            case TabLeader.Heavy      => FxTabLeader.Thick
            case TabLeader.MiddleDot  => FxTabLeader.MiddleDots
        )
      }

  /** The style of a text block with this formatting and box, whose runs start from `base`.
    *
    * A hanging indent goes into the padding where nothing shows it (no start border, no shading),
    * so that the first line, pulled back by the spacer, stays inside the flow; with a border or a
    * shading the first line reaches out of the box, as in CSS.
    *
    * A `TextFlow` ends below the last line's descent; a line of Word, and of the browser, ends
    * below its leading and its line spacing. The bottom padding takes the difference, for the
    * block's own font: a larger font on the last line still ends short by its own leading.
    */
  def block(
      format: ResolvedBlockFormat,
      box: BlockBox,
      base: ResolvedRunFormat,
      theme: FxTheme
  ): FxBlockStyle =
    val text          = this.text(base, FxTextStyle.plain)
    val hang          = if box.firstLine.isNegative then -px(box.firstLine) else 0.0
    val inPadding     = if box.start.isEmpty && box.shading.isEmpty then hang else 0.0
    val start         = px(box.marginStart) - inPadding
    val startLine     = box.start.fold(0.0)(side => px(side.width))
    val font          = theme.font(text)
    val spacing       = lineSpacing(format.lineSpacing, font)
    val (pitch, last) = lineMetrics(font)
    val trailing      = math.max(0.0, pitch + spacing - last)
    FxBlockStyle(
      text = text,
      padding = new Insets(
        px(box.paddingTop),
        px(box.paddingEnd),
        px(box.paddingBottom) + trailing,
        px(box.paddingStart) + inPadding
      ),
      background = box.shading.map(color),
      alignment = alignment(format.alignment),
      lineSpacing = spacing,
      margin = new Insets(px(box.spaceBefore), px(box.marginEnd), px(box.spaceAfter), start),
      border = border(box, theme),
      firstLine = px(box.firstLine),
      tabs = tabs(
        format.tabStops.filterNot(_.align == TabAlign.Bar).map(_.position),
        start + startLine,
        start + startLine + px(box.paddingStart) + inPadding
      ),
      drawnTabs = drawnTabs(
        format.tabStops,
        start + startLine,
        start + startLine + px(box.paddingStart) + inPadding
      ),
      tabInterval = tabInterval,
      corner = 0
    )
