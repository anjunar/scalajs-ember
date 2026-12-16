package ember.editor.section

import ember.editor.core.*
import ember.editor.format.FollowingStyle
import ember.editor.richtext.{Flow, TextEditing}

/** Which sections a change of the page setup applies to, as Word's Page Setup dialog asks. */
enum SectionScope:

  /** The sections the selection touches. */
  case Selected

  /** Every section of the document. */
  case Whole

/** A change of the page setup: properties to set and properties to take back to the section
  * before's; `each` gives properties to set from a section's own setup as it is, as when only the
  * top margin of sections with different margins changes.
  */
final case class PageSetupChange(
    set: FormatSet = FormatSet.empty,
    clear: Set[PropertyId] = Set.empty,
    scope: SectionScope = SectionScope.Selected,
    each: PageSetup => FormatSet = _ => FormatSet.empty
)

/** The commands of sections and pages (docs/WORD-LEVEL-PLAN.md, 5.2.3). Page and column breaks are
  * the rich text's: `RichText.InsertBreak` with `BreakKind.Page` or `BreakKind.Column`.
  */
object SectionCommands:

  /** Ends the section at the caret and begins a new one of this kind: the caret's block is split as
    * Enter splits it, and the marker goes between the halves. Only at the body's level, as in Word:
    * in a table, a list, a quote or a story the command does nothing.
    */
  val InsertSectionBreak: EditorCommand[SectionStart] =
    EditorCommand.of[SectionStart]("section.insert-break")

  /** Changes the page setup of the selected sections or of all. */
  val ChangePageSetup: EditorCommand[PageSetupChange] =
    EditorCommand.of[PageSetupChange]("section.change-page-setup")

  /** Says how the selected sections begin; the first section begins the document and is left as it
    * is.
    */
  val SetSectionStart: EditorCommand[SectionStart] =
    EditorCommand.of[SectionStart]("section.set-start")

  /** Removes a section break: its section joins the one before. */
  val RemoveSectionBreak: EditorCommand[NodeId] =
    EditorCommand.of[NodeId]("section.remove-break")

