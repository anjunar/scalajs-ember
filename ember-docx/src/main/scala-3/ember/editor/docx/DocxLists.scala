package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering, NumberingIndex}
import ember.editor.richtext.ParagraphNode
import ember.editor.note.{NoteIndex, NoteNode}
import ember.editor.section.{FirstSectionNode, HeaderFooterNode, SectionNode}
import ember.editor.table.{TableCellNode, TableNode, TableRowNode}

import scala.collection.mutable

/** Lists from numbered paragraphs (docs/WORD-LEVEL-PLAN.md, 5.4; D-WL151): a pass over the body the
  * import has built, before the document is.
  *
  * ==Which paragraphs become a list==
  *
  * A run of siblings in the root or in a table cell, each a paragraph (no heading) with a numbering
  * of its own of one definition at a level that definition has, beginning at the first level and
  * going at most one level deeper from one paragraph to the next. Such a run is a clean nest: it
  * becomes one list, whose items each hold one paragraph and the nested list that follows it, the
  * level being the depth. A paragraph that starts its counter again ([[NumberingRestart]]) can only
  * be the first of a list; elsewhere it ends the run. What does not nest so stays a numbered
  * paragraph: levels that skip, numbered headings, paragraphs their style numbers.
  *
  * ==Where a list starts==
  *
  * A list whose first paragraph starts the counter again starts where it did. Otherwise a list
  * whose counter was not used yet starts at its level's start; a list whose counter was used goes
  * on counting (`ListNumbering(definition, continues = true)`), and so does a list whose level
  * starts below 1, which no `ListNode` can start at. The top list names the definition; a nested
  * list names it only where it goes on counting.
  *
  * ==Checked==
  *
  * The lists are kept only where the numbering index gives every block the label it gave the
  * paragraphs: a run whose blocks would show another label stays as it was.
  */
