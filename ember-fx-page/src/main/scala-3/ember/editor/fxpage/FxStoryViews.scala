package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.field.*
import ember.editor.fx.*
import ember.editor.note.{NoteLabels, NoteNode}
import ember.editor.section.HeaderFooterNode
import javafx.collections.{FXCollections, ObservableList}
import javafx.geometry.{Insets, Pos, VPos}
import javafx.scene.Node
import javafx.scene.layout.{HBox, Priority, Region, VBox}
import javafx.scene.text.Text

import scala.collection.mutable

/** An inline atom drawn as a short text of its own in a paragraph's flow: a note's number, a
  * field's value (WL6). It is one model index wide, as every atom is, however long its text; the
  * part of the paragraph on the next page shows a copy of it ([[FxCopiedNode]]).
  *
  * @param atom
  *   the node it draws
  * @param perPage
  *   whether a copy may show another value than the atom: a field in a header, whose copy on each
  *   page shows that page's number. Its copies are then kept whatever value they show, and the page
  *   view writes each its own.
  */
final class FxAtomLabel(val atom: NodeId, val perPage: Boolean = false)
    extends Region
    with FxCopiedNode:

  private val text = new Text()
  text.setTextOrigin(VPos.TOP)
  getChildren.add(text)
  getStyleClass.add("ember-fx-atom-label")

  private var shownStyle: FxTextStyle = FxTextStyle.plain
  private var theme: FxTheme          = null

  /** The text shown. */
  def value: String = text.getText

  /** The style it is drawn in. */
  def style: FxTextStyle = shownStyle

  /** Shows a value in a style, writing only what differs. */
  def show(value: String, style: FxTextStyle, theme: FxTheme): Unit =
    var changed = false
    if text.getText != value then
      text.setText(value)
      changed = true
    if (shownStyle != style) || (this.theme ne theme) then
      shownStyle = style
      this.theme = theme
      style.applyTo(text, theme)
      changed = true
    if changed then requestLayout()

  /** Shows another value in the same style: a copy's page number. */
  def showValue(value: String): Unit =
    if text.getText != value then
      text.setText(value)
      requestLayout()

  override protected def computePrefWidth(height: Double): Double = text.getLayoutBounds.getWidth
  override protected def computePrefHeight(width: Double): Double = text.getLayoutBounds.getHeight
  override protected def computeMinWidth(height: Double): Double  = computePrefWidth(height)
  override protected def computeMaxWidth(height: Double): Double  = computePrefWidth(height)
  override protected def computeMinHeight(width: Double): Double  = computePrefHeight(width)
  override protected def computeMaxHeight(width: Double): Double  = computePrefHeight(width)
  override def getBaselineOffset: Double                          = text.getBaselineOffset
  override protected def layoutChildren(): Unit                   = text.relocate(0, 0)

  def copyNode(): Node =
    val copy = new FxAtomLabel(atom, perPage)
    if theme != null then copy.show(value, shownStyle, theme)
    copy

  def copies(copy: Node): Boolean = copy match
    case other: FxAtomLabel =>
      other.atom == atom && other.style == shownStyle && (perPage || other.value == value)
    case _ => false

/** Where a field finds what it needs beyond the document (D-WL167): the page view sets the page
  * each field stands on; the flow view leaves the default, no page, under which a field that
  * depends on the pages shows its cached result or `#`.
  */
final class FxFieldPages(val language: String = "en"):

  // The clock, too: a date field shows today's date wherever it stands, as in Word.
  private def flow = FieldContext.flow.copy(language = language, now = Some(FxPageColumn.now()))

  @volatile private var source: (NodeId, DocumentRead) => FieldContext = (_, _) => flow

  /** The context a field or a table of contents is drawn with. */
  def contextOf(node: NodeId, document: DocumentRead): FieldContext = source(node, document)

  /** Lets the page view say where each field stands; [[reset]] takes it back. */
  def follow(contexts: (NodeId, DocumentRead) => FieldContext): Unit = source = contexts

  /** Back to no pages. */
  def reset(): Unit = source = (_, _) => flow

/** The labels each view's atoms are drawn with, per view: a JavaFX node has one parent. */
private[fxpage] final class FxAtomLabels:

  private val byView =
    new java.util.WeakHashMap[FxViewContext, mutable.HashMap[NodeId, FxAtomLabel]]

  /** The label an atom is drawn with: the one before while it shows `value` in `style`, else a new
    * one, so that its block draws again and the copies of its parts follow.
    */
  def of(
      context: FxViewContext,
      atom: NodeId,
      value: String,
      style: FxTextStyle,
      perPage: Boolean = false
  ): FxAtomLabel =
    val known = Option(byView.get(context)).getOrElse {
      val made = mutable.HashMap.empty[NodeId, FxAtomLabel]
      byView.put(context, made)
      made
    }
    known.get(atom) match
      case Some(label) if label.value == value && label.style == style => label
      case _                                                           =>
        val label = new FxAtomLabel(atom, perPage)
        label.show(value, style, context.theme)
        known.update(atom, label)
        label

