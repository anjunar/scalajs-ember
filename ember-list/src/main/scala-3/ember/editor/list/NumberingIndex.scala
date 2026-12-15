package ember.editor.list

import ember.editor.core.*
import ember.editor.format.*

import scala.collection.mutable

/** The label of a numbered block: what its view draws in front of its text
  * (docs/WORD-LEVEL-PLAN.md, 5.4).
  *
  * @param text
  *   the label, "1.2." or a bullet
  * @param suffix
  *   what follows it
  */
final case class NumberLabel(
    definition: NumberingId,
    level: Int,
    text: String,
    suffix: LevelSuffix
)

/** The numbering of a document: the labels its blocks show, and which nodes a definition formats.
  *
  * @param catalog
  *   the definitions it was computed with
  * @param sheet
  *   the style sheet it was computed with, whose styles may number paragraphs
  * @param labels
  *   every block that shows a label: a numbered paragraph or heading, and the first block of an
  *   item of a numbered list
  * @param members
  *   every node whose look a definition gives, with the definition: numbered blocks, numbered
  *   lists, their items and the blocks of their items
  */
final case class NumberingValue(
    catalog: NumberingCatalog,
    sheet: StyleSheet,
    labels: Map[NodeId, NumberLabel],
    members: Map[NodeId, NumberingId]
):

  /** The label a block shows, if it shows one. */
  def labelOf(block: NodeId): Option[NumberLabel] = labels.get(block)

object NumberingValue:

  /** The numbering of a document that numbers nothing. */
  val empty: NumberingValue =
    NumberingValue(NumberingCatalog.empty, StyleSheet.empty, Map.empty, Map.empty)

/** The numbering index (docs/WORD-LEVEL-PLAN.md, 5.4 and 5.3.5): the labels of a document, derived
  * and never stored. Nothing in the document holds "3."; inserting an item renumbers the ones after
  * it, and this index names them, so that their views draw again ([[Commit.invalidated]]).
  *
  * ==How it counts==
  *
  * In document order, with one set of nine counters per definition, as Word counts paragraphs that
  * name one numbering. A numbered paragraph advances its level's counter, or starts it again at its
  * [[NumberingRestart]]; a deeper level starts again after it as its [[LevelRestart]] says. The
  * items of a numbered list advance the level of the list's depth; a list starts that counter again
  * at its `start` unless it continues ([[ListNumbering.continues]]). A level not used yet is shown
  * as one below its start, as Word shows "0.1" for a second-level heading before any first.
  *
  * A block directly in a list item is numbered by its list or not at all: its own numbering, and
  * its style's, are not counted (5.4: one way to number a paragraph).
  *
  * ==Incremental==
  *
  * A commit whose changes reach neither the numbering sheet, nor the style sheet, nor a list, nor a
  * block that is or becomes numbered returns the index it had, the same object: a keystroke costs a
  * look at the ids it changed. Every other commit counts again. A property test holds [[update]]
  * equal to [[compute]].
  */
