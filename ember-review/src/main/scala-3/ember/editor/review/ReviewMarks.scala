package ember.editor.review

import ember.editor.core.*

import scala.reflect.TypeTest

/** The descriptor of a review mark (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL14): an annotation, which no
  * other mark displaces and "copy formatting" does not copy; with a value; and not continued by
  * typing at the end of its stretch, because what comes next is not part of the change or the
  * comment until the review says so.
  */
abstract class ReviewMarkType[M <: TextMark](name: String)(using test: TypeTest[TextMark, M])
    extends MarkType[M]:

  final val markId: MarkId = MarkId(name)

  final def project(mark: TextMark): Option[M] = mark match
    case test(value) => Some(value)
    case _           => None

  override def kind: MarkKind     = MarkKind.Annotation
  override def inclusive: Boolean = false
  override def valued: Boolean    = true

/** Text or an inline unit inserted while changes were tracked. With a move id, the arriving half of
  * a move, whose leaving half is a [[Deleted]] with the same id.
  */
final case class Inserted(change: Change, move: Option[String] = None) extends TextMark:
  def markId: MarkId = Inserted.markId

object Inserted extends ReviewMarkType[Inserted]("ember.review.inserted/1")

/** Text or an inline unit deleted while changes were tracked: still in the document, struck through
  * or hidden, until the deletion is accepted.
  */
final case class Deleted(change: Change, move: Option[String] = None) extends TextMark:
  def markId: MarkId = Deleted.markId

object Deleted extends ReviewMarkType[Deleted]("ember.review.deleted/1")

/** Text whose formatting changed while changes were tracked, with the marks it had before: its
  * format and semantic marks, without the annotations. Recorded once: a second change of the same
  * text keeps the first value, which is what rejecting goes back to.
  */
final case class Reformatted(change: Change, previous: MarkSet) extends TextMark:
  def markId: MarkId = Reformatted.markId

object Reformatted extends ReviewMarkType[Reformatted]("ember.review.reformatted/1")

/** The comment threads whose range takes this text (5.9): a set, because ranges overlap. The
  * threads themselves stand in the head ([[CommentsNode]]).
  */
final case class CommentRefs(threads: Set[NodeId]) extends TextMark:
  def markId: MarkId = CommentRefs.markId

object CommentRefs extends ReviewMarkType[CommentRefs]("ember.review.comments/1")

/** The marks of the review and what they say about a run or an inline unit. */
object ReviewMarks:

  /** The descriptors, for [[ExtensionContributions.marks]]. */
  val descriptors: Vector[MarkType[?]] = Vector(Inserted, Deleted, Reformatted, CommentRefs)

  /** The marks of tracked changes: not the comments'. */
  val changeIds: Set[MarkId] = Set(Inserted.markId, Deleted.markId, Reformatted.markId)

  /** Every review mark. */
  val ids: Set[MarkId] = changeIds + CommentRefs.markId

  def inserted(marks: MarkSet): Option[Inserted] =
    marks.get(Inserted.markId).flatMap(Inserted.project)
  def deleted(marks: MarkSet): Option[Deleted] = marks.get(Deleted.markId).flatMap(Deleted.project)
  def reformatted(marks: MarkSet): Option[Reformatted] =
    marks.get(Reformatted.markId).flatMap(Reformatted.project)
  def comments(marks: MarkSet): Set[NodeId] =
    marks.get(CommentRefs.markId).flatMap(CommentRefs.project).fold(Set.empty)(_.threads)

  /** The marks without the tracked changes'; the comments' stay. */
  def withoutChanges(marks: MarkSet): MarkSet =
    if !changeIds.exists(marks.contains) then marks
    else MarkSet.from(marks.marks.filterNot(mark => changeIds(mark.markId)))

  /** The marks without any of the review's. */
  def withoutReview(marks: MarkSet): MarkSet =
    if !ids.exists(marks.contains) then marks
    else MarkSet.from(marks.marks.filterNot(mark => ids(mark.markId)))

  /** The marks the original had: the previous ones of a format change, else these, either way
    * without the review's.
    */
  def original(marks: MarkSet): MarkSet =
    reformatted(marks).fold(withoutReview(marks))(_.previous)

  /** The marks of `marks` that a format change records: everything but the annotations. */
  def formatting(types: MarkTypes, marks: MarkSet): MarkSet =
    MarkSet.from(marks.marks.filterNot(mark => types.kindOf(mark.markId) == MarkKind.Annotation))

  /** Whether the unit with these marks is in the document as it was: not inserted. */
  def inOriginal(marks: MarkSet): Boolean = !marks.contains(Inserted.markId)

  /** Whether the unit with these marks is in the document as it will be: not deleted. */
  def inFinal(marks: MarkSet): Boolean = !marks.contains(Deleted.markId)
