package ember.editor.merge

import ember.editor.core.*
import ember.editor.field.{FieldKind, FieldNode, MailMergeNode, MergeData}
import ember.editor.section.{FirstSectionNode, Hyphenation, OddEvenPages, PageNumbering, PageSetup, SectionBreak, SectionNode, SectionStart, Sections}

/** Why a merge did not come about. */
enum MergeError extends EditorError:

  /** The document is the main document of no mail merge, and no recipients were given. */
  case NoRecipients

  /** The recipients have no record. */
  case NoRecords

  /** The merged document broke a rule of the schema: what the rules said. */
  case Invalid(rules: Vector[String])

  def message: String = this match
    case NoRecipients   => "The document has no recipients to merge."
    case NoRecords      => "The recipients have no record."
    case Invalid(rules) => rules.mkString("The merged document is not valid: ", "; ", "")

/** Word's Finish & Merge (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL228): the main document of a
  * mail merge with the values of its recipients in its merge fields.
  *
  * A merge field becomes a text run with the field's formatting and the record's value, or nothing
  * where the value is empty; every other field stays a field. The recipients leave the head. Each
  * record is the body of the main document; in one document ([[merge]]) every record after the
  * first begins with a section break to a new page that repeats the first section's page setup, its
  * headers and footers, and restarts the page numbers at 1, as Word's "Edit Individual Documents"
  * puts each letter on pages of its own.
  *
  * The first record keeps the main document's node ids, the later ones get new ones; a
  * cross-reference in a record points into that record. Comments and tracked changes of the main
  * document are copied with each record as they stand.
  */
