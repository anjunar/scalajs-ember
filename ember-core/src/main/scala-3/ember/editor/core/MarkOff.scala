package ember.editor.core

/** "Not this mark": what a run says to be without a mark that a style gives it
  * (docs/WORD-LEVEL-PLAN.md, 5.3.1 and D-WL2).
  *
  * ==Its own mark id==
  *
  * An "off" has a [[MarkId]] of its own, made from its target's, and not the target's id. With the
  * target's id a [[MarkSet]] could hold only one of the two, which would be tidy, but every line
  * that asks `marks.contains(Strong.markId)` would then take "not strong" for strong. With an id of
  * its own, code that does not know it passes it by (spike S-WL5, F-WL5-3).
  *
  * A set never holds a mark and its "off" together: [[MarkTypes.put]] displaces the one with the
  * other, and the validator refuses a node that holds both. Nor is a mark with a value switched off
  * ([[MarkType.valued]]).
  *
  * On a run "off" is absolute. In a style it is that style's value and no more.
  */
final case class MarkOff(target: MarkId) extends TextMark:
  val markId: MarkId = MarkOff.idOf(target)

object MarkOff:

  /** The wire name of every "off", whatever its target; the JSON codec writes the target beside it.
    */
  val typeName: String = "ember.core.mark-off/1"

  private val prefix = typeName + "~"

  /** The mark id of the "off" of this target. */
  def idOf(target: MarkId): MarkId = MarkId(prefix + target.value)

  /** The target of an "off", if this is the id of one. */
  def targetOf(id: MarkId): Option[MarkId] =
    if id.value.startsWith(prefix) then MarkId.parse(id.value.substring(prefix.length)) else None

  /** The "off" of this mark's kind. */
  def of(mark: TextMark): MarkOff = MarkOff(mark.markId)

  /** What a set says about a kind of mark by itself: `Some(true)` if it holds the mark,
    * `Some(false)` if it holds its "off", `None` if it says nothing and the levels below decide.
    */
  def stated(marks: MarkSet, mark: MarkId): Option[Boolean] =
    if marks.contains(mark) then Some(true)
    else if marks.contains(idOf(mark)) then Some(false)
    else None
