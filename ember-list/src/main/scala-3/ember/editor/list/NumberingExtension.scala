package ember.editor.list

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.{HeadingNode, ParagraphNode}

/** The commands of numbering (docs/WORD-LEVEL-PLAN.md, 5.4 and 5.12). Values, not names. */
object NumberingCommands:

  /** The toolbar's bullets, numbers and multilevel list: numbers the selected blocks as a list of
    * this definition. In a list of that definition it takes the caret's item out of the list; in a
    * list of another, it gives that list this definition.
    */
  val ApplyList: EditorCommand[NumberingId] = EditorCommand.of[NumberingId]("numbering.apply-list")

  /** Numbers the heading styles by the levels of a definition, or stops numbering them. */
  val NumberHeadings: EditorCommand[Option[NumberingId]] =
    EditorCommand.of[Option[NumberingId]]("numbering.number-headings")

  /** Starts the numbering at the caret again at this value: the caret's list, or the numbered
    * paragraph at the caret.
    */
  val RestartNumbering: EditorCommand[Int] = EditorCommand.of[Int]("numbering.restart")

  /** Goes on counting where the last list or paragraph of the definition stopped. */
  val ContinueNumbering: EditorCommand[Unit] = EditorCommand.unit("numbering.continue")

  /** Moves the numbered paragraphs of the selection that are no list items a level down (`+1`) or
    * up (`-1`).
    */
  val ChangeLevel: EditorCommand[Int] = EditorCommand.of[Int]("numbering.change-level")

