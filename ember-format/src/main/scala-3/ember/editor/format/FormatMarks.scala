package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.StandardMarks

// The character formatting of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3.1): marks with a
// value, four more presence marks, and the reference to a character style. Bold, italic,
// underline and strike are the rich-text profile's Strong, Emphasis, Underline and Strike.

/** The font of a run. */
final case class FontFamily(font: FontName) extends TextMark:
  def markId: MarkId = FontFamily.markId

object FontFamily extends ValueMarkType[FontFamily]("ember.format.font-family/1")

/** The size of a run's font. More than zero; Word counts it in half points. */
final case class FontSize(size: Length) extends TextMark:
  if size.toEmu <= 0 then throw EditorContractViolation(s"A font size is more than zero: $size")

  def markId: MarkId = FontSize.markId

object FontSize extends ValueMarkType[FontSize]("ember.format.font-size/1"):

  /** The size in whole points. */
  def points(value: Int): FontSize = FontSize(Length.points(value))

  /** The size in half points, as WordprocessingML writes it (`w:sz`). */
  def halfPoints(value: Int): FontSize = FontSize(Length.emu(value * (Length.PerPoint / 2)))

/** The colour of a run's text. `Auto` is the colour that contrasts with what lies behind it. */
final case class TextColor(color: Color) extends TextMark:
  def markId: MarkId = TextColor.markId

object TextColor extends ValueMarkType[TextColor]("ember.format.text-color/1")

/** The background of a run: Word's highlight, or the shading of a run. `Auto` is none. */
final case class Highlight(color: Color) extends TextMark:
  def markId: MarkId = Highlight.markId

object Highlight extends ValueMarkType[Highlight]("ember.format.highlight/1")

/** Superscript or subscript. On the baseline is the absence of the mark. */
enum Script:
  case Superscript, Subscript

/** A run raised or lowered and set smaller: `w:vertAlign`. */
final case class VerticalPosition(script: Script) extends TextMark:
  def markId: MarkId = VerticalPosition.markId

object VerticalPosition extends ValueMarkType[VerticalPosition]("ember.format.vertical-position/1")

/** Space added between the characters of a run; negative to condense. */
final case class CharacterSpacing(spacing: Length) extends TextMark:
  def markId: MarkId = CharacterSpacing.markId

object CharacterSpacing extends ValueMarkType[CharacterSpacing]("ember.format.character-spacing/1")

/** The language of a run, for spelling, hyphenation and `lang`. */
final case class Language(tag: LanguageTag) extends TextMark:
  def markId: MarkId = Language.markId

object Language extends ValueMarkType[Language]("ember.format.language/1")

/** The kinds of underline of WordprocessingML (`w:u`, ST_Underline), without `none`, which is a run
  * without [[StandardMarks.Underline]] or with its [[MarkOff]].
  */
enum UnderlineKind:
  case Single, Words, Double, Thick, Dotted, DottedHeavy, Dash, DashedHeavy, DashLong,
    DashLongHeavy, DotDash, DashDotHeavy, DotDotDash, DashDotDotHeavy, Wave, WavyHeavy, WavyDouble

/** How a run is underlined, beside [[StandardMarks.Underline]], which says that it is.
  *
  * The detail is read where the run is underlined and passed by where it is not, so that turning
  * underline off and on again keeps its kind and colour. `Auto` is the colour of the text.
  */
final case class UnderlineStyle(kind: UnderlineKind, color: Color = Color.Auto) extends TextMark:
  def markId: MarkId = UnderlineStyle.markId

object UnderlineStyle extends ValueMarkType[UnderlineStyle]("ember.format.underline-style/1")

/** The character style a run names (docs/WORD-LEVEL-PLAN.md, 5.3.4). Structure, not formatting: the
  * resolver follows it and leaves it out of what it returns.
  *
  * It names the style by its key, and its [[StyleNode]] in the head through the node id made from
  * that key, so that a copy carries the style along (D-WL24).
  */
final case class CharacterStyle(style: StyleId) extends TextMark with HeadReference:
  def markId: MarkId = CharacterStyle.markId

  def headNodes: Set[NodeId] = Set(StyleNode.nodeIdOf(style))

object CharacterStyle extends ValueMarkType[CharacterStyle]("ember.format.character-style/1")

/** All capitals: the text shown in capitals, stored as typed. A toggle property (F-WL5-7). */
case object AllCaps extends TextMark:
  val markId: MarkId = MarkId("ember.format.all-caps/1")

/** Small capitals: lower case shown as small capitals. A toggle property of its own beside
  * [[AllCaps]]; both may be on at once (F-WL5-7).
  */
case object SmallCaps extends TextMark:
  val markId: MarkId = MarkId("ember.format.small-caps/1")

/** Hidden text: in the document, not shown unless asked for. A toggle property. */
case object Hidden extends TextMark:
  val markId: MarkId = MarkId("ember.format.hidden/1")

/** Text the spell check passes by. Not a toggle: a later level overrides. */
case object NoProof extends TextMark:
  val markId: MarkId = MarkId("ember.format.no-proof/1")

/** The character vocabulary of the Word profile as descriptors. */
object FormatMarks:

  /** The descriptors of this module's marks. */
  val descriptors: Vector[MarkType[?]] = Vector(
    FontFamily,
    FontSize,
    TextColor,
    Highlight,
    VerticalPosition,
    CharacterSpacing,
    Language,
    UnderlineStyle,
    CharacterStyle,
    PresenceMarkType(AllCaps, MarkResolution.Toggle),
    PresenceMarkType(SmallCaps, MarkResolution.Toggle),
    PresenceMarkType(Hidden, MarkResolution.Toggle),
    PresenceMarkType(NoProof, MarkResolution.Override)
  )

  /** The presence marks of this module. */
  val presence: Vector[TextMark] = Vector(AllCaps, SmallCaps, Hidden, NoProof)

  /** The descriptors of the rich-text profile's five marks and of this module's. */
  val types: MarkTypes = MarkTypes.unsafe((StandardMarks.descriptors ++ descriptors)*)
