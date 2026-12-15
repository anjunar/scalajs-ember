package ember.editor.format

import ember.editor.core.*

/** Which blocks and runs use which style: the index a style change is reported through
  * (docs/WORD-LEVEL-PLAN.md, 5.3.5 and C-WL5).
  *
  * @param sheet
  *   the style sheet of the document
  * @param blocks
  *   every text block and the paragraph style that applies to it: the one it names (or its heading
  *   level implies), the default where it names none, `None` where neither is there
  * @param characters
  *   every run or marked atom that names a character style, and that style
  */
final case class StyleUsageValue(
    sheet: StyleSheet,
    blocks: Map[NodeId, Option[StyleId]],
    characters: Map[NodeId, StyleId]
)

object StyleUsageValue:

  /** The index of a document without text. */
  val empty: StyleUsageValue = StyleUsageValue(StyleSheet.empty, Map.empty, Map.empty)

/** The style index (docs/WORD-LEVEL-PLAN.md, 5.3.5): a style change touches one [[StyleNode]] and
  * changes how hundreds of blocks look, but the change set lists only the style node. This index
  * names the blocks and runs whose resolved formatting a change of the sheet changed, so that the
  * projection redraws them ([[Commit.invalidated]]).
  *
  * ==What a change of the sheet reaches==
  *
  * A changed, added or removed style, and every style based on it through any chain; a block that
  * uses one of them and a run that names one. A change of the document defaults, or of a default
  * character style, reaches every block, because every run inherits from them. A block whose own
  * style reference changed is reported too, although the change set has it already.
  *
  * ==Incremental==
  *
  * A commit that changes neither the sheet nor a block's style nor a run's character style returns
  * the index it had, the same object, so that [[Commit]] compares nothing. A property test holds
  * [[update]] equal to [[compute]].
  */
object StyleUsage extends DerivedIndex[StyleUsageValue]:

  val name: String = "ember.format.style-usage"

  val initial: StyleUsageValue = StyleUsageValue.empty

  private def characterStyle(node: EditorNode): Option[StyleId] = node match
    case marked: MarkedNode =>
      marked.marks.get(CharacterStyle.markId).collect { case CharacterStyle(style) => style }
    case _ => None

  private def everything(document: DocumentRead): Iterator[EditorNode] =
    (document.subtreeOf(document.rootId) ++ document.headId.iterator.flatMap(document.subtreeOf))
      .flatMap(document.node)

  def compute(document: DocumentRead): StyleUsageValue =
    val sheet      = StyleSheet.of(document)
    val blocks     = Map.newBuilder[NodeId, Option[StyleId]]
    val characters = Map.newBuilder[NodeId, StyleId]
    everything(document).foreach { node =>
      if TextBlocks.isTextBlock(node) then blocks += node.id -> ParagraphStyles.of(node, sheet)
      characterStyle(node).foreach(style => characters += node.id -> style)
    }
    StyleUsageValue(sheet, blocks.result(), characters.result())

  override def update(
      previous: StyleUsageValue,
      document: DocumentRead,
      changes: ChangeSet
  ): StyleUsageValue =
    // The sheet is read again only where the change set names a node of it: a keystroke costs
    // a look at the ids it changed, not a walk through the styles.
    val sheet = if touchesSheet(changes) then StyleSheet.of(document) else previous.sheet
    // A new default paragraph style changes the style of every block that names none.
    if changes.documentReplaced ||
      sheet.default(StyleKind.Paragraph) != previous.sheet.default(StyleKind.Paragraph)
    then compute(document)
    else
      var blocks          = previous.blocks
      var characters      = previous.characters
      var blocksMoved     = false
      var charactersMoved = false

      // Each entry is compared as it is set, so that an unchanged index costs no comparison of
      // whole maps.
      def setBlock(id: NodeId, style: Option[Option[StyleId]]): Unit =
        if blocks.get(id) != style then
          blocksMoved = true
          blocks = style.fold(blocks - id)(blocks.updated(id, _))

      def setCharacter(id: NodeId, style: Option[StyleId]): Unit =
        if characters.get(id) != style then
          charactersMoved = true
          characters = style.fold(characters - id)(characters.updated(id, _))

      // A created block brings its subtree, and every node of it is in `created`.
      (changes.created ++ changes.updated ++ changes.removed).foreach { id =>
        val node = document.node(id)
        setBlock(id, node.filter(TextBlocks.isTextBlock).map(ParagraphStyles.of(_, sheet)))
        setCharacter(id, node.flatMap(characterStyle))
      }
      val sameSheet = (sheet eq previous.sheet) || sheet == previous.sheet
      // A heading whose implied style appeared or went with the sheet.
      if !sameSheet then
        blocks.keysIterator.toVector.foreach(id =>
          document.node(id).foreach(node => setBlock(id, Some(ParagraphStyles.of(node, sheet))))
        )
      if sameSheet && !blocksMoved && !charactersMoved then previous
      else StyleUsageValue(if sameSheet then previous.sheet else sheet, blocks, characters)

  /** Whether a change set names a node of the style sheet, or replaces the document. */
  private[format] def touchesSheet(changes: ChangeSet): Boolean =
    changes.documentReplaced ||
      (changes.created.iterator ++ changes.updated ++ changes.removed ++ changes.moved ++
        changes.childListChanged).exists(isSheetNode)

  /** The sheet and its styles: the fixed id, and the ids made from style keys. */
  private def isSheetNode(id: NodeId): Boolean =
    id == StyleSheetNode.fixedId || StyleNode.styleIdOf(id).isDefined

  def invalidated(before: StyleUsageValue, after: StyleUsageValue): Set[NodeId] =
    val everyBlock = before.blocks.keySet ++ after.blocks.keySet
    val changed    = changedStyles(before.sheet, after.sheet)
    val defaults   = before.sheet.defaults != after.sheet.defaults ||
      before.sheet.default(StyleKind.Character) != after.sheet.default(StyleKind.Character) ||
      changed.exists(id =>
        after.sheet.default(StyleKind.Character).exists(_.styleId == id) ||
          before.sheet.default(StyleKind.Character).exists(_.styleId == id)
      )
    if defaults then everyBlock ++ before.characters.keySet ++ after.characters.keySet
    else
      val affected = reaching(changed, before.sheet) ++ reaching(changed, after.sheet)
      val blocks   = everyBlock.filter { id =>
        val was = before.blocks.get(id).flatten
        val is  = after.blocks.get(id).flatten
        was != is || was.exists(affected) || is.exists(affected)
      }
      val runs = (before.characters.keySet ++ after.characters.keySet).filter { id =>
        val was = before.characters.get(id)
        val is  = after.characters.get(id)
        was != is || was.exists(affected) || is.exists(affected)
      }
      blocks ++ runs

  /** The keys whose style differs between two sheets: changed, added, removed. */
  private def changedStyles(before: StyleSheet, after: StyleSheet): Set[StyleId] =
    if before eq after then Set.empty
    else
      val keys = before.styles.map(_.styleId).toSet ++ after.styles.map(_.styleId)
      keys.filter(id => before.style(id) != after.style(id))

  /** The styles and every style based on one of them through any chain, in this sheet. */
  private def reaching(changed: Set[StyleId], sheet: StyleSheet): Set[StyleId] =
    if changed.isEmpty then Set.empty
    else
      var found = changed
      var grown = true
      while grown do
        val more = sheet.styles.collect {
          case style if !found(style.styleId) && style.basedOn.exists(found) => style.styleId
        }
        grown = more.nonEmpty
        found ++= more
      found