object NumberingIndex extends DerivedIndex[NumberingValue]:

  val name: String = "ember.list.numbering"

  val initial: NumberingValue = NumberingValue.empty

  private val Unset = Int.MinValue

  def compute(document: DocumentRead): NumberingValue =
    compute(document, NumberingCatalog.of(document), StyleSheet.of(document))

  private def compute(
      document: DocumentRead,
      catalog: NumberingCatalog,
      sheet: StyleSheet
  ): NumberingValue =
    val counters = mutable.HashMap.empty[NumberingId, Array[Int]]
    val labels   = Map.newBuilder[NodeId, NumberLabel]
    val members  = Map.newBuilder[NodeId, NumberingId]
    val ofStyle  = mutable.HashMap.empty[StyleId, Option[Numbering]]

    def advance(
        definition: NumberingDefinitionNode,
        level: Int,
        restartAt: Option[Int]
    ): NumberLabel =
      val values = counters.getOrElseUpdate(definition.definition, Array.fill(9)(Unset))
      val levels = definition.levels
      val own    = levels(level)
      values(level) = restartAt.getOrElse(
        if values(level) == Unset then own.start else values(level) + 1
      )
      (level + 1 until 9).foreach { deeper =>
        levels.lift(deeper).fold(LevelRestart.AfterHigher)(_.restart) match
          case LevelRestart.AfterHigher                         => values(deeper) = Unset
          case LevelRestart.AfterLevel(after) if level <= after => values(deeper) = Unset
          case _                                                => ()
      }
      val shown = Vector.tabulate(level + 1) { k =>
        if values(k) == Unset then levels.lift(k).fold(0)(_.start - 1) else values(k)
      }
      NumberLabel(
        definition.definition,
        level,
        NumberLabels.label(levels, level, shown),
        own.suffix
      )

    def numbered(node: EditorNode): Option[(NumberingDefinitionNode, Int)] =
      val own = node match
        case formatted: FormattedNode => formatted.format.get(Numbering)
        case _                        => None
      own
        .orElse(
          ParagraphStyles
            .of(node, sheet)
            .flatMap(style =>
              ofStyle.getOrElseUpdate(style, ParagraphNumbering.ofStyle(style, sheet))
            )
        )
        .collect { case Numbering.Numbered(definition, level) => (definition, level) }
        .flatMap((definition, level) =>
          catalog.definition(definition).filter(level < _.levels.length).map(_ -> level)
        )

    def restartOf(node: EditorNode): Option[Int] = node match
      case formatted: FormattedNode => formatted.format.get(NumberingRestart).map(_.start)
      case _                        => None

    // `definition` and `depth` of the list the walk is in; `inItem` for the children of an item.
    def visit(id: NodeId, definition: Option[NumberingId], depth: Int, inItem: Boolean): Unit =
      document.node(id) match
        case Some(list: ListNode) =>
          val own       = list.format.get(ListNumbering)
          val at        = depth + 1
          val effective = own.map(_.definition).orElse(definition)
          val found     = effective.flatMap(catalog.definition)
          val level     = math.min(at, 8)
          effective.foreach(numbering => members += list.id -> numbering)
          var first = true
          list.children.foreach { child =>
            document.node(child) match
              case Some(item: ListItemNode) =>
                found.filter(level < _.levels.length).foreach { definitionNode =>
                  val restartAt =
                    if first && !own.exists(_.continues) then Some(list.start) else None
                  val label = advance(definitionNode, level, restartAt)
                  members += item.id -> definitionNode.definition
                  val blocks = item.children
                    .filter(child => document.node(child).exists(TextBlocks.isTextBlock))
                  blocks.foreach(block => members += block -> definitionNode.definition)
                  item.children.headOption.filter(blocks.contains).foreach(labels += _ -> label)
                }
                first = false
                item.children.foreach(visit(_, effective, at, inItem = true))
              case _ => visit(child, effective, at, inItem = false)
          }
        case Some(node) if TextBlocks.isTextBlock(node) =>
          if !inItem then
            numbered(node).foreach { (definitionNode, level) =>
              labels += id  -> advance(definitionNode, level, restartOf(node))
              members += id -> definitionNode.definition
            }
        case Some(element: ElementNode) =>
          element.children.foreach(visit(_, definition, depth, inItem = false))
        case _ => ()

    visit(document.rootId, None, -1, inItem = false)
    NumberingValue(catalog, sheet, labels.result(), members.result())

  /** Whether a node in the new document can change the numbering. */
  private def relevant(node: EditorNode, sheet: StyleSheet): Boolean = node match
    case _: ListNode | _: ListItemNode                            => true
    case formatted: FormattedNode if TextBlocks.isTextBlock(node) =>
      formatted.format.contains(NumberingRestart.propertyId) ||
      ParagraphNumbering.of(node, sheet).exists(_.isInstanceOf[Numbering.Numbered])
    case _ => false

  override def update(
      previous: NumberingValue,
      document: DocumentRead,
      changes: ChangeSet
  ): NumberingValue =
    if changes.documentReplaced then compute(document)
    else
      var catalogTouched = false
      var sheetTouched   = false
      var reached        = false
      val ids            =
        changes.created.iterator ++ changes.updated.iterator ++ changes.removed.iterator ++
          changes.moved.iterator ++ changes.childListChanged.iterator
      ids.foreach { id =>
        if NumberingCatalog.isPart(id) then catalogTouched = true
        else if id == StyleSheetNode.fixedId || StyleNode.styleIdOf(id).isDefined then
          sheetTouched = true
        else if !reached then
          reached = previous.members.contains(id) ||
            document.node(id).exists(relevant(_, previous.sheet))
      }
      if !catalogTouched && !sheetTouched && !reached then previous
      else
        val catalog = if catalogTouched then NumberingCatalog.of(document) else previous.catalog
        val sheet   = if sheetTouched then StyleSheet.of(document) else previous.sheet
        val next    = compute(document, catalog, sheet)
        if next == previous then previous else next

  /** The blocks whose label changed, the nodes a definition began or stopped formatting, and every
    * node of a definition that changed.
    */
  def invalidated(before: NumberingValue, after: NumberingValue): Set[NodeId] =
    if before eq after then Set.empty
    else
      def differ[V](a: Map[NodeId, V], b: Map[NodeId, V]): Iterator[NodeId] =
        (a.keysIterator ++ b.keysIterator).filter(id => a.get(id) != b.get(id))
      val changed = (before.catalog.definitions.keySet ++ after.catalog.definitions.keySet).filter(
        id => before.catalog.definition(id) != after.catalog.definition(id)
      )
      val ofChanged =
        if changed.isEmpty then Iterator.empty
        else
          (before.members.iterator ++ after.members.iterator).collect {
            case (id, definition) if changed(definition) => id
          }
      (differ(before.labels, after.labels) ++ differ(
        before.members,
        after.members
      ) ++ ofChanged).toSet

/** Where the views of a profile find the labels of the document they draw.
  *
  * A view is given a document, not a session. Where a session that this object follows holds that
  * document, its [[NumberingIndex]] answers, brought up to date by each commit; otherwise the
  * labels are computed from the document, and kept for as long as the same document is asked about.
  */
final class NumberingLabels:

  @volatile private var followed: Vector[EditorSession]                  = Vector.empty
  @volatile private var computed: Option[(DocumentRead, NumberingValue)] = None

  /** Reads the labels of this session's documents from its index. */
  def follow(session: EditorSession): Unit = synchronized {
    if !followed.contains(session) then followed = followed :+ session
  }

  /** Stops reading from this session. */
  def unfollow(session: EditorSession): Unit = synchronized {
    followed = followed.filterNot(_ eq session)
  }

  /** The numbering of a document. */
  def of(document: DocumentRead): NumberingValue =
    followed.iterator
      .filter(_.document eq document)
      .flatMap(_.state.fields.get(NumberingIndex))
      .nextOption()
      .getOrElse(
        computed match
          case Some((known, value)) if known eq document => value
          case _                                         =>
            val value = NumberingIndex.compute(document)
            computed = Some(document -> value)
            value
      )

  /** The label a block of a document shows. */
  def labelOf(document: DocumentRead, block: NodeId): Option[NumberLabel] =
    of(document).labelOf(block)
