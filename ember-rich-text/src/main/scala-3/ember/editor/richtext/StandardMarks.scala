package ember.editor.richtext

import ember.editor.core.*

/** The built-in text marks of the rich-text profile.
  *
  * §8.2 names exactly these five: "Built-ins: Strong, Emphasis, Underline, Strike, InlineCode."
  * They are case objects, not strings -- a mark's identity is its type, and its `MarkId` is a wire
  * name, not a dispatch key (§8.1).
  *
  * ==Why they carry no data==
  *
  * [[TextMark]] allows payload -- a language tag, a comment reference. None of these five needs
  * any: "strong" is not strong *in some way*. §8.2 rules out arbitrary CSS strings as a document
  * format, and a payload-free mark is the shortest way to make that impossible rather than merely
  * discouraged.
  *
  * ==Links are not here==
  *
  * §8.2: "Links sind Inline-Container, keine Text-Mark." A link has children and a target; a mark
  * has neither. P14 builds it as a node.
  *
  * ==Descriptors==
  *
  * Since 3.0 each of the five has a [[MarkType]] ([[descriptors]], contributed by [[RichText]]):
  * strong, emphasis and inline code say what text is, underline and strike how it looks. Strong,
  * emphasis and strike are toggle properties in the sense of ECMA-376 17.7.3, underline is not
  * (docs/WORD-LEVEL-PLAN.md, 5.3.1).
  */
object StandardMarks:

  case object Strong extends TextMark:
    val markId: MarkId = MarkId("ember.rich-text.strong/1")

  case object Emphasis extends TextMark:
    val markId: MarkId = MarkId("ember.rich-text.emphasis/1")

  case object Underline extends TextMark:
    val markId: MarkId = MarkId("ember.rich-text.underline/1")

  case object Strike extends TextMark:
    val markId: MarkId = MarkId("ember.rich-text.strike/1")

  /** Code inside a line. Not a code block -- that is a block type and comes with P15. */
  case object InlineCode extends TextMark:
    val markId: MarkId = MarkId("ember.rich-text.inline-code/1")

  val all: Vector[TextMark] = Vector(Strong, Emphasis, Underline, Strike, InlineCode)

  private val byId: Map[MarkId, TextMark] = all.map(mark => mark.markId -> mark).toMap

  def byMarkId(markId: MarkId): Option[TextMark] = byId.get(markId)

  // -----------------------------------------------------------------------------------------
  // Descriptors
  // -----------------------------------------------------------------------------------------

  /** The descriptor of a mark without a value that is one object. */
  private final class Presence(
      mark: TextMark,
      override val kind: MarkKind,
      override val resolution: MarkResolution,
      exclusive: Boolean
  ) extends MarkType[TextMark]:
    val markId: MarkId = mark.markId

    def project(value: TextMark): Option[TextMark] = if value == mark then Some(mark) else None

    override def excludes(other: MarkId, otherKind: MarkKind): Boolean =
      exclusive && otherKind != MarkKind.Annotation

  /** The descriptors of the five marks, in the order of [[all]].
    *
    * Inline code excludes every mark but an annotation. Not for taste: it says "this text is not
    * prose, render it verbatim", every other mark says something about prose, and Markdown has no
    * way to write bold inside a code span. A comment or a tracked change on code is another thing,
    * and stays.
    */
  val descriptors: Vector[MarkType[?]] = Vector(
    Presence(Strong, MarkKind.Semantic, MarkResolution.Toggle, exclusive = false),
    Presence(Emphasis, MarkKind.Semantic, MarkResolution.Toggle, exclusive = false),
    Presence(Underline, MarkKind.Format, MarkResolution.Override, exclusive = false),
    Presence(Strike, MarkKind.Format, MarkResolution.Toggle, exclusive = false),
    Presence(InlineCode, MarkKind.Semantic, MarkResolution.Override, exclusive = true)
  )

  /** The registry of [[descriptors]]. What the commands use where a schema describes no mark. */
  val types: MarkTypes = MarkTypes.unsafe(descriptors*)

  /** The mark descriptors of this schema, with [[descriptors]] for the five where it has none. */
  def typesOf(schema: Schema): MarkTypes = schema.markTypes.orElse(types)

  // -----------------------------------------------------------------------------------------
  // Conflicts
  // -----------------------------------------------------------------------------------------

  /** Adds a mark, dropping the ones it conflicts with by [[types]].
    *
    * §8.2 leaves the decision to the profile: "Widersprueche und gegenseitiger Ausschluss werden
    * vom Profil bestimmt." This profile has exactly one rule, and it is about `InlineCode`: it
    * displaces every mark but an annotation (see [[descriptors]]), and every such mark displaces
    * it. Neither wins by being applied second. A mark also displaces its own [[MarkOff]].
    */
  def add(marks: MarkSet, mark: TextMark): MarkSet = types.put(marks, mark)

  /** Toggles a mark: removes it where it is set, adds it (with [[add]]'s rules) where it is not. */
  def toggle(marks: MarkSet, mark: TextMark): MarkSet =
    if marks.contains(mark.markId) then marks - mark.markId else add(marks, mark)
