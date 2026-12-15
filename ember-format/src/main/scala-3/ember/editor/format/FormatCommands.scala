package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*

/** A new paragraph style made from the formatting at the selection. */
final case class NewStyle(styleId: StyleId, name: String)

/** What "copy formatting" holds until it is pasted: the marks of the text and the block's own
  * formatting with the style its heading level implies.
  */
final case class CapturedFormat(marks: MarkSet, block: FormatSet)

/** The format painter's state: what was copied, if anything (docs/WORD-LEVEL-PLAN.md, 5.3.7). */
object FormatPainter extends StateField[Option[CapturedFormat]]:
  val name: String                    = "ember.format.painter"
  val initial: Option[CapturedFormat] = None

/** The commands of the Word profile's formatting (docs/WORD-LEVEL-PLAN.md, 5.3.7).
  *
  * Bold, italic and the other marks without a value go through the rich-text profile's
  * `ToggleMark`, which reads the styles through [[FormatMarkResolver]]; Enter's following style
  * through [[FollowingStyle]]. These are the rest: marks with a value, block properties, styles,
  * clearing and the format painter.
  */
object FormatCommands:

  /** Puts a mark with a value (a font, a size, a colour) on the selection, or on the next keystroke
    * at a caret. It replaces the value of its kind and an "off" of it.
    */
  val SetMark: EditorCommand[TextMark] = EditorCommand.of[TextMark]("format.set-mark")

  /** Takes a mark and its "off" off the selection: the text shows what its styles give. */
  val ClearMark: EditorCommand[MarkId] = EditorCommand.of[MarkId]("format.clear-mark")

  /** Puts a block property on every text block of the selection. */
  val SetBlockFormat: EditorCommand[FormatProperty] =
    EditorCommand.of[FormatProperty]("format.set-block-format")

  /** Takes a block property off every text block of the selection. */
  val ClearBlockFormat: EditorCommand[PropertyId] =
    EditorCommand.of[PropertyId]("format.clear-block-format")

  /** Applies a style: a paragraph style to the blocks of the selection, a character style to its
    * text. A paragraph style with a character twin puts the twin on a stretch inside one paragraph,
    * as Word does.
    */
  val ApplyStyle: EditorCommand[StyleId] = EditorCommand.of[StyleId]("format.apply-style")

  /** Replaces the style of the same key, or adds it to the sheet. */
  val ModifyStyle: EditorCommand[StyleNode] = EditorCommand.of[StyleNode]("format.modify-style")

  /** Makes a paragraph style from the block at the selection: based on its style, with its direct
    * formatting and the marks all its text shares. The block takes the new style and loses what the
    * style now says.
    */
  val CreateStyleFromSelection: EditorCommand[NewStyle] =
    EditorCommand.of[NewStyle]("format.create-style-from-selection")

  /** Takes the direct formatting off the selection: the text keeps its annotations, the blocks
    * their numbering, and every block becomes a paragraph of the default style.
    */
  val ClearDirectFormatting: EditorCommand[Unit] =
    EditorCommand.unit("format.clear-direct-formatting")

  /** Copies the formatting at the selection into the format painter. */
  val CopyFormat: EditorCommand[Unit] = EditorCommand.unit("format.copy-format")

  /** Puts the copied formatting on the selection, once. */
  val PasteFormat: EditorCommand[Unit] = EditorCommand.unit("format.paste-format")

  // -----------------------------------------------------------------------------------------
  // Marks
  // -----------------------------------------------------------------------------------------

  private def typesOf(document: DocumentRead): MarkTypes =
    document.schema.markTypes.orElse(FormatMarks.types)

  private def isAnnotation(types: MarkTypes, mark: TextMark): Boolean =
    types.kindOf(MarkOff.targetOf(mark.markId).getOrElse(mark.markId)) == MarkKind.Annotation

  /** Rewrites the marks of the selection's text, or the typing marks at a caret. */
  def rewriteMarks(
      scope: TransformScope,
      generator: NodeIdGenerator,
      rewrite: MarkSet => MarkSet
  ): Either[UpdateError, Unit] =
    scope.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        val current =
          TypingMarks.marksFor(scope.field(TypingMarks), scope.document, Some(range.focus))
        val next = rewrite(current)
        if next != current then
          scope.setField(TypingMarks, TypingMarksValue.Explicit(next, range.focus))
        Right(())
      case Some(range: RangeSelection) =>
        RangeFormatting.applyToRange(scope, generator, range, rewrite)
      case _ => Right(())

  def setMark(
      scope: TransformScope,
      generator: NodeIdGenerator,
      mark: TextMark
  ): Either[UpdateError, Unit] =
    val types = typesOf(scope.document)
    rewriteMarks(scope, generator, marks => types.put(marks - MarkOff.idOf(mark.markId), mark))

  def clearMark(
      scope: TransformScope,
      generator: NodeIdGenerator,
      mark: MarkId
  ): Either[UpdateError, Unit] =
    rewriteMarks(scope, generator, marks => marks - mark - MarkOff.idOf(mark))

  // -----------------------------------------------------------------------------------------
  // Blocks
  // -----------------------------------------------------------------------------------------

  /** A text block: what the block commands rewrite. */
  type TextBlock = ParagraphNode | HeadingNode

  /** Replaces every text block of the selection with what `rewrite` makes of it. */
  def rewriteBlocks(
      scope: TransformScope,
      rewrite: TextBlock => EditorNode
  ): Either[UpdateError, Unit] =
    TextBlocks
      .blocksIn(scope.document, scope.selection)
      .foldLeft[Either[UpdateError, Unit]](
        Right(())
      ) { (result, block) =>
        result.flatMap { _ =>
          scope.document.node(block) match
            case Some(paragraph: ParagraphNode) => replaced(scope, paragraph, rewrite(paragraph))
            case Some(heading: HeadingNode)     => replaced(scope, heading, rewrite(heading))
            case _                              => Right(())
        }
      }

  private def replaced(
      scope: TransformScope,
      node: EditorNode,
      next: EditorNode
  ): Either[UpdateError, Unit] =
    if next == node then Right(()) else scope.replace(node.id, next)

  private def formatOf(block: TextBlock): FormatSet = block match
    case paragraph: ParagraphNode => paragraph.format
    case heading: HeadingNode     => heading.format

  private def withFormat(block: TextBlock, format: FormatSet): EditorNode = block match
    case paragraph: ParagraphNode => paragraph.copy(format = format)
    case heading: HeadingNode     => heading.copy(format = format)

  private def numberingOf(format: FormatSet): FormatSet =
    format.get(Numbering).fold(FormatSet.empty)(FormatSet.of(_))

  def setBlockFormat(scope: TransformScope, property: FormatProperty): Either[UpdateError, Unit] =
    rewriteBlocks(scope, block => withFormat(block, formatOf(block) + property))

  def clearBlockFormat(scope: TransformScope, property: PropertyId): Either[UpdateError, Unit] =
    rewriteBlocks(scope, block => withFormat(block, formatOf(block) - property))

  // -----------------------------------------------------------------------------------------
  // Styles
  // -----------------------------------------------------------------------------------------

  def applyStyle(
      scope: TransformScope,
      generator: NodeIdGenerator,
      style: StyleId
  ): Either[UpdateError, Unit] =
    val document = scope.document
    val sheet    = StyleSheet.of(document)
    sheet.style(style) match
      case Some(found) if found.kind == StyleKind.Paragraph =>
        stretchInOneBlock(document, scope.selection).zip(twinOf(found, sheet)) match
          case Some((block, twin)) =>
            // F-WL5-6: never the character half on text of a paragraph with the paragraph half.
            val has = document.node(block).flatMap(ParagraphStyles.of(_, sheet)).contains(style)
            if has then Right(()) else applyCharacterStyle(scope, generator, twin, sheet)
          case None => applyParagraphStyle(scope, style, sheet)
      case Some(found) if found.kind == StyleKind.Character =>
        applyCharacterStyle(scope, generator, found, sheet)
      case _ => Right(())

  private def twinOf(style: StyleNode, sheet: StyleSheet): Option[StyleNode] =
    style.linked.flatMap(sheet.style).filter(_.kind == StyleKind.Character)

  /** The block a range lies in where it takes some of one block's text and not all of it. */
  private def stretchInOneBlock(
      document: DocumentRead,
      selection: Option[Selection]
  ): Option[NodeId] =
    selection match
      case Some(range: RangeSelection) if !range.isCollapsed =>
        TextBlocks.blocksIn(document, selection) match
          case Vector(block) =>
            val (start, end) = range.ordered(document)
            val whole        =
              (for
                first <- Flow.firstRunIn(document, block)
                last  <- Flow.lastRunIn(document, block)
                size  <- document.node(last).collect { case run: TextNode => run.text.length }
              yield document.comparePoints(start, Point.textBefore(first, 0)) <= 0 &&
                document.comparePoints(end, Point.textBefore(last, size)) >= 0).getOrElse(true)
            Option.when(!whole)(block)
          case _ => None
      case _ => None

  private def applyParagraphStyle(
      scope: TransformScope,
      style: StyleId,
      sheet: StyleSheet
  ): Either[UpdateError, Unit] =
    rewriteBlocks(
      scope,
      block => ParagraphStyles.block(block.id, block.children, formatOf(block), Some(style), sheet)
    )

  private def applyCharacterStyle(
      scope: TransformScope,
      generator: NodeIdGenerator,
      style: StyleNode,
      sheet: StyleSheet
  ): Either[UpdateError, Unit] =
    val isDefault = sheet.default(StyleKind.Character).exists(_.styleId == style.styleId)
    val types     = typesOf(scope.document)
    rewriteMarks(
      scope,
      generator,
      marks =>
        if isDefault then marks - CharacterStyle.markId
        else types.put(marks, CharacterStyle(style.styleId))
    )

  /** Replaces the style of the same key, or adds it at the end of the sheet; a document with a head
    * and no sheet gets one. A document without a head cannot hold styles and stays as it is.
    */
  def modifyStyle(scope: TransformScope, style: StyleNode): Either[UpdateError, Unit] =
    val document = scope.document
    val node     = style.copy(id = StyleNode.nodeIdOf(style.styleId))
    document.headId match
      case None       => Right(())
      case Some(head) =>
        StyleSheet.nodeOf(document) match
          case Some(sheet) =>
            document.node(node.id) match
              case Some(existing) => replaced(scope, existing, node)
              case None           => scope.insert(sheet.id, sheet.children.size, node)
          case None =>
            scope.insert(
              head,
              document.childrenOf(head).size,
              StyleSheetNode(StyleSheetNode.fixedId, Vector(node.id)),
              Vector(node)
            )

  def createStyleFromSelection(
      scope: TransformScope,
      created: NewStyle
  ): Either[UpdateError, Unit] =
    val document = scope.document
    val sheet    = StyleSheet.of(document)
    val block    = TextBlocks.blocksIn(document, scope.selection).headOption
    (block.flatMap(document.node), document.headId) match
      case (Some(node: (ParagraphNode | HeadingNode)), Some(_))
          if !sheet.contains(created.styleId) =>
        val types = typesOf(document)
        val own   = formatOf(node)
        val runs  = Flow
          .runs(document, node.id)
          .flatMap(document.node)
          .collect { case run: TextNode => run }
          .toVector
        val shared = runs
          .map(_.marks)
          .reduceOption((left, right) =>
            MarkSet.from(left.marks.filter(mark => right.get(mark.markId).contains(mark)))
          )
          .getOrElse(MarkSet.empty)
        val marks = MarkSet.from(shared.marks.filter { mark =>
          mark.markId != CharacterStyle.markId && !isAnnotation(types, mark)
        })
        val style = StyleNode.of(
          created.styleId,
          StyleKind.Paragraph,
          name = created.name,
          basedOn = ParagraphStyles.of(node, sheet),
          next = Some(created.styleId),
          format = StyleFormat(own - ParagraphStyle.propertyId - Numbering.propertyId, marks),
          gallery = true
        )
        for
          _ <- modifyStyle(scope, style)
          _ <- runs.foldLeft[Either[UpdateError, Unit]](Right(())) { (result, run) =>
            result.flatMap { _ =>
              val left = marks.markIds.foldLeft(run.marks)(_ - _)
              if left == run.marks then Right(())
              else scope.replace(run.id, run.copy(marks = left))
            }
          }
          _ <- replaced(
            scope,
            node,
            ParagraphStyles.block(
              node.id,
              node.children,
              numberingOf(own),
              Some(created.styleId),
              StyleSheet.of(scope.document)
            )
          )
        yield ()
      case _ => Right(())

  // -----------------------------------------------------------------------------------------
  // Clearing and the painter
  // -----------------------------------------------------------------------------------------

  def clearDirectFormatting(
      scope: TransformScope,
      generator: NodeIdGenerator
  ): Either[UpdateError, Unit] =
    val types = typesOf(scope.document)
    val sheet = StyleSheet.of(scope.document)
    for
      _ <- rewriteMarks(
        scope,
        generator,
        marks => MarkSet.from(marks.marks.filter(isAnnotation(types, _)))
      )
      _ <- rewriteBlocks(
        scope,
        block =>
          ParagraphStyles.block(
            block.id,
            block.children,
            numberingOf(formatOf(block)),
            None,
            sheet
          )
      )
    yield ()

  def copyFormat(scope: TransformScope): Either[UpdateError, Unit] =
    val document = scope.document
    val types    = typesOf(document)
    val sheet    = StyleSheet.of(document)
    val marks    = scope.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        TypingMarks.marksFor(scope.field(TypingMarks), document, Some(range.focus))
      case Some(range: RangeSelection) =>
        RangeFormatting.runsIn(document, range).headOption.fold(MarkSet.empty)(_.marks)
      case _ => MarkSet.empty
    val block = TextBlocks
      .blocksIn(document, scope.selection)
      .headOption
      .flatMap(document.node)
      .collect { case node: (ParagraphNode | HeadingNode) =>
        val own = formatOf(node)
        ParagraphStyles.namedBy(node, sheet).fold(own)(own + ParagraphStyle(_))
      }
      .getOrElse(FormatSet.empty)
    val text = MarkSet.from(marks.marks.filterNot(isAnnotation(types, _)))
    scope.setField(FormatPainter, Some(CapturedFormat(text, block)))
    Right(())

  def pasteFormat(scope: TransformScope, generator: NodeIdGenerator): Either[UpdateError, Unit] =
    scope.field(FormatPainter) match
      case None           => Right(())
      case Some(captured) =>
        val types = typesOf(scope.document)
        val sheet = StyleSheet.of(scope.document)
        val style = captured.block.get(ParagraphStyle).map(_.style)
        val rest  = captured.block - ParagraphStyle.propertyId - Numbering.propertyId
        scope.setField(FormatPainter, None)
        for
          _ <- rewriteMarks(
            scope,
            generator,
            marks => MarkSet.from(marks.marks.filter(isAnnotation(types, _))).union(captured.marks)
          )
          _ <- rewriteBlocks(
            scope,
            block =>
              val numbering = numberingOf(formatOf(block))
              ParagraphStyles
                .block(block.id, block.children, rest.overlaid(numbering), style, sheet)
          )
        yield ()

  /** The registrations of these commands. */
  def registrations(generator: NodeIdGenerator): Vector[CommandRegistration[?]] =
    def handled(result: Either[UpdateError, Unit]): CommandResult =
      result: Unit
      CommandResult.Handled
    Vector(
      CommandRegistration(SetMark)((scope, mark) => handled(setMark(scope, generator, mark))),
      CommandRegistration(ClearMark)((scope, mark) => handled(clearMark(scope, generator, mark))),
      CommandRegistration(SetBlockFormat)((scope, property) =>
        handled(setBlockFormat(scope, property))
      ),
      CommandRegistration(ClearBlockFormat)((scope, property) =>
        handled(clearBlockFormat(scope, property))
      ),
      CommandRegistration(ApplyStyle)((scope, style) =>
        handled(applyStyle(scope, generator, style))
      ),
      CommandRegistration(ModifyStyle)((scope, style) => handled(modifyStyle(scope, style))),
      CommandRegistration(CreateStyleFromSelection)((scope, created) =>
        handled(createStyleFromSelection(scope, created))
      ),
      CommandRegistration(ClearDirectFormatting)((scope, _) =>
        handled(clearDirectFormatting(scope, generator))
      ),
      CommandRegistration(CopyFormat)((scope, _) => handled(copyFormat(scope))),
      CommandRegistration(PasteFormat)((scope, _) => handled(pasteFormat(scope, generator)))
    )
