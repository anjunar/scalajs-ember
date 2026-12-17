package ember.editor.page

import ember.editor.core.*
import ember.editor.field.{FieldContext, FieldNode, FieldValues, TocEntries, TocEntry, TocNode}
import ember.editor.html.{HtmlAttribute, RenderProfile}
import ember.editor.note.{NoteJsonCodecs, NoteLabels, NoteNode}
import ember.editor.section.TextBoxNode
import ember.editor.ui.{NodeView, OpaqueElement, ViewSupport}
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.html.TextComponent
import org.scalajs.dom

import scala.collection.mutable

/** Where the fields of a browser view find their pages (docs/WORD-LEVEL-PLAN.md, 5.6; WL6): the
  * flow view's context, which knows no page but the time now, until a page view follows a layout
  * with [[follow]]. The twin of `FxFieldPages`.
  */
final class FieldPages(val language: String = "en"):

  // The clock, too: a date field shows today's date wherever it stands, as in Word.
  private def flow = FieldContext.flow.copy(language = language, now = Some(PageView.now()))
  private var lookup: (NodeId, DocumentRead) => FieldContext = (_, _) => flow

  /** The context a field or a table of contents is drawn in. */
  def contextOf(id: NodeId, document: DocumentRead): FieldContext = lookup(id, document)

  /** Draws from now on with the contexts `contexts` gives. */
  def follow(contexts: (NodeId, DocumentRead) => FieldContext): Unit = lookup = contexts

  /** Back to the flow view's context. */
  def reset(): Unit = lookup = (_, _) => flow

/** The browser views of notes, fields, tables of contents (docs/WORD-LEVEL-PLAN.md, 5.2.1, 5.6 and
  * 5.7.6; WL6) and text boxes (5.7.10; WL9), the twin of `FxStoryViews`.
  *
  * A note's reference is its number, raised, an opaque element of the text: the note's text is a
  * story of its own, listed after the body in the flow view ([[FlowNotes]]) and set at the foot of
  * its page in the page view. A field shows its value in the context [[fields]] gives, which a page
  * view fills with its pages; a table of contents lists the headings with their pages. The views
  * remember what they drew, so that a page view can tell which of them a new layout changed.
  *
  * @param pages
  *   whether a page view shows them, which shows a floating text box's text in an area of its page
  */
