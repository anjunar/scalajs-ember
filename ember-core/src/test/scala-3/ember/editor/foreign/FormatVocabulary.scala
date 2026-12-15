package ember.editor.foreign

import ember.editor.core.*

/** Block properties and marks of a made-up module, for the format tests of the core (C-WL2, C-WL3).
  *
  * In `ember.editor.foreign` for the reason [[CaptionNode]] is: a module outside the core brings
  * its own vocabulary through the public API alone.
  */

/** A property that stands alone: the later level replaces the earlier. */
final case class Align(value: String) extends FormatProperty:
  def propertyId: PropertyId = Align.id

object Align extends PropertyType[Align]:
  val id: PropertyId         = PropertyId("foreign.align/1")
  val propertyId: PropertyId = id

  def project(property: FormatProperty): Option[Align] = property match
    case value: Align => Some(value)
    case _            => None

  /** Only three values are known. */
  override def validate(
      property: Align,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] =
    if Set("start", "center", "end")(property.value) then Vector.empty
    else Vector(Violation.reject(node, s"No alignment `${property.value}`.", document))

/** A property without a descriptor. */
final case class Indent(twips: Int) extends FormatProperty:
  def propertyId: PropertyId = Indent.id

object Indent:
  val id: PropertyId           = PropertyId("foreign.indent/1")
  val key: PropertyKey[Indent] = PropertyKey.of[Indent](id)

/** A property that adds up along the hierarchy, as tab stops do. */
final case class Stops(positions: Set[Int]) extends FormatProperty:
  def propertyId: PropertyId = Stops.id

  override def over(earlier: FormatProperty): FormatProperty = earlier match
    case Stops(before) => Stops(before ++ positions)
    case _             => this

object Stops:
  val id: PropertyId = PropertyId("foreign.stops/1")

/** A block that carries formatting. */
final case class FormattedBlock(id: NodeId, children: Vector[NodeId], format: FormatSet)
    extends ElementNode
    with FormattedNode:
  def withFormat(format: FormatSet): FormattedBlock = copy(format = format)

object FormattedBlock extends ElementNodeType[FormattedBlock]:
  val typeId: NodeTypeId = NodeTypeId("foreign.formatted-block/1")

  def project(node: EditorNode): Option[FormattedBlock] = node match
    case block: FormattedBlock => Some(block)
    case _                     => None

  def rekey(node: FormattedBlock, id: NodeId): FormattedBlock = node.copy(id = id)

  def withChildren(node: FormattedBlock, children: Vector[NodeId]): FormattedBlock =
    node.copy(children = children)

/** A presence mark that is a toggle property. */
case object Bold extends TextMark:
  val markId: MarkId = MarkId("foreign.bold/1")

/** A mark with a value. */
final case class Size(points: Int) extends TextMark:
  def markId: MarkId = Size.id

object Size:
  val id: MarkId = MarkId("foreign.size/1")

/** A mark that excludes every mark but an annotation. */
case object Verbatim extends TextMark:
  val markId: MarkId = MarkId("foreign.verbatim/1")

/** An annotation: a comment's reference. */
final case class CommentRef(comment: String) extends TextMark:
  def markId: MarkId = CommentRef.id

object CommentRef:
  val id: MarkId = MarkId("foreign.comment-ref/1")

/** The descriptors of the four marks. */
object ForeignMarks:

  val bold: MarkType[Bold.type] = new MarkType[Bold.type]:
    val markId: MarkId                             = Bold.markId
    def project(mark: TextMark): Option[Bold.type] = if mark == Bold then Some(Bold) else None
    override def resolution: MarkResolution        = MarkResolution.Toggle

  val size: MarkType[Size] = new MarkType[Size]:
    val markId: MarkId                        = Size.id
    def project(mark: TextMark): Option[Size] = mark match
      case value: Size => Some(value)
      case _           => None
    override def valued: Boolean    = true
    override def inclusive: Boolean = false

  val verbatim: MarkType[Verbatim.type] = new MarkType[Verbatim.type]:
    val markId: MarkId                                 = Verbatim.markId
    def project(mark: TextMark): Option[Verbatim.type] =
      if mark == Verbatim then Some(Verbatim) else None
    override def kind: MarkKind                                        = MarkKind.Semantic
    override def excludes(other: MarkId, otherKind: MarkKind): Boolean =
      otherKind != MarkKind.Annotation

  val comment: MarkType[CommentRef] = new MarkType[CommentRef]:
    val markId: MarkId                              = CommentRef.id
    def project(mark: TextMark): Option[CommentRef] = mark match
      case value: CommentRef => Some(value)
      case _                 => None
    override def kind: MarkKind = MarkKind.Annotation

  val all: Vector[MarkType[?]] = Vector(bold, size, verbatim, comment)
