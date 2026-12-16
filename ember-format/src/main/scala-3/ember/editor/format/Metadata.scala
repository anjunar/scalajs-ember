package ember.editor.format

import ember.editor.core.*

/** What a document says about itself: the summary a word processor shows among its properties
  * (docs/WORD-LEVEL-PLAN.md, 5.2.2). A head part, at most one, under a fixed id; an empty text is a
  * property that is not set.
  *
  * The dates and counts a word processor keeps up to date itself (created, modified, the last
  * author, the revision) are not here: the export of a format writes them back as the file had
  * them. The fields of WL6 (`TITLE`, `AUTHOR`) will read these values.
  *
  * @param creator
  *   the author
  * @param description
  *   the comments
  * @param status
  *   the state of the document, as an author names it: "Draft", "Final"
  */
final case class MetadataNode(
    id: NodeId,
    title: String = "",
    subject: String = "",
    creator: String = "",
    keywords: String = "",
    description: String = "",
    category: String = "",
    status: String = "",
    company: String = "",
    manager: String = ""
) extends HeadPartNode:

  /** The properties by their names, the set ones only. */
  def values: Vector[(String, String)] =
    MetadataNode.names.lazyZip(fields).toVector.filter(_._2.nonEmpty)

  private def fields: Vector[String] =
    Vector(title, subject, creator, keywords, description, category, status, company, manager)

/** The descriptor of the metadata. */
object MetadataNode extends NodeType[MetadataNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.format.metadata/1")

  /** The node id of every metadata node. */
  val fixedId: NodeId = NodeId("ember.format.metadata")

  /** The names of the properties, in the order of the fields. */
  val names: Vector[String] =
    Vector(
      "title",
      "subject",
      "creator",
      "keywords",
      "description",
      "category",
      "status",
      "company",
      "manager"
    )

  /** Metadata from properties by their names; unknown names are passed by. */
  def of(values: Map[String, String]): MetadataNode =
    def get(name: String) = values.getOrElse(name, "")
    MetadataNode(
      fixedId,
      get("title"),
      get("subject"),
      get("creator"),
      get("keywords"),
      get("description"),
      get("category"),
      get("status"),
      get("company"),
      get("manager")
    )

  def project(node: EditorNode): Option[MetadataNode] = node match
    case metadata: MetadataNode => Some(metadata)
    case _                      => None

  def rekey(node: MetadataNode, id: NodeId): MetadataNode = node.copy(id = id)

  /** The metadata has the fixed id. */
  override def validate(node: MetadataNode, document: DocumentRead): Vector[Violation] =
    if node.id == fixedId then Vector.empty
    else Vector(Violation.reject(node, s"The metadata's node id is `${fixedId.value}`.", document))

  /** The metadata in a document's head. */
  def of(document: DocumentRead): Option[MetadataNode] =
    document.node(fixedId).collect { case metadata: MetadataNode => metadata }
