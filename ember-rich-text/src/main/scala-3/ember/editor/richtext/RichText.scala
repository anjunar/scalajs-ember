package ember.editor.richtext

import ember.editor.core.*

/** Das Rich-Text-Profil als Extension.
  *
  * ==Was es beitraegt==
  *
  * Die Knotenarten `RootNode`, `TextNode` und [[ParagraphNode]], die vier Editing-Commands und die
  * Normalisierung, die eine editierbare Flaeche bewohnbar haelt.
  *
  * Dass Wurzel und Textlauf hier mitgebracht werden, obwohl sie im Kern definiert sind, ist
  * Absicht: der Kern ist ein Modell, kein Profil. Er registriert nichts von selbst. Ein Modul, das
  * auf rich-text aufbaut (P13 Listen, P14 Links), traegt sie nicht erneut bei -- es deklariert
  * `dependsOn` und bekommt sie ueber die Aufloesung.
  *
  * ==Was es seit P12 dazu beitraegt==
  *
  * Marks (§8.2), Heading, Quote und Breaks, die Bereichsformatierung, das Zustandsfeld
  * [[TypingMarks]] und die Textlauf-Normalisierung. Sie gehoeren zusammen: ohne Normalisierung
  * fragmentiert jedes Entformatieren, ohne `TypingMarks` gaebe es kein Format am leeren Caret, und
  * ohne beides waere die Bereichsformatierung eine halbe API.
  *
  * @param generator
  *   Quelle neuer Knoten-IDs. Injiziert, damit Tests deterministische IDs bekommen (§8.3).
  * @param boundaries
  *   Segmentierung fuer die Loeschbefehle. Austauschbar, damit spaeter ein `Intl.Segmenter`-Adapter
  *   danebentreten kann (§11).
  * @param marks
  *   What the levels below a run give it (styles, from WL2 on), for the style-aware toggle.
  *   [[MarkResolver.none]] by default: nothing is inherited.
  * @param split
  *   What Enter opens after a block (styles, from WL2 on). [[BlockSplit.none]] by default: a
  *   paragraph with the block's own formatting.
  */
final class RichText private (
    generator: NodeIdGenerator,
    boundaries: TextBoundaryService,
    marks: MarkResolver,
    split: BlockSplit
) extends Extension:

  val id: ExtensionId = ExtensionId("ember.rich-text")

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(
        RootNode,
        TextNode,
        ParagraphNode,
        HeadingNode,
        QuoteNode,
        BreakNode,
        ThematicBreakNode
      ),
      fields = Vector(TypingMarks),
      marks = StandardMarks.descriptors,
      preCommitRules = Vector(RichText.SelectionInOneStory),
      transforms = Vector(
        RichText.RootNeedsBlock(generator),
        RichText.BlockNeedsText(generator),
        RichText.DropRedundantEmptyText,
        TextRunNormalization.rule
      ),
      commands = Vector(
        CommandRegistration(RichText.InsertText) { (scope, text) =>
          TextEditing.insertText(scope, generator, text)
          CommandResult.Handled
        },
        CommandRegistration(RichText.InsertParagraph) { (scope, _) =>
          TextEditing.insertParagraph(scope, generator, split)
          CommandResult.Handled
        },
        CommandRegistration(RichText.DeleteBackward) { (scope, _) =>
          TextEditing.deleteBackward(scope, boundaries)
          CommandResult.Handled
        },
        CommandRegistration(RichText.DeleteForward) { (scope, _) =>
          TextEditing.deleteForward(scope, boundaries)
          CommandResult.Handled
        },
        CommandRegistration(RichText.ToggleMark) { (scope, mark) =>
          RangeFormatting.toggleMark(scope, generator, mark, marks)
          CommandResult.Handled
        },
        CommandRegistration(RichText.SetHeading) { (scope, level) =>
          BlockFormatting.setHeading(scope, level)
          CommandResult.Handled
        },
        CommandRegistration(RichText.Quote) { (scope, _) =>
          BlockFormatting.quote(scope, generator)
          CommandResult.Handled
        },
        CommandRegistration(RichText.Unquote) { (scope, _) =>
          BlockFormatting.unquote(scope)
          CommandResult.Handled
        },
        CommandRegistration(RichText.InsertBreak) { (scope, kind) =>
          BlockFormatting.insertBreak(scope, generator, kind)
          CommandResult.Handled
        },
        CommandRegistration(RichText.InsertThematicBreak) { (scope, _) =>
          BlockFormatting.insertThematicBreak(scope, generator)
          CommandResult.Handled
        }
      )
    )