final class StoryViews(
    val fields: FieldPages,
    labels: NoteLabels = NoteLabels.shared,
    pages: Boolean = false
):

  /** The constructor of 3.1 and 3.2, which application code compiled against them calls (F-WL9-3):
    * the views of a flow view.
    */
  def this(fields: FieldPages, labels: NoteLabels) = this(fields, labels, false)

  /** The language fields are drawn in. */
  def language: String = fields.language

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
    drawnTocs.filterInPlace((id, _) => document.contains(id))
    document.node(toc).collect { case node: TocNode => node }.exists { node =>
      !drawnTocs
        .get(toc)
        .contains(TocEntries.of(document, node.spec, fields.contextOf(toc, document)))
    }

  /** A note's reference: its number, raised. */
  val noteReference: NodeView[NoteNode] = new NodeView[NoteNode]:
    val nodeType: NodeType[NoteNode] = NoteNode

    def create(node: NoteNode, profile: RenderProfile): AbstractComponent =
      val made = new NoteReference(labels)
      made.setAttributes(attributesOf(node))
      made

    override def create(
        node: NoteNode,
        document: DocumentRead,
        profile: RenderProfile
    ): AbstractComponent =
      val made = new NoteReference(labels)
      made.setAttributes(attributesOf(node))
      made.showSubtree(node, document)
      made

    def update(component: AbstractComponent, node: NoteNode, profile: RenderProfile): Unit =
      component match
        case reference: NoteReference => reference.setAttributes(attributesOf(node))
        case _                        => ()

    override def update(
        component: AbstractComponent,
        node: NoteNode,
        document: DocumentRead,
        profile: RenderProfile
    ): Unit =
      component match
        case reference: NoteReference =>
          reference.setAttributes(attributesOf(node))
          reference.showSubtree(node, document)
        case _ => ()

    def accepts(component: AbstractComponent, node: NoteNode, profile: RenderProfile): Boolean =
      component.isInstanceOf[NoteReference]

    private def attributesOf(node: NoteNode): Vector[HtmlAttribute] =
      Vector(
        HtmlAttribute.editor("node", node.id.value),
        HtmlAttribute.editor("note", NoteJsonCodecs.wire(node.kind))
      )

  /** A field: its value in the context [[fields]] gives. */
  val field: NodeView[FieldNode] = new NodeView[FieldNode]:
    val nodeType: NodeType[FieldNode] = FieldNode

    def create(node: FieldNode, profile: RenderProfile): AbstractComponent =
      val made = new OpaqueElement("span")
      made.setAttributes(attributesOf(node))
      made.setText(if node.cached.nonEmpty then node.cached else FieldValues.unknown)
      made

    override def create(
        node: FieldNode,
        document: DocumentRead,
        profile: RenderProfile
    ): AbstractComponent =
      val made = new OpaqueElement("span")
      made.setAttributes(attributesOf(node))
      made.setText(valueOf(node, document))
      made

    def update(component: AbstractComponent, node: FieldNode, profile: RenderProfile): Unit =
      component match
        case element: OpaqueElement => element.setAttributes(attributesOf(node))
        case _                      => ()

    override def update(
        component: AbstractComponent,
        node: FieldNode,
        document: DocumentRead,
        profile: RenderProfile
    ): Unit =
      component match
        case element: OpaqueElement =>
          element.setAttributes(attributesOf(node))
          element.setText(valueOf(node, document))
        case _ => ()

    def accepts(component: AbstractComponent, node: FieldNode, profile: RenderProfile): Boolean =
      component match
        case element: OpaqueElement =>
          element.tagName == "span" && !element.isInstanceOf[NoteReference]
        case _ => false

    private def valueOf(node: FieldNode, document: DocumentRead): String =
      val value = FieldValues.valueOf(document, node, fields.contextOf(node.id, document))
      if node.field.onPages then drawnFields.update(node.id, value) else drawnFields.remove(node.id)
      value

    private def attributesOf(node: FieldNode): Vector[HtmlAttribute] =
      Vector(
        HtmlAttribute.editor("node", node.id.value),
        HtmlAttribute.editor("field", if node.field.onPages then "page" else "text")
      )

  /** A table of contents: its entries, each with its page where the context knows it. */
  val tableOfContents: NodeView[TocNode] = new NodeView[TocNode]:
    val nodeType: NodeType[TocNode] = TocNode

    def create(node: TocNode, profile: RenderProfile): AbstractComponent =
      val made = new TocElement
      made.setAttributes(attributesOf(node))
      made

    override def create(
        node: TocNode,
        document: DocumentRead,
        profile: RenderProfile
    ): AbstractComponent =
      val made = new TocElement
      made.setAttributes(attributesOf(node))
      made.show(entriesOf(node, document))
      made

    def update(component: AbstractComponent, node: TocNode, profile: RenderProfile): Unit =
      component match
        case toc: TocElement => toc.setAttributes(attributesOf(node))
        case _               => ()

    override def update(
        component: AbstractComponent,
        node: TocNode,
        document: DocumentRead,
        profile: RenderProfile
    ): Unit =
      component match
        case toc: TocElement =>
          toc.setAttributes(attributesOf(node))
          toc.show(entriesOf(node, document))
        case _ => ()

    def accepts(component: AbstractComponent, node: TocNode, profile: RenderProfile): Boolean =
      component.isInstanceOf[TocElement]

    private def entriesOf(node: TocNode, document: DocumentRead): Vector[TocEntry] =
      val entries = TocEntries.of(document, node.spec, fields.contextOf(node.id, document))
      drawnTocs.update(node.id, entries)
      entries

    private def attributesOf(node: TocNode): Vector[HtmlAttribute] =
      Vector(
        HtmlAttribute.editor("node", node.id.value),
        HtmlAttribute.editor("toc", node.spec.levels.toString)
      )

  /** The views, ahead of a profile's. */
  /** A text box (WL9, D-WL226): in its line, a framed box of its text, which nobody types in; a
    * page view shows a floating one where it stands, its text edited there, and leaves this one
    * without a size.
    */
  val textBox: NodeView[TextBoxNode] = new NodeView[TextBoxNode]:
    val nodeType: NodeType[TextBoxNode] = TextBoxNode

    def create(node: TextBoxNode, profile: RenderProfile): AbstractComponent =
      val made = new TextBoxElement(pages)
      made.show(node)
      made

    override def create(
        node: TextBoxNode,
        document: DocumentRead,
        profile: RenderProfile
    ): AbstractComponent =
      val made = new TextBoxElement(pages)
      made.show(node)
      made.showSubtree(node, document)
      made

    def update(component: AbstractComponent, node: TextBoxNode, profile: RenderProfile): Unit =
      component match
        case box: TextBoxElement => box.show(node)
        case _                   => ()

    override def update(
        component: AbstractComponent,
        node: TextBoxNode,
        document: DocumentRead,
        profile: RenderProfile
    ): Unit =
      component match
        case box: TextBoxElement =>
          box.show(node)
          box.showSubtree(node, document)
        case _ => ()

    def accepts(component: AbstractComponent, node: TextBoxNode, profile: RenderProfile): Boolean =
      component.isInstanceOf[TextBoxElement]

  def views: ViewSupport = ViewSupport.of(noteReference, field, tableOfContents, textBox)