/** What the numbering commands do. */
object NumberingEditing:

  /** The look a list of a definition has where nothing reads the definition: bullets unordered. */
  def kindOf(document: DocumentRead, definition: NumberingId): ListKind =
    NumberingCatalog
      .of(document)
      .definition(definition)
      .flatMap(_.level(0))
      .filter(_.format == NumberFormat.Bullet)
      .fold(ListKind.Ordered)(_ => ListKind.Unordered)

  def applyList(
      scope: TransformScope,
      generator: NodeIdGenerator,
      definition: NumberingId
  ): Either[UpdateError, Unit] =
    val document = scope.document
    Lists.contextAt(scope) match
      case Some(context) =>
        if ListNumberings.definitionOf(document, context.list)._1.contains(definition) then
          ListEditing.toggle(scope, generator, context.kind)
        else
          document.node(context.list).collect { case list: ListNode => list } match
            case Some(list) =>
              scope.replace(
                list.id,
                list.copy(
                  kind = kindOf(document, definition),
                  format = list.format + ListNumbering(definition)
                )
              )
            case None => Right(())
      case None => wrap(scope, generator, definition)

  // The selected text blocks that stand side by side with the first of them, each in an item of
  // one new list, or of the list right before them where that one has this definition and starts
  // again, as Word goes on with a list the paragraph after it joins (D-WL152).
  private def wrap(
      scope: TransformScope,
      generator: NodeIdGenerator,
      definition: NumberingId
  ): Either[UpdateError, Unit] =
    val document = scope.document
    val selected = TextBlocks.blocksIn(document, scope.selection)
    (for
      first  <- selected.headOption
      parent <- document.parentOf(first)
      index  <- document.indexOfChild(first)
    yield (parent, index)) match
      case None                  => Right(())
      case Some((parent, index)) =>
        val chosen = document.childrenOf(parent).drop(index).takeWhile(selected.contains)
        val kind   = kindOf(document, definition)
        val format = FormatSet.of(ListNumbering(definition))
        val before = document
          .childrenOf(parent)
          .lift(index - 1)
          .flatMap(document.node)
          .collect { case list: ListNode if list.kind == kind && list.format == format => list }
        val (listId, offset, items, begun) = before match
          case Some(list) =>
            val items = generator.nextBatch(chosen.length, document.contains)
            (list.id, list.children.length, items, Right(()): Either[UpdateError, Unit])
          case None =>
            val ids  = generator.nextBatch(1 + chosen.length, document.contains)
            val list = ListNode(ids.head, Vector.empty, kind, format = format)
            (list.id, 0, ids.tail, scope.insert(parent, index, list))
        chosen.zip(items).zipWithIndex.foldLeft(begun) { case (done, ((block, item), at)) =>
          for
            _ <- done
            _ <- scope.insert(listId, offset + at, ListItemNode.empty(item))
            _ <- scope.move(block, item, 0)
          yield ()
        }

  def numberHeadings(
      scope: TransformScope,
      definition: Option[NumberingId]
  ): Either[UpdateError, Unit] =
    val document = scope.document
    val sheet    = StyleSheet.of(document)
    val found    = definition.flatMap(NumberingCatalog.of(document).definition)
    val wanted: Map[StyleId, Numbering] = found.fold(Map.empty) { numbering =>
      numbering.levels.zipWithIndex.flatMap { (level, index) =>
        level.linkedStyle
          .orElse(Option.when(index < 6)(DefaultTemplate.heading(index + 1)))
          .map(_ -> Numbering.Numbered(numbering.definition, index))
      }.toMap
    }
    val headings = (1 to 6).map(DefaultTemplate.heading).toSet ++ wanted.keySet
    sheet.styles
      .filter(style => style.kind == StyleKind.Paragraph && headings(style.styleId))
      .foldLeft[Either[UpdateError, Unit]](Right(())) { (done, style) =>
        val block = wanted.get(style.styleId) match
          case Some(numbering) => style.format.block + numbering
          case None            => style.format.block - Numbering.propertyId
        if block == style.format.block then done
        else
          done.flatMap(_ =>
            scope.replace(style.id, style.copy(format = style.format.copy(block = block)))
          )
      }

  private def numberedBlocks(scope: TransformScope): Vector[(FormattedNode, Numbering.Numbered)] =
    val document = scope.document
    val sheet    = StyleSheet.of(document)
    TextBlocks
      .blocksIn(document, scope.selection)
      .flatMap(document.node)
      .collect { case block: FormattedNode => block }
      .filterNot(block =>
        document.parentOf(block.id).flatMap(document.node).exists(_.isInstanceOf[ListItemNode])
      )
      .flatMap(block =>
        ParagraphNumbering.of(block, sheet).collect { case numbered: Numbering.Numbered =>
          block -> numbered
        }
      )

  def restart(scope: TransformScope, start: Int): Either[UpdateError, Unit] =
    val document = scope.document
    Lists.contextAt(scope) match
      case Some(context) =>
        document.node(context.list).collect { case list: ListNode => list } match
          case Some(list) =>
            val own = list.format.get(ListNumbering).map(_.copy(continues = false))
            scope.replace(
              list.id,
              list.copy(
                start = math.max(1, start),
                format = own.fold(list.format)(list.format + _)
              )
            )
          case None => Right(())
      case None =>
        numberedBlocks(scope).headOption match
          case Some((block, _)) =>
            scope.replace(block.id, block.withFormat(block.format + NumberingRestart(start)))
          case None => Right(())

  def continueNumbering(scope: TransformScope): Either[UpdateError, Unit] =
    val document = scope.document
    Lists.contextAt(scope) match
      case Some(context) =>
        document.node(context.list).collect { case list: ListNode => list } match
          case Some(list) =>
            ListNumberings.definitionOf(document, list.id)._1 match
              case Some(definition) =>
                scope.replace(
                  list.id,
                  list.copy(format = list.format + ListNumbering(definition, continues = true))
                )
              case None => Right(())
          case None => Right(())
      case None =>
        numberedBlocks(scope).headOption match
          case Some((block, _)) if block.format.contains(NumberingRestart.propertyId) =>
            scope.replace(
              block.id,
              block.withFormat(block.format - NumberingRestart.propertyId)
            )
          case _ => Right(())

  def changeLevel(scope: TransformScope, delta: Int): Either[UpdateError, Unit] =
    numberedBlocks(scope).foldLeft[Either[UpdateError, Unit]](Right(())) {
      case (done, (block, Numbering.Numbered(definition, level))) =>
        val next = math.max(0, math.min(8, level + delta))
        if next == level then done
        else
          done.flatMap(_ =>
            scope.replace(
              block.id,
              block.withFormat(block.format + Numbering.Numbered(definition, next))
            )
          )
    }

