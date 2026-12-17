package ember.editor.field

import ember.editor.core.*
import ember.editor.format.StyleId
import ember.editor.richtext.{HeadingNode, ParagraphNode}

/** What a cross-reference shows of its target (Word's "Insert reference to"). */
enum ReferenceShow:

  /** The target's text: a heading's, a whole caption, a note's number. */
  case Text

  /** The target's number: a numbered heading's label, a caption's label and number ("Figure 2"), a
    * note's number.
    */
  case Number

  /** The number of the page the target stands on. */
  case Page

/** What a field computes (docs/WORD-LEVEL-PLAN.md, 5.6; D-WL167). */
enum FieldKind:

  /** The number of the page the field stands on: Word's `PAGE`. */
  case PageNumber

  /** The number of pages of the document: `NUMPAGES`. */
  case PageCount

  /** The number of pages of the field's section: `SECTIONPAGES`. */
  case SectionPages

  /** The date and time now, in Word's pattern (`dd.MM.yyyy`, `d MMMM yyyy`, `HH:mm`): `DATE`,
    * `TIME`.
    */
  case DateTime(pattern: String)

  /** A property of the document's metadata by its name (`title`, `subject`, `creator` or `author`,
    * `keywords`, `description`, `category`, `status`, `company`, `manager`): `DOCPROPERTY`,
    * `TITLE`.
    */
  case DocumentProperty(name: String)

  /** The text of the nearest paragraph in a style, for running titles: `STYLEREF`. */
  case StyleRef(style: StyleId)

  /** The next number of a named sequence, for captions: `SEQ Figure`. */
  case Sequence(name: String)

  /** Something of another node: `REF`, `PAGEREF`, `NOTEREF`. */
  case CrossReference(target: NodeId, show: ReferenceShow)

  /** A value a mail merge fills in: `MERGEFIELD`. */
  case MergeField(name: String)

  /** A field code Ember does not compute, from an imported file: its cached result is shown and the
    * code carried unchanged.
    */
  case Raw(instruction: String)

  /** Whether the value depends on the pages: computed from the layout in the page view, `cached` or
    * `#` in the flow view.
    */
  def onPages: Boolean = this match
    case PageNumber | PageCount | SectionPages | StyleRef(_) => true
    case CrossReference(_, ReferenceShow.Page)               => true
    case _                                                   => false

/** A field (docs/WORD-LEVEL-PLAN.md, 5.6; D-WL167): an inline atom whose text is computed. To its
  * paragraph it is one unit, as a picture is. What it shows is never stored while editing; `cached`
  * holds a result for readers that do not compute, written by an export or read from an imported
  * file.
  *
  * @param marks
  *   the formatting of the result, as a run's
  */
final case class FieldNode(
    id: NodeId,
    field: FieldKind,
    marks: MarkSet = MarkSet.empty,
    cached: String = ""
) extends AtomNode
    with MarkedNode:

  def withMarks(marks: MarkSet): FieldNode = copy(marks = marks)

object FieldNode extends NodeType[FieldNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.field.field/1")

  def project(node: EditorNode): Option[FieldNode] = node match
    case field: FieldNode => Some(field)
    case _                => None

  def rekey(node: FieldNode, id: NodeId): FieldNode = node.copy(id = id)

  /** A field stands among the inline content of a text block; a sequence has a name. */
  override def validate(node: FieldNode, document: DocumentRead): Vector[Violation] =
    val inText = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: ParagraphNode | _: HeadingNode | _: InlineElementNode) => Vector.empty
      case Some(element: ElementNode) if isTextBlock(document, element)   => Vector.empty
      case _ => Vector(Violation.reject(node, "A field stands in a block's text.", document))
    val named = node.field match
      case FieldKind.Sequence(name) if name.trim.isEmpty =>
        Vector(Violation.reject(node, "A sequence has a name.", document))
      case _ => Vector.empty
    inText ++ named

  private def isTextBlock(document: DocumentRead, element: ElementNode): Boolean =
    element.children.nonEmpty && element.children.forall(child =>
      document.node(child).exists {
        case _: ElementNode => false
        case _              => true
      }
    )

/** What a table of contents lists (Word's `TOC \o "1-3" \h`).
  *
  * @param levels
  *   the outline levels listed, from 1 to this one
  * @param pageNumbers
  *   whether an entry shows the page of its heading
  * @param links
  *   whether an entry is a link to its heading
  */
final case class TocSpec(levels: Int = 3, pageNumbers: Boolean = true, links: Boolean = true):
  if levels < 1 || levels > 9 then
    throw EditorContractViolation(s"A table of contents lists levels 1 to at most 9: $levels")

/** A table of contents (docs/WORD-LEVEL-PLAN.md, 5.6; D-WL168): a block atom whose entries are
  * derived from the headings and the pages, never stored.
  */
final case class TocNode(id: NodeId, spec: TocSpec = TocSpec()) extends AtomNode

object TocNode extends NodeType[TocNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.field.toc/1")

  def project(node: EditorNode): Option[TocNode] = node match
    case toc: TocNode => Some(toc)
    case _            => None

  def rekey(node: TocNode, id: NodeId): TocNode = node.copy(id = id)

  /** A table of contents is a block of a story, not text. */
  override def validate(node: TocNode, document: DocumentRead): Vector[Violation] =
    document.parentOf(node.id).flatMap(document.node) match
      case Some(_: ParagraphNode | _: HeadingNode | _: InlineElementNode) =>
        Vector(Violation.reject(node, "A table of contents is a block.", document))
      case _ => Vector.empty

/** An entry of a table of contents.
  *
  * @param level
  *   the outline level of its heading, 1 to 9
  * @param label
  *   the heading's number, where it is numbered
  * @param page
  *   the page of the heading, where the pages are known
  */
final case class TocEntry(
    level: Int,
    target: NodeId,
    text: String,
    label: Option[String] = None,
    page: Option[String] = None
)