object StoryViews:

  /** The attribute that carries a note's number in front of its text. */
  val NoteLabel: String = "data-ember-note-label"

  /** The attribute of a text box in its line: `float` for one that floats, `inline` for one that
    * stands in its line.
    */
  val TextBox: String = "data-ember-text-box"

  private val Owner = "data-ember-story-style"

  /** The rules of the views and of the notes in both views. */
  val rules: String =
    "sup[data-ember-note]{font-size:0.65em;line-height:0;vertical-align:super;user-select:none;" +
      "-webkit-user-select:none}" +
      "nav[data-ember-toc]{display:block;margin:0.5em 0}" +
      ".ember-toc-entry{display:flex;align-items:baseline;gap:4px;user-select:none;" +
      "-webkit-user-select:none}" +
      ".ember-toc-leader{flex:1;border-bottom:1px dotted #9ca3af;min-width:1em}" +
      s".ember-flow-notes{margin-top:1.5em;padding-top:0.5em;position:relative}" +
      ".ember-flow-notes::before{content:'';position:absolute;left:0;top:0;width:144px;" +
      "border-top:1px solid #6b7280}" +
      s".ember-flow-note{display:flex;gap:6px;align-items:baseline}" +
      s".ember-flow-note[$NoteLabel]::before{content:attr($NoteLabel);font-size:0.65em;" +
      "vertical-align:super;flex:none;min-width:1.2em;user-select:none;-webkit-user-select:none}" +
      ".ember-flow-note>*{flex:1;min-width:0}" +
      s"[$NoteLabel]{position:relative}" +
      s".ember-page-column [$NoteLabel]::before{content:attr($NoteLabel);position:absolute;" +
      "right:100%;margin-right:3px;top:0;font-size:0.65em;line-height:1.2;user-select:none;" +
      "-webkit-user-select:none}" +
      ".ember-note-space{flex:none;position:relative;user-select:none;-webkit-user-select:none}" +
      ".ember-note-space::after{content:'';position:absolute;left:0;bottom:6px;width:33%;" +
      "max-width:144px;border-top:1px solid #6b7280}" +
      ".ember-page-story{position:absolute;box-sizing:border-box;opacity:0.5}" +
      s"[$TextBox]{display:inline-block;box-sizing:border-box;border:1px solid #6b7280;" +
      "padding:2px 6px;max-width:100%;overflow:hidden;white-space:pre-wrap;vertical-align:top;" +
      "text-indent:0;user-select:none;-webkit-user-select:none}" +
      s".ember-page-column [$TextBox=float]{width:0!important;height:0;padding:0;border:0}" +
      ".ember-page-story[data-ember-story-active]{opacity:1}" +
      ".ember-page-story[data-ember-header-copy] *{user-select:none;-webkit-user-select:none}"

  /** Puts the rules into the page's head once. */
  def install(host: dom.Element): Unit =
    Option(host.ownerDocument).foreach { page =>
      if page.querySelector(s"style[$Owner]") == null then
        Option(page.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
          val created = page.createElement("style")
          created.setAttribute(Owner, "")
          created.textContent = rules
          head.appendChild(created): Unit
        }
    }

