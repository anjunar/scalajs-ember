package ember.editor.section

import ember.editor.core.*
import ember.editor.format.FormatPropertyType
import ember.editor.richtext.{BreakNode, StoryNode}

/** Whether a story stands above the body or below it. */
enum HeaderFooterRole:
  case Header, Footer

/** Which pages of a section a header or footer is for (Word's `w:type`): every page by default, the
  * section's first page where it has a title page ([[TitlePage]]), the even pages where the
  * document has different odd and even pages ([[OddEvenPages]]).
  */
enum HeaderFooterVariant:
  case Default, First, Even

/** A header or a footer of a section (docs/WORD-LEVEL-PLAN.md, 5.2.3 and 5.7.6; D-WL161): a story
  * whose children are blocks, a child of the section node whose pages show it. A section has at
  * most one of each role and variant. Deleting the section's break deletes its headers and footers,
  * and undo brings them back, since they are its children.
  *
  * A section that has no story of a role and variant shows the nearest earlier section's, as Word
  * links a header to the one before ([[HeaderFooters.storyOf]]).
  */
final case class HeaderFooterNode(
    id: NodeId,
    role: HeaderFooterRole,
    variant: HeaderFooterVariant = HeaderFooterVariant.Default,
    children: Vector[NodeId] = Vector.empty
) extends ElementNode
    with StoryNode

object HeaderFooterNode extends ElementNodeType[HeaderFooterNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.section.header-footer/1")

  def project(node: EditorNode): Option[HeaderFooterNode] = node match
    case story: HeaderFooterNode => Some(story)
    case _                       => None

  def rekey(node: HeaderFooterNode, id: NodeId): HeaderFooterNode = node.copy(id = id)

  def withChildren(node: HeaderFooterNode, children: Vector[NodeId]): HeaderFooterNode =
    node.copy(children = children)

  /** It stands under a section node and holds blocks: no run, no inline element, no note, no
    * section break, no line break at its own level.
    */
  override def validate(node: HeaderFooterNode, document: DocumentRead): Vector[Violation] =
    val placed = document.parentOf(node.id).flatMap(document.node) match
      case Some(_: SectionSetupNode) => Vector.empty
      case _ => Vector(Violation.reject(node, "A header or footer belongs to a section.", document))
    val blocks = node.children.flatMap(document.node).collect {
      case child @ (_: TextNode | _: InlineElementNode | _: OpaqueElementNode | _: BreakNode) =>
        Violation.NodeRejected(
          node.id,
          "A header or footer holds blocks.",
          document.pathTo(child.id)
        )
    }
    placed ++ blocks

/** Whether the even pages of the document have headers and footers of their own (Word's
  * `w:evenAndOddHeaders`). Document-wide, as in Word: it is read from the first section's setup and
  * refused on a later section's break (D-WL162).
  */
final case class OddEvenPages(on: Boolean) extends FormatProperty:
  def propertyId: PropertyId = OddEvenPages.propertyId

object OddEvenPages extends FormatPropertyType[OddEvenPages]("ember.section.odd-even-pages/1")

/** A header or footer of one section, by role and variant: what the commands of headers and footers
  * act on.
  *
  * @param section
  *   the section's index, from 0
  */
final case class HeaderFooterTarget(
    role: HeaderFooterRole,
    variant: HeaderFooterVariant = HeaderFooterVariant.Default,
    section: Int = 0
)

/** Which header and footer each page shows (docs/WORD-LEVEL-PLAN.md, 5.7.6; D-WL163). */
object HeaderFooters:

  /** Whether the document has different odd and even pages. */
  def oddEven(document: DocumentRead): Boolean =
    FirstSectionNode.of(document).flatMap(_.setup.get(OddEvenPages)).exists(_.on)

  /** The variant a page shows: the first page's where its section has a title page and the page is
    * its first, the even pages' where the document has them and the page's number is even, the
    * default otherwise. The number is the one the page shows, as the composer counts it for
    * sections that begin on an odd or an even page.
    */
  def variantOf(
      titlePage: Boolean,
      oddEven: Boolean,
      first: Boolean,
      number: Int
  ): HeaderFooterVariant =
    if titlePage && first then HeaderFooterVariant.First
    else if oddEven && number % 2 == 0 then HeaderFooterVariant.Even
    else HeaderFooterVariant.Default

  /** The stories a section node holds itself. */
  def own(document: DocumentRead, node: NodeId): Vector[HeaderFooterNode] =
    document.childrenOf(node).flatMap(document.node).collect { case story: HeaderFooterNode =>
      story
    }

  /** A section's own story of a role and variant. */
  def ownOf(
      document: DocumentRead,
      section: Section,
      role: HeaderFooterRole,
      variant: HeaderFooterVariant
  ): Option[HeaderFooterNode] =
    section.node.toVector
      .flatMap(own(document, _))
      .find(story => story.role == role && story.variant == variant)

  /** The story a section shows for a role and variant: its own, else the nearest earlier section's,
    * else none.
    */
  def storyOf(
      document: DocumentRead,
      sections: Vector[Section],
      section: Int,
      role: HeaderFooterRole,
      variant: HeaderFooterVariant
  ): Option[HeaderFooterNode] =
    (math.min(section, sections.length - 1) to 0 by -1).iterator
      .flatMap(index => ownOf(document, sections(index), role, variant))
      .nextOption()

  /** The story a target shows: [[storyOf]] for its section. */
  def storyOf(document: DocumentRead, target: HeaderFooterTarget): Option[HeaderFooterNode] =
    storyOf(document, Sections.of(document), target.section, target.role, target.variant)

  /** Whether a section takes a role and variant from the one before (Word's "Link to Previous"): it
    * holds no story of its own for them. The first section has nothing before it.
    */
  def linked(document: DocumentRead, target: HeaderFooterTarget): Boolean =
    target.section > 0 && Sections
      .of(document)
      .lift(target.section)
      .forall(ownOf(document, _, target.role, target.variant).isEmpty)

  /** The section node and target a header or footer belongs to. */
  def targetOf(document: DocumentRead, story: NodeId): Option[HeaderFooterTarget] =
    for
      node   <- document.node(story).collect { case node: HeaderFooterNode => node }
      parent <- document.parentOf(story)
      index  <- Sections.of(document).find(_.node.contains(parent)).map(_.index)
    yield HeaderFooterTarget(node.role, node.variant, index)

  /** The header or footer a node lies in, if it lies in one. */
  def around(document: DocumentRead, node: NodeId): Option[HeaderFooterNode] =
    (Iterator.single(node) ++ document.ancestorsOf(node).iterator)
      .flatMap(document.node)
      .collectFirst { case story: HeaderFooterNode => story }
