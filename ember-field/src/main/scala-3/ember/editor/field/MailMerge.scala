package ember.editor.field

import ember.editor.core.*

/** The recipients of a mail merge (docs/WORD-LEVEL-PLAN.md, 5.13; WL10): named columns and the
  * records under them, as a table of Word's "Type a New List" or a list pasted from a spreadsheet.
  *
  * A record may be shorter than the columns; what it leaves out is empty.
  */
final case class MergeData(columns: Vector[String], records: Vector[Vector[String]] = Vector.empty):

  /** The number of records. */
  def size: Int = records.length

  /** A record's values by column; empty where there is no such record. */
  def record(index: Int): Map[String, String] =
    records
      .lift(index)
      .fold(Map.empty[String, String])(values =>
        columns.zipWithIndex.map((column, at) => column -> values.lift(at).getOrElse("")).toMap
      )

  /** What a record has under a column, if both exist. */
  def valueOf(index: Int, column: String): Option[String] =
    val at = columns.indexOf(column)
    if at < 0 || index < 0 || index >= records.length then None
    else Some(records(index).lift(at).getOrElse(""))

object MergeData:

  /** No columns and no records. */
  val empty: MergeData = MergeData(Vector.empty)

/** The mail merge of a document (docs/WORD-LEVEL-PLAN.md, 5.13; D-WL227): a part of the head, there
  * while the document is the main document of a merge, with its recipients and the record its merge
  * fields show while Word's "Preview Results" is on, as Word keeps `w:viewMergedData` and
  * `w:activeRecord` with the document.
  *
  * @param preview
  *   the record the merge fields show, from 0; `None` shows their names
  */
final case class MailMergeNode(id: NodeId, data: MergeData, preview: Option[Int] = None)
    extends AtomNode
    with HeadPartNode:

  /** The values the merge fields show: the previewed record's, or none. */
  def previewed: Map[String, String] = preview.fold(Map.empty[String, String])(data.record)

object MailMergeNode extends NodeType[MailMergeNode]:

  val typeId: NodeTypeId = NodeTypeId("ember.field.mail-merge/1")

  /** The node id of the one mail merge of a document. */
  val fixedId: NodeId = NodeId("ember.field.mail-merge")

  def project(node: EditorNode): Option[MailMergeNode] = node match
    case merge: MailMergeNode => Some(merge)
    case _                    => None

  def rekey(node: MailMergeNode, id: NodeId): MailMergeNode = node.copy(id = id)

  /** The fixed id; columns with a name, each once; no record longer than the columns; a previewed
    * record that exists.
    */
  override def validate(node: MailMergeNode, document: DocumentRead): Vector[Violation] =
    val data  = node.data
    val fixed =
      if node.id == fixedId then Vector.empty
      else Vector(Violation.reject(node, s"The mail merge's id is `${fixedId.value}`.", document))
    val named =
      if data.columns.exists(_.trim.isEmpty) then
        Vector(Violation.reject(node, "Every column of the recipients has a name.", document))
      else if data.columns.distinct.length != data.columns.length then
        Vector(
          Violation.reject(node, "The columns of the recipients have different names.", document)
        )
      else Vector.empty
    val fits =
      if data.records.exists(_.length > data.columns.length) then
        Vector(
          Violation
            .reject(node, "A record of the recipients has more values than columns.", document)
        )
      else Vector.empty
    val previewed = node.preview match
      case Some(index) if index < 0 || index >= data.size =>
        Vector(Violation.reject(node, s"There is no record ${index + 1} to preview.", document))
      case _ => Vector.empty
    fixed ++ named ++ fits ++ previewed

  /** The mail merge of a document, if its head has one. */
  def of(document: DocumentRead): Option[MailMergeNode] =
    document.node(fixedId).collect { case merge: MailMergeNode => merge }

  /** What a merge field of `name` shows in `document` while a record is previewed. */
  def previewValue(document: DocumentRead, name: String): Option[String] =
    of(document).flatMap(merge => merge.preview.flatMap(merge.data.valueOf(_, name)))

/** The record a document's merge fields show, and the merge fields that show it. */
final case class MergePreviewValue(values: Map[String, String], fields: Set[NodeId])

/** The merge preview index (D-WL227): derived, never stored. When the previewed record changes,
  * every merge field shows another value, though none of them changed: the index names them, so the
  * views draw them again (C-WL5).
  */
object MergePreview extends DerivedIndex[MergePreviewValue]:

  val name: String = "ember.field.merge-preview"

  val initial: MergePreviewValue = MergePreviewValue(Map.empty, Set.empty)

  /** The merge fields of a document, in the body and in every story of the head. */
  def fieldsOf(document: DocumentRead): Vector[FieldNode] =
    val tops = Iterator.single(document.rootId) ++ document.headId.iterator
    tops
      .flatMap(document.subtreeOf)
      .flatMap(document.node)
      .collect { case field @ FieldNode(_, FieldKind.MergeField(_), _, _) => field }
      .toVector

  def compute(document: DocumentRead): MergePreviewValue =
    MailMergeNode.of(document) match
      case None        => initial
      case Some(merge) =>
        MergePreviewValue(merge.previewed, fieldsOf(document).map(_.id).toSet)

  override def update(
      previous: MergePreviewValue,
      document: DocumentRead,
      changes: ChangeSet
  ): MergePreviewValue =
    val merge   = MailMergeNode.fixedId
    val touched =
      changes.created(merge) || changes.updated(merge) || changes.removed(merge)
    if changes.documentReplaced || touched then
      val next = compute(document)
      if next == previous then previous else next
    else if MailMergeNode.of(document).isEmpty then previous
    else
      def isMergeField(id: NodeId) =
        previous.fields(id) || document.node(id).exists {
          case FieldNode(_, FieldKind.MergeField(_), _, _) => true
          case _                                           => false
        }
      if changes.created.exists(isMergeField) || changes.removed.exists(isMergeField) ||
        changes.updated.exists(isMergeField)
      then previous.copy(fields = fieldsOf(document).map(_.id).toSet)
      else previous

  /** Every merge field before and after, once the record they show changed. */
  def invalidated(before: MergePreviewValue, after: MergePreviewValue): Set[NodeId] =
    if (before eq after) || before.values == after.values then Set.empty
    else before.fields ++ after.fields