private[docx] object DocxLists:

  /** One paragraph of a run: its definition and level, and the value it starts again at. */
  private final case class Entry(
      container: NodeId,
      paragraph: ParagraphNode,
      definition: NumberingId,
      level: Int,
      restart: Option[Int]
  )

  private val Unset = Int.MinValue

  /** `nodes` with the runs that nest cleanly as lists; the lists and their items under ids of
    * `ids`.
    */
  def nest(
      schema: Schema,
      rootId: NodeId,
      headId: NodeId,
      nodes: Vector[EditorNode],
      ids: Ids
  ): Vector[EditorNode] =
    val numbered = nodes.exists {
      case paragraph: ParagraphNode =>
        paragraph.format.get(Numbering).exists(_.isInstanceOf[Numbering.Numbered])
      case _ => false
    }
    if !numbered then nodes
    else
      val byId = mutable.HashMap.empty[NodeId, EditorNode]
      nodes.foreach(node => byId(node.id) = node)
      val before  = new Draft(schema, rootId, headId, byId, Map.empty)
      val catalog = NumberingCatalog.of(before)
      val sheet   = StyleSheet.of(before)
      val fresh   = freshCounters(before, catalog, sheet)
      val runs    = runsOf(before, catalog)
      if runs.isEmpty then nodes
      else
        // The runs are tried under ids of their own, so that only the lists kept take ids of the
        // import, and the ids do not depend on what the check refused.
        var trial             = 0
        def trialId(): NodeId =
          var id = NodeId(s"docx-list-$trial")
          while byId.contains(id) do
            trial += 1
            id = NodeId(s"docx-list-$trial")
          trial += 1
          id
        val labels   = NumberingIndex.compute(before).labels
        var accepted = runs.indices.toSet
        var checked  = false
        while !checked && accepted.nonEmpty do
          val (built, _) = build(byId, runs, accepted, fresh, catalog, () => trialId())
          val after      =
            NumberingIndex.compute(new Draft(schema, rootId, headId, byId, built)).labels
          val differs = accepted.filter(index =>
            runs(index).exists(entry =>
              labels.get(entry.paragraph.id) != after.get(entry.paragraph.id)
            )
          )
          if differs.nonEmpty then accepted = accepted -- differs
          else if after != labels then accepted = Set.empty
          else checked = true
        if accepted.isEmpty then nodes
        else
          val (built, added) = build(byId, runs, accepted, fresh, catalog, () => ids.next())
          // The nodes in the order they came, the lists behind them in the order of their ids.
          nodes.map(node => built.getOrElse(node.id, node)) ++ added

  /** The runs of the body, in document order. */
  private def runsOf(document: DocumentRead, catalog: NumberingCatalog): Vector[Vector[Entry]] =
    val runs                                                   = Vector.newBuilder[Vector[Entry]]
    def entry(holder: NodeId, node: EditorNode): Option[Entry] = node match
      case paragraph: ParagraphNode =>
        paragraph.format.get(Numbering).collect {
          case Numbering.Numbered(definition, level)
              if catalog.definition(definition).exists(level < _.levels.length) =>
            Entry(
              holder,
              paragraph,
              definition,
              level,
              paragraph.format.get(NumberingRestart).map(_.start)
            )
        }
      case _ => None
    def container(holder: NodeId, children: Vector[NodeId]): Unit =
      var open          = Vector.empty[Entry]
      def close(): Unit =
        if open.nonEmpty then runs += open
        open = Vector.empty
      children.flatMap(document.node).foreach { node =>
        val found = entry(holder, node)
        found match
          case Some(next) if open.nonEmpty && continues(open.last, next)    => open :+= next
          case Some(next) if next.level == 0 && next.restart.forall(_ >= 1) =>
            close()
            open = Vector(next)
          case _ =>
            close()
            table(node)
      }
      close()
    def table(node: EditorNode): Unit = node match
      case found: TableNode =>
        found.children.flatMap(document.node).foreach {
          case row: TableRowNode =>
            row.children.flatMap(document.node).foreach {
              case cell: TableCellNode => container(cell.id, cell.children)
              case _                   => ()
            }
          case _ => ()
        }
      case section: SectionNode => stories(section.children)
      case _                    => ()
    // The headers and footers of a section hold lists as the body does (DX3).
    def stories(ids: Vector[NodeId]): Unit =
      ids.flatMap(document.node).foreach {
        case story: HeaderFooterNode => container(story.id, story.children)
        case _                       => ()
      }
    FirstSectionNode.of(document).foreach(first => stories(first.children))
    document.node(document.rootId).foreach {
      case root: ElementNode => container(root.id, root.children)
      case _                 => ()
    }
    // A note holds lists as the body does (DX3).
    NoteIndex.notesOf(document).foreach(note => container(note.id, note.children))
    runs.result()

  /** Whether `next` goes on the run that ends with `last`: one definition, at most one level
    * deeper, and a restart only where a nested list begins.
    */
  private def continues(last: Entry, next: Entry): Boolean =
    next.definition == last.definition && next.level <= last.level + 1 &&
      next.restart.forall(start => start >= 1 && next.level == last.level + 1)

  /** For each numbered paragraph, whether its level's counter was not used yet where it stands, as
    * the numbering index counts (NumberingIndex): in document order, one set of counters per
    * definition, deeper levels set back after a level above as their restart says.
    */
  private def freshCounters(
      document: DocumentRead,
      catalog: NumberingCatalog,
      sheet: StyleSheet
  ): Set[NodeId] =
    val counters = mutable.HashMap.empty[NumberingId, Array[Int]]
    val fresh    = Set.newBuilder[NodeId]
    val ofStyle  = mutable.HashMap.empty[StyleId, Option[Numbering]]
    def numbering(node: EditorNode): Option[Numbering] =
      val own = node match
        case formatted: FormattedNode => formatted.format.get(Numbering)
        case _                        => None
      own.orElse(
        ParagraphStyles
          .of(node, sheet)
          .flatMap(style =>
            ofStyle.getOrElseUpdate(style, ParagraphNumbering.ofStyle(style, sheet))
          )
      )
    def visit(id: NodeId): Unit = document.node(id) match
      case Some(node) if TextBlocks.isTextBlock(node) =>
        numbering(node)
          .collect { case Numbering.Numbered(key, level) => key -> level }
          .flatMap((key, level) =>
            catalog.definition(key).filter(level < _.levels.length).map(_ -> level)
          )
          .foreach { (definition, level) =>
            val values = counters.getOrElseUpdate(definition.definition, Array.fill(9)(Unset))
            if values(level) == Unset then fresh += id
            val restart = node match
              case formatted: FormattedNode => formatted.format.get(NumberingRestart).map(_.start)
              case _                        => None
            values(level) = restart.getOrElse(
              if values(level) == Unset then definition.levels(level).start else values(level) + 1
            )
            (level + 1 until 9).foreach { deeper =>
              definition.levels.lift(deeper).fold(LevelRestart.AfterHigher)(_.restart) match
                case LevelRestart.AfterHigher                         => values(deeper) = Unset
                case LevelRestart.AfterLevel(after) if level <= after => values(deeper) = Unset
                case _                                                => ()
            }
          }
      case Some(element: ElementNode) => element.children.foreach(visit)
      case _                          => ()
    visit(document.rootId)
    fresh.result()

  /** What the accepted runs change: the containers' children, the paragraphs without their
    * numbering, and the lists and items under new ids, issued in document order; and the lists and
    * items in that order.
    */
  private def build(
      byId: collection.Map[NodeId, EditorNode],
      runs: Vector[Vector[Entry]],
      accepted: Set[Int],
      fresh: Set[NodeId],
      catalog: NumberingCatalog,
      ids: () => NodeId
  ): (Map[NodeId, EditorNode], Vector[EditorNode]) =
    val out      = mutable.HashMap.empty[NodeId, EditorNode]
    val added    = mutable.ArrayBuffer.empty[NodeId]
    val replaced = mutable.HashMap.empty[NodeId, NodeId]
    val gone     = mutable.HashSet.empty[NodeId]
    val holders  = mutable.LinkedHashSet.empty[NodeId]
    runs.zipWithIndex.foreach { (run, index) =>
      if accepted(index) then
        val top = list(run, 0, 0, fresh, catalog, ids, out, added)._1
        replaced(run.head.paragraph.id) = top
        holders += run.head.container
        run.foreach { entry =>
          val paragraph = entry.paragraph
          out(paragraph.id) = paragraph.withFormat(
            paragraph.format - Numbering.propertyId - NumberingRestart.propertyId
          )
          if entry ne run.head then gone += paragraph.id
        }
    }
    def children(of: Vector[NodeId]): Vector[NodeId] =
      of.filterNot(gone).map(id => replaced.getOrElse(id, id))
    holders.foreach { holder =>
      byId.get(holder) match
        case Some(root: RootNode) => out(root.id) = root.copy(children = children(root.children))
        case Some(cell: TableCellNode) =>
          out(cell.id) = cell.copy(children = children(cell.children))
        case Some(story: HeaderFooterNode) =>
          out(story.id) = story.copy(children = children(story.children))
        case Some(note: NoteNode) => out(note.id) = note.copy(children = children(note.children))
        case _                    => ()
    }
    (out.toMap, added.toVector.map(out))

  /** The list of `run` from `from` on at `depth`, and where the run goes on after it. */
  private def list(
      run: Vector[Entry],
      from: Int,
      depth: Int,
      fresh: Set[NodeId],
      catalog: NumberingCatalog,
      ids: () => NodeId,
      out: mutable.HashMap[NodeId, EditorNode],
      added: mutable.ArrayBuffer[NodeId]
  ): (NodeId, Int) =
    val first      = run(from)
    val definition = catalog.definition(first.definition).get
    val level      = definition.levels(depth)
    val listId     = ids()
    added += listId
    val (start, goesOn) = first.restart match
      case Some(start)                                           => (start, false)
      case None if fresh(first.paragraph.id) && level.start >= 1 => (level.start, false)
      case None                                                  => (math.max(1, level.start), true)
    val format =
      if depth == 0 || goesOn then FormatSet.of(ListNumbering(first.definition, goesOn))
      else FormatSet.empty
    val kind = level.format match
      case NumberFormat.Bullet | NumberFormat.NoNumber => ListKind.Unordered
      case _                                           => ListKind.Ordered
    val items = Vector.newBuilder[NodeId]
    var at    = from
    while at < run.length && run(at).level == depth do
      val itemId = ids()
      added += itemId
      val children = Vector.newBuilder[NodeId]
      children += run(at).paragraph.id
      at += 1
      if at < run.length && run(at).level == depth + 1 then
        val (nested, next) = list(run, at, depth + 1, fresh, catalog, ids, out, added)
        children += nested
        at = next
      out(itemId) = ListItemNode(itemId, children.result())
      items += itemId
    out(listId) = ListNode(listId, items.result(), kind, start, format = format)
    (listId, at)

