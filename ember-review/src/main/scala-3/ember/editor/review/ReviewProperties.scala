package ember.editor.review

import ember.editor.core.*
import ember.editor.richtext.{HeadingLevel, HeadingNode, ParagraphNode}

import scala.reflect.TypeTest

/** The descriptor of a review property (docs/WORD-LEVEL-PLAN.md, 5.9). */
abstract class ReviewPropertyType[P <: FormatProperty](name: String)(using
    test: TypeTest[FormatProperty, P]
) extends PropertyType[P]:

  final val propertyId: PropertyId = PropertyId(name)

  final def project(property: FormatProperty): Option[P] = property match
    case test(value) => Some(value)
    case _           => None

/** The mark at the end of this block was inserted: rejecting it joins the block with the one that
  * follows in its story, which then ends the joined block as before. On any block that carries a
  * format; on a block that is no text block (a horizontal line) it means the whole block was
  * inserted.
  */
final case class ParagraphInserted(change: Change) extends FormatProperty:
  def propertyId: PropertyId = ParagraphInserted.propertyId

object ParagraphInserted
    extends ReviewPropertyType[ParagraphInserted]("ember.review.paragraph-inserted/1")

/** The mark at the end of this block was deleted: accepting it joins the block with the one that
  * follows, as Backspace at that one's start would. On a block that is no text block, the whole
  * block was deleted.
  */
final case class ParagraphDeleted(change: Change) extends FormatProperty:
  def propertyId: PropertyId = ParagraphDeleted.propertyId

object ParagraphDeleted
    extends ReviewPropertyType[ParagraphDeleted]("ember.review.paragraph-deleted/1")

/** What kind of text block a block was before a change made it another: a paragraph became a
  * heading, or a heading a paragraph or a heading of another level.
  */
enum TextBlockKind:
  case Paragraph
  case Heading(level: Int)

object TextBlockKind:

  /** The kind of a text block, if it is a paragraph or a heading. */
  def of(node: EditorNode): Option[TextBlockKind] = node match
    case _: ParagraphNode     => Some(Paragraph)
    case heading: HeadingNode => Some(Heading(heading.level.level))
    case _                    => None

  /** `node` made a block of `kind`, with its id, children and the given format. */
  def rebuild(node: EditorNode, kind: TextBlockKind, format: FormatSet): Option[EditorNode] =
    val children = node match
      case element: ElementNode => element.children
      case _                    => Vector.empty
    kind match
      case Paragraph      => Some(ParagraphNode(node.id, children, format))
      case Heading(level) =>
        HeadingLevel.fromInt(level).map(value => HeadingNode(node.id, children, value, format))

/** The block's own formatting changed, with what it was before: its properties without the review's
  * and, where the change made the block another kind of text block, that kind. Recorded once.
  */
final case class FormatChanged(
    change: Change,
    previous: FormatSet,
    kind: Option[TextBlockKind] = None
) extends FormatProperty:
  def propertyId: PropertyId = FormatChanged.propertyId

object FormatChanged extends ReviewPropertyType[FormatChanged]("ember.review.format-changed/1")

/** A table row inserted while changes were tracked: rejecting removes it. */
final case class RowInserted(change: Change) extends FormatProperty:
  def propertyId: PropertyId = RowInserted.propertyId

object RowInserted extends ReviewPropertyType[RowInserted]("ember.review.row-inserted/1")

/** A table row deleted while changes were tracked: accepting removes it. */
final case class RowDeleted(change: Change) extends FormatProperty:
  def propertyId: PropertyId = RowDeleted.propertyId

object RowDeleted extends ReviewPropertyType[RowDeleted]("ember.review.row-deleted/1")

/** The properties of the review and what they say about a block. */
object ReviewProperties:

  val descriptors: Vector[PropertyType[?]] =
    Vector(ParagraphInserted, ParagraphDeleted, FormatChanged, RowInserted, RowDeleted)

  val ids: Set[PropertyId] = descriptors.map(_.propertyId).toSet

  /** The two that say something about the mark at a block's end. */
  val markIds: Set[PropertyId] = Set(ParagraphInserted.propertyId, ParagraphDeleted.propertyId)

  def paragraphInserted(format: FormatSet): Option[ParagraphInserted] =
    format.get(ParagraphInserted)
  def paragraphDeleted(format: FormatSet): Option[ParagraphDeleted] = format.get(ParagraphDeleted)
  def formatChanged(format: FormatSet): Option[FormatChanged]       = format.get(FormatChanged)
  def rowInserted(format: FormatSet): Option[RowInserted]           = format.get(RowInserted)
  def rowDeleted(format: FormatSet): Option[RowDeleted]             = format.get(RowDeleted)

  /** The format without the review's properties. */
  def without(format: FormatSet): FormatSet =
    if !ids.exists(format.contains) then format
    else FormatSet.from(format.properties.filterNot(property => ids(property.propertyId)))

  /** The review properties of a format. */
  def only(format: FormatSet): FormatSet =
    FormatSet.from(format.properties.filter(property => ids(property.propertyId)))

  /** The format the block had: the previous one of a format change, else this, without the
    * review's.
    */
  def original(format: FormatSet): FormatSet =
    formatChanged(format).fold(without(format))(_.previous)

  /** The format with the properties about the block's end mark taken from `from`. */
  def withMarkOf(format: FormatSet, from: FormatSet): FormatSet =
    val cleared = markIds.foldLeft(format)(_ - _)
    markIds.toVector.flatMap(id => from.get(id)).foldLeft(cleared)(_ + _)
