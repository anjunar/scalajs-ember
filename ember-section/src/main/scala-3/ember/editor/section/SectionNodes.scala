package ember.editor.section

import ember.editor.core.*

/** What both kinds of section node have: the page setup they say, and their stories. */
sealed trait SectionSetupNode extends ElementNode:

  /** The page vocabulary of [[PageProperties]]: what the section changes against the one before it.
    * Empty means: as before.
    */
  def setup: FormatSet

/** A section break (docs/WORD-LEVEL-PLAN.md, 5.2.3, option S3 and D-WL6): an opaque block among the
  * root's children that says "a new section starts here, with this page setup". The section runs to
  * the next marker or to the end of the body.
  *
  * Deleting a marker merges its section into the one before, which keeps the page setup the reader
  * sees above it. A body without markers has one section, the first, whose setup is in the head
  * ([[FirstSectionNode]]).
  *
  * @param children
  *   the header and footer stories of the section ([[HeaderFooterNode]], D-WL161)
  */
final case class SectionNode(
    id: NodeId,
    setup: FormatSet = FormatSet.empty,
    children: Vector[NodeId] = Vector.empty
) extends SectionSetupNode
    with OpaqueElementNode:

  /** How the section begins: [[SectionBreak]] of its setup, else on a new page. */
  def start: SectionStart = setup.get(SectionBreak).fold(SectionStart.NextPage)(_.start)

object SectionNode extends ElementNodeType[SectionNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.section.section/1")

  def project(node: EditorNode): Option[SectionNode] = node match
    case section: SectionNode => Some(section)
    case _                    => None

  def rekey(node: SectionNode, id: NodeId): SectionNode = node.copy(id = id)

  def withChildren(node: SectionNode, children: Vector[NodeId]): SectionNode =
    node.copy(children = children)

  /** A section break of this kind and nothing else. */
  def of(id: NodeId, start: SectionStart): SectionNode =
    SectionNode(id, FormatSet.of(SectionBreak(start)))

  /** A marker stands among the root's children, as Word allows a section break only at the body's
    * level; it carries page properties and its headers and footers. Whether even pages differ is
    * the document's, said by the first section alone (D-WL162).
    */
  override def validate(node: SectionNode, document: DocumentRead): Vector[Violation] =
    val placed =
      if document.parentOf(node.id).contains(document.rootId) then Vector.empty
      else
        Vector(
          Violation.reject(node, "A section break stands between the body's blocks.", document)
        )
    val oddEven =
      if node.setup.contains(OddEvenPages.propertyId) then
        Vector(
          Violation.reject(
            node,
            "Different odd and even pages are the document's: the first section says so.",
            document
          )
        )
      else Vector.empty
    val hyphenation =
      if node.setup.contains(Hyphenation.propertyId) then
        Vector(
          Violation.reject(
            node,
            "Hyphenation is the document's: the first section says so.",
            document
          )
        )
      else Vector.empty
    placed ++ oddEven ++ hyphenation ++ SectionSetup.validate(node, document)

/** The first section's setup: a head part (docs/WORD-LEVEL-PLAN.md, 5.2.2), because the first
  * section has no marker in the body. A document has at most one, under a fixed id; without one the
  * first section has [[PageSetup.default]].
  */
final case class FirstSectionNode(
    id: NodeId,
    setup: FormatSet = FormatSet.empty,
    children: Vector[NodeId] = Vector.empty
) extends SectionSetupNode
    with HeadPartNode

object FirstSectionNode extends ElementNodeType[FirstSectionNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.section.first-section/1")

  /** The node id of every first section. */
  val fixedId: NodeId = NodeId("ember.section.first")

  def project(node: EditorNode): Option[FirstSectionNode] = node match
    case section: FirstSectionNode => Some(section)
    case _                         => None

  def rekey(node: FirstSectionNode, id: NodeId): FirstSectionNode = node.copy(id = id)

  def withChildren(node: FirstSectionNode, children: Vector[NodeId]): FirstSectionNode =
    node.copy(children = children)

  /** The first section of a document, if its head has one. */
  def of(document: DocumentRead): Option[FirstSectionNode] =
    document.node(fixedId).collect { case section: FirstSectionNode => section }

  override def validate(node: FirstSectionNode, document: DocumentRead): Vector[Violation] =
    val fixed =
      if node.id == fixedId then Vector.empty
      else
        Vector(
          Violation.reject(node, s"The first section's node id is `${fixedId.value}`.", document)
        )
    val start =
      if node.setup.contains(SectionBreak.propertyId) then
        Vector(
          Violation
            .reject(node, "The first section begins the document; it has no break.", document)
        )
      else Vector.empty
    fixed ++ start ++ SectionSetup.validate(node, document)

private object SectionSetup:

  private val page: Set[PropertyId] = PageProperties.types.map(_.propertyId).toSet

  def validate(node: SectionSetupNode, document: DocumentRead): Vector[Violation] =
    val foreign = node.setup.properties.collect {
      case property if !page(property.propertyId) && !property.isInstanceOf[SectionCarrier] =>
        Violation.reject(
          node,
          s"A section carries page properties, not `${property.propertyId.value}`.",
          document
        )
    }
    val children = node.children.flatMap(document.node)
    val stories  = children.collect {
      case child if !child.isInstanceOf[HeaderFooterNode] =>
        Violation.NodeRejected(
          node.id,
          "A section holds its headers and footers and nothing else.",
          document.pathTo(child.id)
        )
    }
    val twice = children
      .collect { case story: HeaderFooterNode => story }
      .groupBy(story => (story.role, story.variant))
      .collect {
        case ((role, variant), found) if found.length > 1 =>
          Violation.reject(
            node,
            s"A section has one ${role.toString.toLowerCase} for its ${variant.toString.toLowerCase} pages.",
            document
          )
      }
    foreign.toVector ++ stories ++ twice.toVector.sortBy(_.toString)