object RichText:

  /** Fuegt Text an der Auswahl ein. Payload ist der einzufuegende Text. */
  val InsertText: EditorCommand[String] = EditorCommand.of[String]("rich-text.insert-text")

  /** Teilt den Block an der Auswahl. Enter. */
  val InsertParagraph: EditorCommand[Unit] = EditorCommand.unit("rich-text.insert-paragraph")

  /** Entfernt ein Graphemcluster vor der Auswahl. Backspace. */
  val DeleteBackward: EditorCommand[Unit] = EditorCommand.unit("rich-text.delete-backward")

  /** Entfernt ein Graphemcluster hinter der Auswahl. Entfernen. */
  val DeleteForward: EditorCommand[Unit] = EditorCommand.unit("rich-text.delete-forward")

  /** Toggles a mark over the selection, or records it for the next keystroke at a caret (§11). */
  val ToggleMark: EditorCommand[TextMark] = EditorCommand.of[TextMark]("rich-text.toggle-mark")

  /** Makes the block at the caret a heading, or a paragraph again with `None`. */
  val SetHeading: EditorCommand[Option[HeadingLevel]] =
    EditorCommand.of[Option[HeadingLevel]]("rich-text.set-heading")

  /** Wraps the block at the caret in a quote. */
  val Quote: EditorCommand[Unit] = EditorCommand.unit("rich-text.quote")

  /** Takes the block at the caret back out of its quote. */
  val Unquote: EditorCommand[Unit] = EditorCommand.unit("rich-text.unquote")

  /** Inserts a break of this kind. §8.2 keeps soft and hard distinguishable; page and column breaks
    * came with 3.0.
    */
  val InsertBreak: EditorCommand[BreakKind] = EditorCommand.of[BreakKind]("rich-text.insert-break")

  /** Inserts a thematic break after the block at the caret. */
  val InsertThematicBreak: EditorCommand[Unit] =
    EditorCommand.unit("rich-text.insert-thematic-break")

  def apply(
      generator: NodeIdGenerator,
      boundaries: TextBoundaryService = UnicodeTextBoundaries
  ): RichText = new RichText(generator, boundaries, MarkResolver.none, BlockSplit.none)

  /** The profile with a resolver for what the levels below a run give it (docs/WORD-LEVEL-PLAN.md,
    * 5.3.1).
    */
  def apply(
      generator: NodeIdGenerator,
      boundaries: TextBoundaryService,
      marks: MarkResolver
  ): RichText = new RichText(generator, boundaries, marks, BlockSplit.none)

  /** The profile with a resolver for inherited marks and a say in what Enter opens
    * (docs/WORD-LEVEL-PLAN.md, 5.3.1 and 5.3.7): the Word profile's styles.
    */
  def apply(
      generator: NodeIdGenerator,
      boundaries: TextBoundaryService,
      marks: MarkResolver,
      split: BlockSplit
  ): RichText = new RichText(generator, boundaries, marks, split)

  /** Ein editierbares leeres Dokument: Wurzel, ein Absatz, ein leerer Textlauf.
    *
    * §8.2: "Der Kern erlaubt eine leere Root. Das Rich-Text-Profil stellt fuer eine editierbare
    * leere Flaeche einen Paragraph und eine gueltige Caretposition her." Genau diese Zeile.
    *
    * Die Normalisierungs-Transforms halten diese Form waehrend des Editierens aufrecht; hier wird
    * sie hergestellt, weil beim Anlegen noch nichts schmutzig ist und kein Transform laufen wuerde.
    */
  def emptyDocument(
      schema: Schema,
      generator: NodeIdGenerator
  ): Either[Vector[Violation], Document] =
    val rootId      = generator.next(_ => false)
    val paragraphId = generator.next(_ == rootId)
    val textId      = generator.next(id => id == rootId || id == paragraphId)

    Document.build(
      schema,
      rootId,
      Vector(
        RootNode(rootId, Vector(paragraphId)),
        ParagraphNode(paragraphId, Vector(textId)),
        TextNode(textId, "")
      )
    )

  /** Die Caretposition am Anfang des Dokuments, sofern es einen Textlauf gibt. */
  def caretAtStart(document: DocumentRead): Option[Selection] =
    // The first run of the body's own flow. A subtree scan would land inside a note
    // that stands at the very start of the text.
    Flow
      .firstRunIn(document, document.rootId)
      .map(id => RangeSelection.caret(Point.textBefore(id, 0)))

  // -----------------------------------------------------------------------------------------
  // Stories
  // -----------------------------------------------------------------------------------------

  /** A range selection has both ends in one story (docs/WORD-LEVEL-PLAN.md, 5.2.1 and F-WL1-14).
    *
    * The core cannot say so: it knows the points of a selection exist, and stories are this
    * profile's idea. The editing commands never make a range across two stories; this rule is the
    * safety net for a selection that code sets. It judges only a commit whose selection changed, so
    * a document that holds no story (every 2.x document) pays nothing but the comparison.
    */
  val SelectionInOneStory: PreCommitRule =
    PreCommitRule("rich-text.selection-in-one-story") { candidate =>
      if !candidate.selectionChanged then None
      else
        candidate.selection.collect {
          case range: RangeSelection if !Flow.inOneStory(candidate.document, range) =>
            RangeAcrossStories(range.anchor, range.focus)
        }
    }

  /** A story keeps at least one block: the rule `RootNeedsBlock` keeps for the body, for a story
    * node type that an extension contributes (F-WL1-10 of docs/WORD-LEVEL-PLAN.md).
    *
    * A transform is bound to one node type, so the extension that contributes a story type
    * registers one of these for it. The empty paragraph it inserts gets its run from
    * `BlockNeedsText`, as under the root.
    *
    * @param nodeType
    *   the story node type, for example a note or a header
    * @param generator
    *   source of the paragraph's id
    */
  final case class StoryNeedsBlock[N <: ElementNode](
      nodeType: NodeType[N],
      generator: NodeIdGenerator
  ) extends Transform[N]:
    val name: String                   = s"rich-text.story-needs-block.${nodeType.typeId.value}"
    override val phase: TransformPhase = TransformPhase.Late

    def transform(node: N, scope: TransformScope): Unit =
      if node.children.isEmpty then
        scope.insert(node.id, 0, ParagraphNode.empty(generator.nextFor(scope.document))): Unit

  // -----------------------------------------------------------------------------------------
  // Normalisierung
  // -----------------------------------------------------------------------------------------

  /** Eine leergeraeumte Wurzel bekommt wieder einen Block.
    *
    * Ohne diese Regel liesse sich ein Dokument leerloeschen und danach nicht mehr bearbeiten -- es
    * gaebe keine gueltige Caretposition mehr.
    */
  private[richtext] final case class RootNeedsBlock(generator: NodeIdGenerator)
      extends Transform[RootNode]:
    val name           = "rich-text.root-needs-block"
    val nodeType       = RootNode
    override val phase = TransformPhase.Late

    def transform(node: RootNode, scope: TransformScope): Unit =
      if node.children.isEmpty then
        scope.insert(node.id, 0, ParagraphNode.empty(generator.nextFor(scope.document))): Unit

  /** Ein leerer Block bekommt einen leeren Textlauf.
    *
    * Ein Block ohne Kinder haette nur eine Kindposition als Caretort -- editierbar ist er damit
    * nicht, denn Text schreibt man in einen Textlauf.
    */
  private[richtext] final case class BlockNeedsText(generator: NodeIdGenerator)
      extends Transform[ParagraphNode]:
    val name           = "rich-text.block-needs-text"
    val nodeType       = ParagraphNode
    override val phase = TransformPhase.Late

    def transform(node: ParagraphNode, scope: TransformScope): Unit =
      if node.children.isEmpty then
        scope.insert(node.id, 0, TextNode(generator.nextFor(scope.document), "")): Unit

  /** Entfernt leere Textlaeufe neben nicht leeren.
    *
    * Beim Zusammenfuehren zweier Bloecke bleibt regelmaessig ein leer gewordener Lauf uebrig. Er
    * ist unsichtbar, aber er verschiebt Kindpositionen und erschwert jeden spaeteren Vergleich.
    *
    * Zwei Einschraenkungen, beide notwendig:
    *
    *   - Nur wenn der Block noch einen '''nicht leeren''' Lauf hat. Sonst wuerde diese Regel mit
    *     [[BlockNeedsText]] in eine Endlosschleife laufen, die das Arbeitsbudget erst nach 32
    *     Runden abbricht.
    *   - Nicht der Lauf, auf den die Auswahl zeigt. Ein aufgeraeumter Baum ist keinen verlorenen
    *     Cursor wert.
    *
    * Not in a document restored whole (undo, redo, a value set from outside): it was published as
    * it is, with a run kept for the caret that stood in it then. Dropping that run under another
    * selection made undo an edit of its own, which History keeps as a new step, so that undoing
    * never ended (WL8, F-WL8-1).
    *
    * The runs on both sides of a dropped one grow together where they mean the same: the run
    * normalization hangs on runs that changed, and neither did. The seam left would be closed only
    * when an undo restored the state -- a document History never recorded, so that undo again never
    * ended (WL8, F-WL8-2).
    */
  private[richtext] object DropRedundantEmptyText extends Transform[ParagraphNode]:
    val name           = "rich-text.drop-redundant-empty-text"
    val nodeType       = ParagraphNode
    override val phase = TransformPhase.Late

    def transform(node: ParagraphNode, scope: TransformScope): Unit =
      val document = scope.document
      val texts = node.children.flatMap(id => document.node(id).collect { case t: TextNode => t })

      if texts.exists(_.text.nonEmpty) && !scope.changes.documentReplaced then
        val selected = scope.selection.collect { case range: RangeSelection => range.focus.owner }
        val dropped  = texts.filter(text => text.text.isEmpty && !selected.contains(text.id))
        dropped.foreach(text => scope.remove(text.id): Unit)
        if dropped.nonEmpty && !scope.meta.tags.contains(TransactionMeta.CompositionTag) then
          closeSeams(scope, node.id)

    /** Merges the neighbouring runs of `block` that carry the same marks. */
    private def closeSeams(scope: TransformScope, block: NodeId): Unit =
      var index = 0
      var going = true
      while going && index + 1 < scope.document.childrenOf(block).length do
        val children = scope.document.childrenOf(block)
        if TextRunNormalization.mergeable(scope.document, children(index), children(index + 1))
        then going = scope.mergeText(children(index), children(index + 1)).isRight
        else index += 1
