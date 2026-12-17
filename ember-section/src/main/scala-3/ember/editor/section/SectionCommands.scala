package ember.editor.section

import ember.editor.core.*
import ember.editor.format.{FollowingStyle, ParagraphStyle, StyleId, StyleSheet}
import ember.editor.richtext.{Flow, ParagraphNode, TextEditing}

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

  /** Puts the caret into the header or footer the target's pages show, at its start (D-WL163).
    * Where no section up to the target's has one of its role and variant, it is made, in the first
    * section, which every later section is linked to then: as Word does, whose sections link their
    * headers to the one before until told otherwise. A new story holds one empty paragraph in the
    * Header or Footer style.
    */
  val EditHeaderFooter: EditorCommand[HeaderFooterTarget] =
    EditorCommand.of[HeaderFooterTarget]("section.edit-header-footer")

  /** Links a section's header or footer to the one before (Word's "Link to Previous"), or unlinks
    * it. Linking deletes the section's own story, so that it shows the one before; unlinking gives
    * it a copy of what it showed, or an empty story where it showed none. The first section has
    * nothing to link to.
    */
  val LinkHeaderFooter: EditorCommand[HeaderFooterLink] =
    EditorCommand.of[HeaderFooterLink]("section.link-header-footer")

  /** Deletes the header or footer the target's pages show: the target section's own, or the one it
    * is linked to, which takes it away from every section linked to it as well.
    */
  val RemoveHeaderFooter: EditorCommand[HeaderFooterTarget] =
    EditorCommand.of[HeaderFooterTarget]("section.remove-header-footer")

  /** Says whether the even pages of the document have headers and footers of their own
    * ([[OddEvenPages]], D-WL162).
    */
  val SetOddEvenPages: EditorCommand[Boolean] =
    EditorCommand.of[Boolean]("section.set-odd-even-pages")

  /** Sets the document's automatic hyphenation ([[Hyphenation]], WL9): on the first section, as the
    * document's own.
    */
  val SetHyphenation: EditorCommand[Hyphenation] =
    EditorCommand.of[Hyphenation]("section.set-hyphenation")

  /** Puts a text box at the caret, as Word's Draw Text Box does, and the caret into it
    * ([[TextBoxNode]], WL9): only in the text of the body, a header or a footer; elsewhere the
    * command passes.
    */
  val InsertTextBox: EditorCommand[TextBoxInsert] =
    EditorCommand.of[TextBoxInsert]("section.insert-text-box")