private[section] object SectionEditing:

  private def handled(result: Either[UpdateError, Unit]): CommandResult =
    result: Unit
    CommandResult.Handled

  private def caret(scope: TransformScope): Option[Point] =
    scope.selection.collect { case range: RangeSelection if range.isCollapsed => range.focus }

  /** The run and offset a caret stands at, where it stands in text. */
  private def runAt(document: DocumentRead, point: Point): Option[(TextNode, Int)] = point match
    case Point.Text(node, offset, _) =>
      document.node(node).collect { case text: TextNode =>
        (text, math.min(offset, text.text.length))
      }
    case _ => None

  def insertBreak(
      scope: TransformScope,
      generator: NodeIdGenerator,
      start: SectionStart
  ): CommandResult =
    caret(scope).orElse(rangeFocus(scope)).flatMap(point => topBlock(scope.document, point)) match
      case None => CommandResult.Pass
      // At the start of a block there is nothing to split: the break goes before it, and no empty
      // paragraph is left behind, as in Word, whose break is the paragraph mark before.
      case Some(block) if atStart(scope.document, block, caret(scope)) =>
        handled(
          scope.document
            .indexOfChild(block)
            .toRight(UpdateError.Rejected(SectionError("The block is not in the body.")))
            .flatMap(index =>
              scope.insert(
                scope.document.rootId,
                index,
                SectionNode.of(generator.nextFor(scope.document), start)
              )
            )
        )
      case Some(_) =>
        handled(
          for
            _ <- TextEditing.insertParagraph(scope, generator, FollowingStyle)
            // The caret stands in the second half now; the marker goes before it.
            index <- rangeFocus(scope)
              .flatMap(point => topBlock(scope.document, point))
              .flatMap(scope.document.indexOfChild)
              .toRight(
                UpdateError.Rejected(SectionError("The split left no block behind the caret."))
              )
            _ <- scope.insert(
              scope.document.rootId,
              index,
              SectionNode.of(generator.nextFor(scope.document), start)
            )
          yield ()
        )

  private def atStart(document: DocumentRead, block: NodeId, point: Option[Point]): Boolean =
    val found = for
      at            <- point
      (run, offset) <- runAt(document, at)
      first         <- Flow.firstRunIn(document, block)
    yield first == run.id && offset == 0
    found.contains(true)

  private def rangeFocus(scope: TransformScope): Option[Point] =
    scope.selection.collect { case range: RangeSelection => range.focus }

  /** The root's child a point lies in, if it is a block of the body's own level. */
  private def topBlock(document: DocumentRead, point: Point): Option[NodeId] =
    val node = point match
      case Point.Text(node, _, _)       => document.parentOf(node)
      case Point.Children(parent, _, _) => Some(parent)
    node.filter(id => document.parentOf(id).contains(document.rootId))

  def changePageSetup(scope: TransformScope, change: PageSetupChange): CommandResult =
    val document = scope.document
    val targets  = change.scope match
      case SectionScope.Whole    => Sections.of(document)
      case SectionScope.Selected => Sections.touchedBy(document, scope.selection)
    // A break's kind is a marker's own, never the first section's.
    def own(format: FormatSet): Vector[FormatProperty] =
      format.properties.filterNot(_.propertyId == SectionBreak.propertyId)
    def changed(section: Section)(format: FormatSet): FormatSet =
      (own(change.set) ++ own(change.each(section.setup)))
        .foldLeft(change.clear.foldLeft(format)(_ - _))(_ + _)
    // A section after a changed one that is not changed itself keeps what it showed: where it took a
    // property from the section before, it now holds it (F-WL5S-1).
    val touched = change.clear ++ own(change.set).map(_.propertyId) ++
      targets.flatMap(section => own(change.each(section.setup)).map(_.propertyId))
    val all    = Sections.of(document)
    val chosen = targets.map(_.index).toSet
    val pinned = all.filter(section =>
      !chosen(section.index) && section.index > 0 && chosen(section.index - 1)
    )
    def pin(section: Section)(format: FormatSet): FormatSet =
      section.setup.properties.properties
        .filter(property => touched(property.propertyId) && !format.contains(property.propertyId))
        .foldLeft(format)(_ + _)
    val steps = pinned.map(section => (section, pin(section))) ++
      targets.map(section => (section, changed(section)))
    handled(steps.foldLeft[Either[UpdateError, Unit]](Right(())) { case (carry, (section, edit)) =>
      carry.flatMap(_ => setupOf(scope, section, edit))
    })

  def setStart(scope: TransformScope, start: SectionStart): CommandResult =
    val markers = Sections
      .touchedBy(scope.document, scope.selection)
      .flatMap(_.node)
      .flatMap(scope.document.node)
      .collect { case marker: SectionNode =>
        marker
      }
    handled(markers.foldLeft[Either[UpdateError, Unit]](Right(())) { (carry, marker) =>
      carry.flatMap(_ =>
        scope.replace(marker.id, marker.copy(setup = marker.setup + SectionBreak(start)))
      )
    })

  def remove(scope: TransformScope, marker: NodeId): CommandResult =
    scope.document.node(marker) match
      case Some(_: SectionNode) => handled(scope.remove(marker))
      case _                    => CommandResult.Pass

  /** Backspace at the start of a section's first block takes its break away, and Delete at the end
    * of the block before a break: the break is one unit, as in Word, and the text around it stays
    * where it is.
    */
  def deleteAround(scope: TransformScope, backward: Boolean): CommandResult =
    val document = scope.document
    val marker   = for
      point         <- caret(scope)
      (run, offset) <- runAt(document, point)
      top           <- Sections.topOf(document, run.id)
      edge <- if backward then Flow.firstRunIn(document, top) else Flow.lastRunIn(document, top)
      if edge == run.id && offset == (if backward then 0 else run.text.length)
      index   <- document.indexOfChild(top)
      sibling <- document
        .childrenOf(document.rootId)
        .lift(if backward then index - 1 else index + 1)
      node <- document.node(sibling).collect { case section: SectionNode => section }
    yield node.id
    marker.fold(CommandResult.Pass)(remove(scope, _))

  /** Sets the setup of a section's node, making the head's first section when there is none. */
  private def setupOf(
      scope: TransformScope,
      section: Section,
      changed: FormatSet => FormatSet
  ): Either[UpdateError, Unit] =
    section.node.flatMap(scope.document.node) match
      case Some(marker: SectionNode) =>
        scope.replace(marker.id, marker.copy(setup = changed(marker.setup)))
      case Some(first: FirstSectionNode) =>
        scope.replace(first.id, first.copy(setup = changed(first.setup)))
      case _ =>
        scope.document.headId match
          case None =>
            scope.reject(SectionError("A page setup needs a document with a head."))
          case Some(head) =>
            val node = FirstSectionNode(FirstSectionNode.fixedId, changed(FormatSet.empty))
            scope.insert(head, scope.document.childrenOf(head).length, node)

/** Why a section command could not do what it was asked. */
final case class SectionError(message: String) extends EditorError