/** The JavaFX views of notes, fields and tables of contents (docs/WORD-LEVEL-PLAN.md, 5.7.6; WL6):
  * a note's number in the text, raised; a field's value; a table of contents as its entries with
  * their pages; a note's or a header's story as a column of its blocks.
  *
  * @param fields
  *   where the fields find their pages
  */
final class FxStoryViews(val fields: FxFieldPages, labels: NoteLabels = NoteLabels.shared):

  private val atoms = new FxAtomLabels

  /** The language fields are drawn in. */
  def language: String = fields.language

  // The page fields drawn, with the value each was drawn with, and the entries of each table of
  // contents: what the page view compares after a composition.
  private val drawnFields = mutable.HashMap.empty[NodeId, String]
  private val drawnTocs   = mutable.HashMap.empty[NodeId, Vector[TocEntry]]

  /** The page fields whose value under the current contexts is not the one drawn. */
  def staleFields(document: DocumentRead): Set[NodeId] =
    drawnFields.filterInPlace((id, _) => document.contains(id))
    drawnFields.iterator.collect {
      case (id, drawn) if document.node(id).collect { case field: FieldNode => field }.exists {
            field =>
              FieldValues.valueOf(document, field, fields.contextOf(id, document)) != drawn
          } =>
        id
    }.toSet

  /** Whether a table of contents would show other entries now. */
  def tocChanged(toc: NodeId, document: DocumentRead): Boolean =
    document.node(toc).collect { case node: TocNode => node }.exists { node =>
      !drawnTocs
        .get(toc)
        .contains(TocEntries.of(document, node.spec, fields.contextOf(toc, document)))
    }

  /** A note's reference: its number, smaller and raised (D-WL165). */
  val noteReference: FxInlineView[NoteNode] = new FxInlineView[NoteNode]:
    val nodeType: NodeType[NoteNode] = NoteNode

    override def atomIn(
        node: NoteNode,
        document: DocumentRead,
        style: FxTextStyle,
        context: FxViewContext
    ): Option[FxInline] =
      Some(
        FxInline.Embedded(
          atoms.of(context, node.id, labels.labelOf(document, node.id), raised(style, context))
        )
      )

  /** A field: its value on the page it stands on, or its cached result where there is no page. */
  val field: FxInlineView[FieldNode] = new FxInlineView[FieldNode]:
    val nodeType: NodeType[FieldNode] = FieldNode

    override def atomIn(
        node: FieldNode,
        document: DocumentRead,
        style: FxTextStyle,
        context: FxViewContext
    ): Option[FxInline] =
      val value = FieldValues.valueOf(document, node, fields.contextOf(node.id, document))
      if node.field.onPages then drawnFields.update(node.id, value) else drawnFields.remove(node.id)
      Some(
        FxInline.Embedded(
          atoms.of(context, node.id, value, style, perPage = node.field.onPages)
        )
      )

  /** A table of contents: its entries, each with its page where the context has pages. */
  val tableOfContents: FxNodeView[TocNode] = new FxNodeView[TocNode]:
    val nodeType: NodeType[TocNode] = TocNode

    def create(node: TocNode, context: FxViewContext): FxView =
      new FxLeafView(node.id, new FxTocBox(context.theme))

    override def create(node: TocNode, document: DocumentRead, context: FxViewContext): FxView =
      val view = create(node, context)
      update(view, node, document, context)
      view

    def accepts(view: FxView, node: TocNode): Boolean = view.node.isInstanceOf[FxTocBox]

    def update(view: FxView, node: TocNode, context: FxViewContext): Unit = ()

    override def update(
        view: FxView,
        node: TocNode,
        document: DocumentRead,
        context: FxViewContext
    ): Unit = view.node match
      case box: FxTocBox =>
        val entries = TocEntries.of(document, node.spec, fields.contextOf(node.id, document))
        drawnTocs.update(node.id, entries)
        box.show(entries)
      case _ => ()

  /** A header's or a footer's story: its blocks one under the other. */
  val headerFooter: FxNodeView[HeaderFooterNode] = new FxNodeView[HeaderFooterNode]:
    val nodeType: NodeType[HeaderFooterNode] = HeaderFooterNode

    def create(node: HeaderFooterNode, context: FxViewContext): FxView =
      new FxBlocks(node.id, 0)

    def accepts(view: FxView, node: HeaderFooterNode): Boolean = view.isInstanceOf[FxBlocks]

    def update(view: FxView, node: HeaderFooterNode, context: FxViewContext): Unit = ()

  /** A note's story in the flow view: its number, then its blocks. */
  val noteInFlow: FxNodeView[NoteNode] = new FxNodeView[NoteNode]:
    val nodeType: NodeType[NoteNode] = NoteNode

    def create(node: NoteNode, context: FxViewContext): FxView = new FxNoteBox(node.id, context)

    override def create(node: NoteNode, document: DocumentRead, context: FxViewContext): FxView =
      val box = new FxNoteBox(node.id, context)
      box.label(labels.labelOf(document, node.id))
      box

    def accepts(view: FxView, node: NoteNode): Boolean = view.isInstanceOf[FxNoteBox]

    def update(view: FxView, node: NoteNode, context: FxViewContext): Unit = ()

    override def update(
        view: FxView,
        node: NoteNode,
        document: DocumentRead,
        context: FxViewContext
    ): Unit = view match
      case box: FxNoteBox => box.label(labels.labelOf(document, node.id))
      case _              => ()

  /** A note's story in the page view: its blocks, which the page root places in the note areas. */
  val noteInPages: FxNodeView[NoteNode] = new FxNodeView[NoteNode]:
    val nodeType: NodeType[NoteNode] = NoteNode

    def create(node: NoteNode, context: FxViewContext): FxView = new FxNoteStory(node.id)

    def accepts(view: FxView, node: NoteNode): Boolean = view.isInstanceOf[FxNoteStory]

    def update(view: FxView, node: NoteNode, context: FxViewContext): Unit = ()

  /** The views both views share: the atoms and the table of contents. */
  def common: FxViewSupport =
    FxViewSupport(
      blocks = Seq(tableOfContents, headerFooter),
      inlines = Seq(noteReference, field)
    )

  private val boxesInFlow  = new FxTextBoxViews(pages = false)
  private val boxesOnPages = new FxTextBoxViews(pages = true)

  /** The flow view's: notes listed after the body, text boxes as framed boxes of their text. */
  def flow: FxViewSupport = FxViewSupport(blocks = Seq(noteInFlow)) ++ boxesInFlow.support ++ common

  /** The page view's: notes in the note areas, floating text boxes on their pages (WL9). */
  def paged: FxViewSupport =
    FxViewSupport(blocks = Seq(noteInPages)) ++ boxesOnPages.support ++ common

  private def raised(style: FxTextStyle, context: FxViewContext): FxTextStyle =
    val size = style.size.getOrElse(context.theme.fontSize) * style.scale
    style.copy(scale = style.scale * 0.65, shift = style.shift + size * 0.33)