/** Numbering as an extension (docs/WORD-LEVEL-PLAN.md, 5.4): the [[NumberingIndex]], the property
  * through which a list names its definition, the rule that a list's blocks carry no numbering of
  * their own, and the commands of [[NumberingCommands]].
  *
  * It needs lists and the head of [[FormatExtension]], where the definitions are. The content
  * profile does not install it: its lists keep their [[ListKind]] as their look, and nothing of
  * this links into its bundle.
  */
final class NumberingExtension private (generator: NodeIdGenerator) extends Extension:

  val id: ExtensionId = NumberingExtension.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.list"), FormatExtension.id)

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      fields = Vector(NumberingIndex),
      properties = Vector(ListNumbering),
      transforms = NumberingExtension.transforms,
      commands = Vector(
        CommandRegistration(NumberingCommands.ApplyList) { (scope, definition) =>
          NumberingEditing.applyList(scope, generator, definition): Unit
          CommandResult.Handled
        },
        CommandRegistration(NumberingCommands.NumberHeadings) { (scope, definition) =>
          NumberingEditing.numberHeadings(scope, definition): Unit
          CommandResult.Handled
        },
        CommandRegistration(NumberingCommands.RestartNumbering) { (scope, start) =>
          NumberingEditing.restart(scope, start): Unit
          CommandResult.Handled
        },
        CommandRegistration(NumberingCommands.ContinueNumbering) { (scope, _) =>
          NumberingEditing.continueNumbering(scope): Unit
          CommandResult.Handled
        },
        CommandRegistration(NumberingCommands.ChangeLevel) { (scope, delta) =>
          NumberingEditing.changeLevel(scope, delta): Unit
          CommandResult.Handled
        }
      )
    )

object NumberingExtension:

  val id: ExtensionId = ExtensionId("ember.list.numbering")

  def apply(generator: NodeIdGenerator): NumberingExtension = new NumberingExtension(generator)

  // A block directly in a list item loses a numbering of its own.
  private def unnumber(block: EditorNode, scope: TransformScope): Unit = block match
    case formatted: FormattedNode
        if TextBlocks.isTextBlock(formatted) && (formatted.format.contains(Numbering.propertyId) ||
          formatted.format.contains(NumberingRestart.propertyId)) &&
          scope.document.parentOf(formatted.id).flatMap(scope.document.node).exists {
            case _: ListItemNode => true
            case _               => false
          } =>
      scope.replace(
        formatted.id,
        formatted.withFormat(formatted.format - Numbering.propertyId - NumberingRestart.propertyId)
      ): Unit
    case _ => ()

  private def blockRule[N <: EditorNode](kind: NodeType[N]): Transform[N] = new Transform[N]:
    val name     = s"numbering.list-blocks-are-unnumbered.${kind.typeId.value}"
    val nodeType = kind

    def transform(node: N, scope: TransformScope): Unit = unnumber(node, scope)

  /** A block directly in a list item is numbered by its list (5.4: one way to number a paragraph):
    * a numbering of its own, which a paste, a move or a format command brings, is dropped rather
    * than refused. Asked of an item whose blocks changed and of a block whose format did.
    */
  val transforms: Vector[Transform[?]] =
    Vector(itemRule, blockRule(ParagraphNode), blockRule(HeadingNode))

  private def itemRule: Transform[ListItemNode] = new Transform[ListItemNode]:
    val name     = "numbering.list-blocks-are-unnumbered"
    val nodeType = ListItemNode

    def transform(node: ListItemNode, scope: TransformScope): Unit =
      node.children.flatMap(scope.document.node).foreach(unnumber(_, scope))