/** A document read from nodes the import has not built into a document yet, with what a pass
  * changes over them: what the numbering index needs to compare the labels before and after it.
  */
private[docx] final class Draft(
    val schema: Schema,
    val rootId: NodeId,
    head: NodeId,
    byId: collection.Map[NodeId, EditorNode],
    changed: Map[NodeId, EditorNode]
) extends DocumentRead:

  override val headId: Option[NodeId] = Some(head)

  private lazy val parents: Map[NodeId, NodeId] =
    ids
      .flatMap(node)
      .flatMap {
        case element: ElementNode => element.children.iterator.map(_ -> element.id)
        case _                    => Iterator.empty
      }
      .toMap

  // The head is not changed by a pass, and the readers of the head ask for nothing else: its
  // parents are found without the body.
  private lazy val headParents: Map[NodeId, NodeId] =
    def walk(id: NodeId): Iterator[(NodeId, NodeId)] = byId.get(id) match
      case Some(element: ElementNode) =>
        element.children.iterator.flatMap(child => Iterator(child -> id) ++ walk(child))
      case _ => Iterator.empty
    walk(head).toMap

  def size: Int = byId.size + changed.keysIterator.count(id => !byId.contains(id))

  def node(id: NodeId): Option[EditorNode] = changed.get(id).orElse(byId.get(id))

  def parentOf(id: NodeId): Option[NodeId] =
    headParents.get(id).orElse(if id == head || id == rootId then None else parents.get(id))

  def ids: Iterator[NodeId] = byId.keysIterator ++ changed.keysIterator.filterNot(byId.contains)