/** A note's story in the page view: its blocks' nodes are kept in a list in no scene, from which
  * the page root takes them into the note areas of its pages, as it does with the body's.
  */
final class FxNoteStory(val nodeId: NodeId) extends FxContainerView:

  private val detached: ObservableList[Node] = FXCollections.observableArrayList()

  def children: ObservableList[Node] = detached

  /** The node of the story itself, which no page shows. */
  val node: Node = new Region()

  /** Called after the story's blocks were placed: the page root takes them from here. */
  var onPlaced: () => Unit = () => ()

  override def childrenPlaced(views: Vector[FxView]): Unit = onPlaced()

/** A note in the flow view: its number, then its blocks, below the body. */
final class FxNoteBox(val nodeId: NodeId, context: FxViewContext) extends FxContainerView:

  private val number = new Text()
  number.setTextOrigin(VPos.TOP)
  FxTextStyle(scale = 0.8, color = FxTextColor.Muted).applyTo(number, context.theme)

  private val blocks = new VBox()
  blocks.setFillWidth(true)
  HBox.setHgrow(blocks, Priority.ALWAYS)

  private val row = new HBox(6, number, blocks)
  row.setAlignment(Pos.TOP_LEFT)
  row.getStyleClass.add("ember-fx-note")
  row.setPadding(new Insets(2, 0, 2, 0))

  def node: Node = row

  def children: ObservableList[Node] = blocks.getChildren

  /** The number shown. */
  def labelText: String = number.getText

  def label(value: String): Unit = if number.getText != value then number.setText(value)

/** A table of contents: one row per entry, its text indented by its level, its page at the right
  * after a dotted leader.
  */
final class FxTocBox(theme: FxTheme) extends VBox:

  getStyleClass.add("ember-fx-toc")
  setFillWidth(true)

  private var shown = Vector.empty[TocEntry]

  /** The entries shown. */
  def entries: Vector[TocEntry] = shown

  def show(entries: Vector[TocEntry]): Unit =
    if entries != shown then
      shown = entries
      getChildren.setAll(entries.map(row)*)

  private def row(entry: TocEntry): Node =
    val text = new Text((entry.label.fold("")(_ + " ")) + entry.text)
    FxTextStyle().applyTo(text, theme)
    val leader = new Region()
    HBox.setHgrow(leader, Priority.ALWAYS)
    leader.setStyle(
      "-fx-border-color: transparent transparent #9ca3af transparent; -fx-border-style: dotted; " +
        "-fx-border-width: 0 0 1 0;"
    )
    leader.setMinHeight(1)
    val page = new Text(entry.page.getOrElse(""))
    FxTextStyle().applyTo(page, theme)
    val line = new HBox(4, text, leader, page)
    line.setAlignment(Pos.BASELINE_LEFT)
    line.setPadding(new Insets(1, 0, 1, (entry.level - 1) * 16.0))
    line.getStyleClass.add("ember-fx-toc-entry")
    line
