package ember.editor.core

/** What a mark is for (docs/WORD-LEVEL-PLAN.md, 5.3.1). */
enum MarkKind:

  /** It says what the text is: strong, emphasised, code. */
  case Semantic

  /** It says how the text looks: a font, a size, a colour. The kind of a mark without descriptor.
    */
  case Format

  /** It says something about the text without being part of it: a comment's reference, a tracked
    * change. Never displaced by another mark, and not copied by "copy formatting".
    */
  case Annotation

/** How the values of a mark at several levels of the formatting hierarchy become one (spike S-WL5,
  * F-WL5-3).
  */
enum MarkResolution:

  /** The later level stands. Every mark with a value, and underline. */
  case Override

  /** A toggle property of ECMA-376 part 1, 17.7.3: bold, italic, capitals, small capitals, strike,
    * hidden. What the run itself says stands; the levels of the styles are combined.
    */
  case Toggle

/** The descriptor of a kind of mark, contributed through [[ExtensionContributions.marks]]
  * (docs/WORD-LEVEL-PLAN.md, 5.3.1 and D-WL2).
  *
  * A mark without a descriptor stays legal and behaves as every mark did in 2.x: a format mark,
  * inclusive, excluding nothing, overridden by a later level, without a value. So the defaults here
  * are that behaviour, and a descriptor states only how its mark differs.
  */
trait MarkType[M <: TextMark]:

  /** The kind of mark described. */
  def markId: MarkId

  /** The type witness, as [[NodeType.project]] is for nodes. */
  def project(mark: TextMark): Option[M]

  /** What the mark is for. */
  def kind: MarkKind = MarkKind.Format

  /** Whether typing at the end of a marked stretch continues the mark. */
  def inclusive: Boolean = true

  /** Whether a run cannot carry this mark together with the other one. Asked both ways: two marks
    * conflict when either descriptor says so, so a rule like "inline code displaces every format
    * mark" needs no word from the format marks.
    */
  def excludes(other: MarkId, otherKind: MarkKind): Boolean = false

  /** How the values of several levels become one. */
  def resolution: MarkResolution = MarkResolution.Override

  /** Whether the mark carries a value (a size, a colour) and is not a mere presence (bold). A value
    * is never switched off by a [[MarkOff]]: a run says another value instead, and the validator
    * refuses an "off" against a mark that says it has one (F-WL5-12).
    */
  def valued: Boolean = false