/** Links a header or footer to the section before's, or unlinks it. */
final case class HeaderFooterLink(target: HeaderFooterTarget, linked: Boolean)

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
    // A break's kind is a marker's own, never the first section's; odd and even pages and
    // hyphenation are the document's, set by their own commands.
    def own(format: FormatSet): Vector[FormatProperty] =
      format.properties.filterNot(property =>
        property.propertyId == SectionBreak.propertyId ||
          property.propertyId == OddEvenPages.propertyId ||
          property.propertyId == Hyphenation.propertyId
      )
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
    // What a section shows: its setup and its line numbers, which stand beside it (WL9).
    val lines                                               = LineNumbering.of(document)
    def pin(section: Section)(format: FormatSet): FormatSet =
      (section.setup.properties.properties ++ lines.lift(section.index))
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
      if Flow.storyOf(document, run.id) == document.rootId
      top  <- Sections.topOf(document, run.id)
      edge <- if backward then Flow.firstRunIn(document, top) else Flow.lastRunIn(document, top)
      if edge == run.id && offset == (if backward then 0 else run.text.length)
      index   <- document.indexOfChild(top)
      sibling <- document
        .childrenOf(document.rootId)
        .lift(if backward then index - 1 else index + 1)
      node <- document.node(sibling).collect { case section: SectionNode => section }
    yield node.id
    marker.fold(CommandResult.Pass)(remove(scope, _))

  // -----------------------------------------------------------------------------------------
  // Headers and footers
  // -----------------------------------------------------------------------------------------

  def editHeaderFooter(
      scope: TransformScope,
      generator: NodeIdGenerator,
      target: HeaderFooterTarget
  ): CommandResult =
    val document = scope.document
    val sections = Sections.of(document)
    if !sections.indices.contains(target.section) then CommandResult.Pass
    else
      HeaderFooters.storyOf(document, target) match
        case Some(story) => handled(caretInto(scope, story.id))
        case None        =>
          handled(
            makeStory(scope, generator, sections.head, target.role, target.variant)
              .flatMap(caretInto(scope, _))
          )

  def linkHeaderFooter(
      scope: TransformScope,
      generator: NodeIdGenerator,
      link: HeaderFooterLink
  ): CommandResult =
    val document = scope.document
    val target   = link.target
    Sections.of(document).lift(target.section).filter(_.index > 0) match
      case None          => CommandResult.Pass
      case Some(section) =>
        val own = HeaderFooters.ownOf(document, section, target.role, target.variant)
        if link.linked then own.fold(CommandResult.Handled)(story => handled(leave(scope, story)))
        else if own.isDefined then CommandResult.Handled
        else
          val before = HeaderFooters.storyOf(
            document,
            Sections.of(document),
            target.section - 1,
            target.role,
            target.variant
          )
          handled(before match
            case Some(story) => copyStory(scope, generator, story, section).map(_ => ())
            case None        =>
              makeStory(scope, generator, section, target.role, target.variant).map(_ => ()))

  def removeHeaderFooter(scope: TransformScope, target: HeaderFooterTarget): CommandResult =
    HeaderFooters.storyOf(scope.document, target) match
      case Some(story) => handled(leave(scope, story))
      case None        => CommandResult.Pass

  def setOddEvenPages(scope: TransformScope, on: Boolean): CommandResult =
    val document = scope.document
    if HeaderFooters.oddEven(document) == on then CommandResult.Handled
    else
      Sections.of(document).headOption match
        case None          => CommandResult.Pass
        case Some(section) =>
          handled(
            setupOf(
              scope,
              section,
              format => if on then format + OddEvenPages(true) else format - OddEvenPages.propertyId
            )
          )

  def setHyphenation(scope: TransformScope, value: Hyphenation): CommandResult =
    val document = scope.document
    if Hyphenation.of(document) == value then CommandResult.Handled
    else
      Sections.of(document).headOption match
        case None          => CommandResult.Pass
        case Some(section) =>
          handled(
            setupOf(
              scope,
              section,
              format =>
                if value == Hyphenation.off then format - Hyphenation.propertyId
                else format + value
            )
          )

  // Removes a story; a selection in it goes to the start of the body first.
  private def leave(scope: TransformScope, story: HeaderFooterNode): Either[UpdateError, Unit] =
    val document = scope.document
    val inside   = scope.selection.exists {
      case range: RangeSelection =>
        Vector(range.anchor, range.focus).exists(point =>
          Flow.storyOfPoint(document, point) == story.id
        )
      case _ => false
    }
    val moved =
      if !inside then Right(())
      else
        Flow
          .firstCaret(document, document.rootId)
          .fold[Either[UpdateError, Unit]](Right(()))(point =>
            scope.select(RangeSelection.caret(point))
          )
    moved.flatMap(_ => scope.remove(story.id))

  private def caretInto(scope: TransformScope, story: NodeId): Either[UpdateError, Unit] =
    Flow
      .firstCaret(scope.document, story)
      .toRight(UpdateError.Rejected(SectionError("The story has no place for a caret.")))
      .flatMap(point => scope.select(RangeSelection.caret(point)))

  /** The node a section's stories stand under, made in the head for a first section without one. */
  private def holderOf(scope: TransformScope, section: Section): Either[UpdateError, NodeId] =
    section.node.flatMap(scope.document.node) match
      case Some(node: SectionSetupNode) => Right(node.id)
      case _                            =>
        setupOf(scope, section, identity).flatMap(_ =>
          FirstSectionNode
            .of(scope.document)
            .map(_.id)
            .toRight(UpdateError.Rejected(SectionError("The first section has no node.")))
        )

  // A new story with one empty paragraph in the Header or Footer style, where the document has it.
  private def makeStory(
      scope: TransformScope,
      generator: NodeIdGenerator,
      section: Section,
      role: HeaderFooterRole,
      variant: HeaderFooterVariant
  ): Either[UpdateError, NodeId] =
    holderOf(scope, section).flatMap { holder =>
      val document = scope.document
      val ids      = generator.nextBatch(3, document.contains)
      val style    = StyleId(role.toString)
      val format   =
        if StyleSheet.of(document).style(style).isDefined then FormatSet.of(ParagraphStyle(style))
        else FormatSet.empty
      scope
        .insert(
          holder,
          document.childrenOf(holder).length,
          HeaderFooterNode(ids(0), role, variant, Vector(ids(1))),
          Vector(ParagraphNode(ids(1), Vector(ids(2)), format), TextNode(ids(2), ""))
        )
        .map(_ => ids(0))
    }

  // A copy of a story, with new ids, as a section's own.
  private def copyStory(
      scope: TransformScope,
      generator: NodeIdGenerator,
      story: HeaderFooterNode,
      section: Section
  ): Either[UpdateError, NodeId] =
    holderOf(scope, section).flatMap { holder =>
      val document = scope.document
      val nodes    = document.subtreeOf(story.id).toVector.flatMap(document.node)
      val fresh    = generator.nextBatch(nodes.length, document.contains)
      val ids      = nodes.map(_.id).zip(fresh).toMap
      def keyed(node: EditorNode): EditorNode =
        def rekey[N <: EditorNode](kind: NodeType[N]): EditorNode =
          kind.rekey(kind.project(node).get, ids(node.id))
        def children[N <: ElementNode](kind: ElementNodeType[N], element: EditorNode): EditorNode =
          kind.withChildren(kind.project(element).get, kind.project(node).get.children.map(ids))
        val descriptor = document.schema.descriptorFor(node).get
        val renamed    = rekey(descriptor)
        descriptor match
          case element: ElementNodeType[?] => children(element, renamed)
          case _                           => renamed
      val copied = nodes.map(keyed)
      scope
        .insert(holder, document.childrenOf(holder).length, copied.head, copied.tail)
        .map(_ => copied.head.id)
    }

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
