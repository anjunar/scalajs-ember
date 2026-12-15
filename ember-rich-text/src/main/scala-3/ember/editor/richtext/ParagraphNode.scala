package ember.editor.richtext

import ember.editor.core.*

/** Ein Absatz: der Standardblock des Rich-Text-Profils.
  *
  * Bewusst hier und nicht im Kern (§6, §8.1). Der Kern kennt nur Wurzel und Textlauf; welche
  * Blockarten es gibt, entscheidet das Profil. Eine reine Paragraph-Anwendung linkt deshalb weder
  * Heading noch Liste noch Bild mit.
  *
  * Enthaelt Inline-Inhalte -- im Umfang von P06 sind das Textlaeufe. Heading, Quote und Breaks
  * folgen in P12.
  *
  * `format` holds the paragraph's own block formatting (docs/WORD-LEVEL-PLAN.md, 5.3.2): empty, as
  * in every document of the content profile, means everything is inherited.
  */
final case class ParagraphNode(
    id: NodeId,
    children: Vector[NodeId],
    format: FormatSet = FormatSet.empty
) extends ElementNode
    with FormattedNode:

  def withFormat(format: FormatSet): ParagraphNode = copy(format = format)

/** The descriptor of a paragraph. */
object ParagraphNode extends ElementNodeType[ParagraphNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.rich-text.paragraph/1")

  def project(node: EditorNode): Option[ParagraphNode] = node match
    case paragraph: ParagraphNode => Some(paragraph)
    case _                        => None

  def rekey(node: ParagraphNode, id: NodeId): ParagraphNode = node.copy(id = id)

  def withChildren(node: ParagraphNode, children: Vector[NodeId]): ParagraphNode =
    node.copy(children = children)

  /** A paragraph without children and without formatting. */
  def empty(id: NodeId): ParagraphNode = ParagraphNode(id, Vector.empty)

  override def validate(node: ParagraphNode, document: DocumentRead): Vector[Violation] =
    InlineContent.validate(node, document)