/** A note's reference: its number, which the note's place among the notes gives. */
final class NoteReference(labels: NoteLabels)
    extends OpaqueElement(
      "sup",
      (self, element, document) => self.setText(labels.labelOf(document, element.id))
    )

/** A text box in its line (WL9): its text, one line per block, in a frame of its width; on pages,
  * where an area of its page shows its text, nothing.
  */
final class TextBoxElement(onPages: Boolean = false)
    extends OpaqueElement(
      "span",
      (self, element, document) =>
        if !onPages then
          self.setText(
            document
              .childrenOf(element.id)
              .map(block =>
                document
                  .subtreeOf(block)
                  .flatMap(document.node)
                  .collect { case text: TextNode => text.text }
                  .mkString
              )
              .mkString("\n")
          )
    ):

  /** Shows a text box's size and whether it floats. */
  def show(node: TextBoxNode): Unit =
    setAttributes(
      Vector(
        HtmlAttribute.editor("node", node.id.value),
        HtmlAttribute.editor("text-box", if node.floating.isDefined then "float" else "inline")
      )
    )
    setPresentation(Vector(ember.editor.html.Css.width(node.width)))

/** A table of contents: one row per entry, the entry's label and text, a dotted leader, its page.
  */
final class TocElement extends OpaqueElement("nav"):

  private var shown = Vector.empty[TocEntry]
  private val rows  = mutable.ArrayBuffer.empty[(PageElement, TextComponent, TextComponent)]

  /** The entries shown. */
  def entries: Vector[TocEntry] = shown

  /** Shows entries, writing only what differs. */
  def show(entries: Vector[TocEntry]): Unit =
    if entries != shown then
      shown = entries
      if isBound then draw()

  override def compose(): Unit =
    super.compose()
    draw()

  private def draw(): Unit =
    while rows.length > shown.length do
      val (row, _, _) = rows.remove(rows.length - 1)
      if row.isBound && !row.isDisposed then Runtime.unmount(row)
    while rows.length < shown.length do
      val row    = Runtime.mount(new PageElement("div"), this)
      val text   = new TextComponent()
      val label  = Runtime.mount(new PageElement("span"), row)
      val leader = Runtime.mount(new PageElement("span"), row)
      val page   = Runtime.mount(new PageElement("span"), row)
      Runtime.mount(text, label): Unit
      leader.setAttribute("class", "ember-toc-leader")
      page.setAttribute("class", "ember-toc-page")
      val number = new TextComponent()
      Runtime.mount(number, page): Unit
      row.setAttribute("class", "ember-toc-entry")
      rows += ((row, text, number))
    shown.zip(rows).foreach { case (entry, (row, text, page)) =>
      val value = entry.label.fold("")(_ + " ") + entry.text
      if text.getText != value then text.setText(value)
      val number = entry.page.getOrElse("")
      if page.getText != number then page.setText(number)
      row.setStyle("padding-left", s"${(entry.level - 1) * 16}px")
      row.setAttribute("data-ember-toc-target", entry.target.value)
    }
