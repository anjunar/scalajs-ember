package ember.editor.page

import ember.editor.core.*
import ember.editor.document.{DocumentPages, DocumentProfile, DocumentViews, PagedDocumentView}
import ember.editor.html.{HtmlAttribute, RenderProfile}
import ember.editor.layout.Pages
import ember.editor.section.{SectionLabels, SectionNode}
import ember.editor.ui.{DocumentView, NodeView, OpaqueElement, ProjectedView, ViewSupport}
import com.anjunar.scalaee.ui.component.AbstractComponent
import org.scalajs.dom

/** The browser views the pages bring (docs/WORD-LEVEL-PLAN.md, 5.7.1 and 5.7.4): a section break's
  * view in both views. The twin of `FxPageViews`.
  *
  * In the page view a section break shows nothing, since its pages show it: a hidden element that
  * holds its place for the position map. In the flow view, which an application may show instead
  * over the same session, it is a dashed line with the break's name, as Word's draft view draws it,
  * which nobody types in.
  */
object PageViews:

  /** The attribute that carries a section break's name in the flow view. */
  val LabelAttribute: String = "data-ember-section-label"

  private val Owner = "data-ember-section-style"

  /** The section break of the page view: hidden. Its headers and footers are shown in their own
    * areas of the pages, not here.
    */
  val hiddenSection: NodeView[SectionNode] = new NodeView[SectionNode]:
    val nodeType: NodeType[SectionNode] = SectionNode

    def create(node: SectionNode, profile: RenderProfile): AbstractComponent =
      val element = new OpaqueElement("div")
      element.setAttributes(attributes(node) :+ HtmlAttribute("hidden", ""))
      element

    def update(component: AbstractComponent, node: SectionNode, profile: RenderProfile): Unit =
      component match
        case element: OpaqueElement =>
          element.setAttributes(attributes(node) :+ HtmlAttribute("hidden", ""))
        case _ => ()

    def accepts(component: AbstractComponent, node: SectionNode, profile: RenderProfile) =
      component match
        case element: OpaqueElement => element.tagName == "div"
        case _                      => false

  /** The section break of the flow view: a line with its name, in `language`. */
  def sectionLine(language: String = "en"): NodeView[SectionNode] = new NodeView[SectionNode]:
    val nodeType: NodeType[SectionNode] = SectionNode

    def create(node: SectionNode, profile: RenderProfile): AbstractComponent =
      val element = new OpaqueElement("div")
      element.setAttributes(labelled(node))
      element

    def update(component: AbstractComponent, node: SectionNode, profile: RenderProfile): Unit =
      component match
        case element: OpaqueElement => element.setAttributes(labelled(node))
        case _                      => ()

    def accepts(component: AbstractComponent, node: SectionNode, profile: RenderProfile) =
      component match
        case element: OpaqueElement => element.tagName == "div"
        case _                      => false

    private def labelled(node: SectionNode): Vector[HtmlAttribute] =
      attributes(node) :+ HtmlAttribute.editor(
        "section-label",
        SectionLabels.label(node.start, language)
      )

  private def attributes(node: SectionNode): Vector[HtmlAttribute] =
    Vector(
      HtmlAttribute.editor("node", node.id.value),
      HtmlAttribute.editor("section", SectionLabels.wire(node.start))
    )

  /** The page view's views of a profile: its flow views with the section break hidden. */
  def paged(profile: DocumentProfile): ViewSupport =
    paged(profile, new StoryViews(new FieldPages()))

  /** The page view's views of a profile, with `stories` for notes, fields and tables of contents,
    * whose fields the page view gives their pages (WL6).
    */
  def paged(profile: DocumentProfile, stories: StoryViews): ViewSupport =
    ViewSupport.of(hiddenSection) ++ stories.views ++ DocumentViews.of(profile)

  /** The flow view's views of a profile with pages: a section break is a named line; notes, fields
    * and tables of contents as [[StoryViews]] draws them. Install [[rules]] on the page once with
    * [[installLine]].
    */
  def flow(profile: DocumentProfile, language: String = "en"): ViewSupport =
    ViewSupport.of(sectionLine(language)) ++ new StoryViews(new FieldPages(language)).views ++
      DocumentViews.of(profile)

  /** The rules of a section break's line in the flow view. */
  val rules: String =
    s"[$LabelAttribute]{height:1.4em;margin:8px 0;color:#6b7280;font:0.85em/1.4em system-ui,sans-serif;" +
      "text-align:center;user-select:none;-webkit-user-select:none;" +
      "background:repeating-linear-gradient(to right,currentColor 0 4px,transparent 4px 8px)" +
      " center/100% 1px no-repeat}" +
      s"[$LabelAttribute]::before{content:attr($LabelAttribute);padding:0 6px;background:Canvas}"

  /** Puts the line's rules into the page's head once. */
  def installLine(host: dom.Element): Unit =
    Option(host.ownerDocument).foreach { page =>
      if page.querySelector(s"style[$Owner]") == null then
        Option(page.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
          val created = page.createElement("style")
          created.setAttribute(Owner, "")
          created.textContent = rules
          head.appendChild(created): Unit
        }
    }

  /** What the pages hand a `DocumentEditor` (D-WL109): the sections added to its profile, the
    * section line in its continuous surface, and a [[PageView]] with `options` to show instead.
    */
  def pages(options: PageOptions = PageOptions()): DocumentPages = pages(options, "en")

  /** [[pages]] with the language the page view's fields are drawn in (WL6). The continuous view's
    * gets its own from the control. Both list a document's notes after the body in the continuous
    * view.
    */
  def pages(options: PageOptions, language: String): DocumentPages = new DocumentPages:
    def profile(base: DocumentProfile): DocumentProfile = Pages.profile(base)

    def flowViews(language: String): ViewSupport =
      ViewSupport.of(sectionLine(language)) ++ new StoryViews(new FieldPages(language)).views

    def mount(
        session: EditorSession,
        surface: dom.Element,
        profile: DocumentProfile
    ): PagedDocumentView = PageView.mountIn(session, surface, profile, options, language)

    override def attachFlow(
        view: ProjectedView,
        session: EditorSession,
        profile: DocumentProfile
    ): Subscription =
      view match
        case flow: DocumentView => FlowNotes.attach(flow, session, profile)
        case _                  => Subscription.cancelled