object MailMerge:

  /** Every record of `data` in one document, each on new pages. */
  def merge(template: Document, data: MergeData): Either[MergeError, Document] =
    if data.size == 0 then Left(MergeError.NoRecords)
    else build(template, (0 until data.size).map(data.record).toVector)

  /** Every record of the document's own recipients in one document. */
  def merge(template: Document): Either[MergeError, Document] =
    recipients(template).flatMap(merge(template, _))

  /** One document for each record of `data`, in order. */
  def letters(template: Document, data: MergeData): Either[MergeError, Vector[Document]] =
    if data.size == 0 then Left(MergeError.NoRecords)
    else
      (0 until data.size).foldLeft[Either[MergeError, Vector[Document]]](Right(Vector.empty)) {
        (done, index) => done.flatMap(found => letter(template, data.record(index)).map(found :+ _))
      }

  /** One document for each of the document's own records. */
  def letters(template: Document): Either[MergeError, Vector[Document]] =
    recipients(template).flatMap(letters(template, _))

  /** The main document with one record's values, which are named by column. */
  def letter(template: Document, record: Map[String, String]): Either[MergeError, Document] =
    build(template, Vector(record))

  private def recipients(template: Document): Either[MergeError, MergeData] =
    MailMergeNode.of(template).map(_.data).toRight(MergeError.NoRecipients)

  // -----------------------------------------------------------------------------------------

  private def build(
      template: Document,
      records: Vector[Map[String, String]]
  ): Either[MergeError, Document] =
    val nodes                         = Vector.newBuilder[EditorNode]
    val filled                        = scala.collection.mutable.HashSet.empty[NodeId]
    val taken                         = scala.collection.mutable.HashSet.empty[NodeId]
    var serial                        = 0
    def fresh(prefix: String): NodeId =
      var id = NodeId(s"$prefix-$serial")
      while template.contains(id) || taken(id) do
        serial += 1
        id = NodeId(s"$prefix-$serial")
      serial += 1
      taken += id
      id

    val first = FirstSectionNode.of(template)
    // The first section's setup in full: a marker that leaves a property out takes the one of the
    // section before it, which is the main document's last section for every record after the first.
    val firstSetup =
      Sections
        .of(template)
        .headOption
        .fold(PageSetup.default)(_.setup)
        .properties
        .overlaid(first.fold(FormatSet.empty)(_.setup)) - OddEvenPages.propertyId -
        Hyphenation.propertyId

    // The head: as it was, without the recipients, its stories filled with the first record.
    val headParts = template.headId.toVector.flatMap { head =>
      val kept = template.childrenOf(head).filterNot(_ == MailMergeNode.fixedId)
      template.node(head).foreach(node => nodes += withChildren(template, node, kept))
      kept.foreach(part => copy(template, part, records.head, identity, identity, nodes, filled))
      kept
    }
    headParts: Unit

    val blocks = template.childrenOf(template.rootId)
    val inBody = template.subtreeOf(template.rootId).toSet
    val body   = Vector.newBuilder[NodeId]
    records.zipWithIndex.foreach { (record, index) =>
      if index == 0 then
        blocks.foreach(block => copy(template, block, record, identity, identity, nodes, filled))
        body ++= blocks
      else
        val prefix = s"merge$index"
        val ids    = scala.collection.mutable.HashMap.empty[NodeId, NodeId]
        // A reference to a node of the body points into the record; one into the head stays.
        def map(id: NodeId): NodeId =
          if id == template.rootId then id else ids.getOrElseUpdate(id, fresh(prefix))
        def target(id: NodeId): NodeId = if inBody(id) then map(id) else id
        // The break that begins the record: the first section's page setup, a new page, page 1.
        val stories = first.toVector.flatMap(_.children)
        val start   = firstSetup + SectionBreak(SectionStart.NextPage) +
          firstSetup
            .get(PageNumbering)
            .fold(PageNumbering(start = Some(1)))(_.copy(start = Some(1)))
        val section = SectionNode(fresh(prefix), start, stories.map(map))
        nodes += section
        stories.foreach(story => copy(template, story, record, map, target, nodes, filled))
        body += section.id
        blocks.foreach(block => copy(template, block, record, map, target, nodes, filled))
        body ++= blocks.map(map)
    }
    template
      .node(template.rootId)
      .foreach(root => nodes += withChildren(template, root, body.result()))

    Document
      .build(
        template.schema,
        template.rootId,
        normalized(template.schema, nodes.result(), filled.toSet),
        template.headId
      )
      .left
      .map(violations => MergeError.Invalid(violations.map(_.render)))

  // A subtree under new ids (`map`), its merge fields filled from `record`.
  private def copy(
      template: Document,
      id: NodeId,
      record: Map[String, String],
      map: NodeId => NodeId,
      target: NodeId => NodeId,
      into: scala.collection.mutable.Builder[EditorNode, Vector[EditorNode]],
      filled: scala.collection.mutable.Set[NodeId]
  ): Unit =
    template.node(id).foreach {
      case FieldNode(_, FieldKind.MergeField(name), marks, _) =>
        filled += map(id)
        into += TextNode(map(id), record.getOrElse(name, ""), marks)
      case field @ FieldNode(_, FieldKind.CrossReference(to, show), _, _) =>
        into += field.copy(id = map(id), field = FieldKind.CrossReference(target(to), show))
      case element: ElementNode =>
        into += withChildren(
          template,
          rekeyed(template, element, map(id)),
          element.children.map(map)
        )
        element.children.foreach(child => copy(template, child, record, map, target, into, filled))
      case leaf => into += rekeyed(template, leaf, map(id))
    }

  private def rekeyed(template: Document, node: EditorNode, id: NodeId): EditorNode =
    if node.id == id then node
    else
      def run[N <: EditorNode](kind: NodeType[N]): EditorNode =
        kind.rekey(kind.project(node).get, id)
      template.schema.descriptorFor(node) match
        case Some(kind) => run(kind)
        case None       => throw EditorContractViolation(s"No node type for ${node.id.value}")

  private def withChildren(
      template: Document,
      node: EditorNode,
      children: Vector[NodeId]
  ): EditorNode =
    node match
      case element: ElementNode if element.children != children =>
        def run[N <: ElementNode](kind: ElementNodeType[N]): EditorNode =
          kind.withChildren(kind.project(element).get, children)
        template.schema.descriptorFor(element) match
          case Some(kind: ElementNodeType[?]) => run(kind)
          case _ => throw EditorContractViolation(s"No element type for ${node.id.value}")
      case other => other

  // A value in place of a field sits between runs: an empty one goes (unless it is all its block
  // holds), and it is joined to a run beside it with the same marks, as the editor keeps its runs.
  // Runs the main document has as they are stay so.
  private def normalized(
      schema: Schema,
      nodes: Vector[EditorNode],
      filled: Set[NodeId]
  ): Vector[EditorNode] =
    val byId    = scala.collection.mutable.LinkedHashMap.from(nodes.map(node => node.id -> node))
    val parents = nodes.collect {
      case element: ElementNode if element.children.exists(filled) => element
    }
    def gone(node: EditorNode) = node match
      case text: TextNode => text.text.isEmpty && filled(text.id)
      case _              => false
    parents.foreach { parent =>
      val all  = parent.children.flatMap(byId.get)
      val runs = if all.forall(gone) then all.take(1) else all.filterNot(gone)
      all.filterNot(runs.contains).foreach(node => byId.remove(node.id): Unit)
      if runs.exists { case _: TextNode => true; case _ => false } then
        val kept = Vector.newBuilder[EditorNode]
        // The run before, and whether a value went into it.
        var last = Option.empty[(TextNode, Boolean)]
        runs.foreach {
          case text: TextNode =>
            last match
              case Some((before, value))
                  if before.marks == text.marks && (value || filled(text.id)) =>
                val joined = before.copy(text = before.text + text.text)
                byId(before.id) = joined
                byId.remove(text.id): Unit
                last = Some(joined -> true)
              case _ =>
                kept += text
                last = Some(text -> filled(text.id))
          case other =>
            kept += other
            last = None
        }
        val children = kept.result().map(_.id)
        if children != parent.children then
          val current = byId(parent.id)
          byId(parent.id) = current match
            case element: ElementNode =>
              def run[N <: ElementNode](kind: ElementNodeType[N]): EditorNode =
                kind.withChildren(kind.project(element).get, children)
              schema.descriptorFor(element) match
                case Some(kind: ElementNodeType[?]) => run(kind)
                case _                              => current
            case other => other
    }
    byId.values.toVector
