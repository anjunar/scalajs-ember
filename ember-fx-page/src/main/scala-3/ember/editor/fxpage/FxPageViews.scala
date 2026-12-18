package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.FormatMarkResolver
import ember.editor.fx.*
import ember.editor.fxdocument.{FxDocumentPages, FxPagedView}
import ember.editor.layout.Pages
import ember.editor.section.{SectionLabels, SectionNode}
import javafx.geometry.{Insets, Pos}
import javafx.scene.control.Label
import javafx.scene.layout.{Border, BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii, HBox, Priority, Region}
import javafx.scene.paint.Color
import javafx.stage.Window

/** The JavaFX views the pages bring (docs/WORD-LEVEL-PLAN.md, 5.7.1, 5.7.5 and 5.7.6): the page
  * root for the page view, a section break's view in both views, and the views of notes, fields and
  * tables of contents ([[stories]], WL6), with the notes listed after the body in the flow view.
  *
  * The page view is the flow view's support with three views ahead of it: [[root]], which lays the
  * blocks out in pages, a section break that shows nothing, since its pages show it, and a picture
  * that floats as a stand-in of no size in its line, since its page shows it (WL9). The flow view,
  * which an application may show instead over the same session, gets [[sectionLine]]: a dashed line
  * with the break's name, as Word's draft view draws it.
  *
  * @param resolver
  *   the profile's resolver: the page root reads the blocks' rules with it
  * @param language
  *   the language of a section break's name in the flow view
  */
final class FxPageViews(
    resolver: FormatMarkResolver,
    language: String = "en",
    options: FxPageOptions = FxPageOptions()
):

  /** The views of notes, fields and tables of contents, with where their fields find their pages.
    */
  val stories: FxStoryViews = new FxStoryViews(new FxFieldPages(language))

  /** The page root: the document's blocks in pages. */
  val root: FxNodeView[RootNode] = new FxNodeView[RootNode]:
    val nodeType: NodeType[RootNode] = RootNode

    def create(node: RootNode, context: FxViewContext): FxView =
      val column = new FxPageColumn(node.id, resolver, options)
      column.stories = stories
      column

    def accepts(view: FxView, node: RootNode): Boolean = view.isInstanceOf[FxPageColumn]

    def update(view: FxView, node: RootNode, context: FxViewContext): Unit = ()

  /** The flow view's root: the body's blocks, then the notes. */
  val flowRoot: FxNodeView[RootNode] = new FxNodeView[RootNode]:
    val nodeType: NodeType[RootNode] = RootNode

    def create(node: RootNode, context: FxViewContext): FxView =
      new FxFlowRoot(node.id, context, resolver)

    def accepts(view: FxView, node: RootNode): Boolean = view.isInstanceOf[FxFlowRoot]

    def update(view: FxView, node: RootNode, context: FxViewContext): Unit = ()

  /** A section break in the page view: nothing of its own; the page root leaves it out. */
  val hiddenSection: FxNodeView[SectionNode] = new FxNodeView[SectionNode]:
    val nodeType: NodeType[SectionNode] = SectionNode

    def create(node: SectionNode, context: FxViewContext): FxView =
      val empty = new Region()
      empty.setManaged(false)
      empty.setVisible(false)
      new FxLeafView(node.id, empty)

    def accepts(view: FxView, node: SectionNode): Boolean = view match
      case leaf: FxLeafView => !leaf.node.isInstanceOf[FxSectionLine]
      case _                => false

    def update(view: FxView, node: SectionNode, context: FxViewContext): Unit = ()

  /** A section break in the flow view: a dashed line with the break's name. */
  val sectionLine: FxNodeView[SectionNode] = new FxNodeView[SectionNode]:
    val nodeType: NodeType[SectionNode] = SectionNode

    def create(node: SectionNode, context: FxViewContext): FxView =
      new FxLeafView(node.id, new FxSectionLine(label(node), context.theme.mutedColor))

    def accepts(view: FxView, node: SectionNode): Boolean = view match
      case leaf: FxLeafView => leaf.node.isInstanceOf[FxSectionLine]
      case _                => false

    def update(view: FxView, node: SectionNode, context: FxViewContext): Unit = view.node match
      case line: FxSectionLine => line.setText(label(node))
      case _                   => ()

  private def label(node: SectionNode): String = SectionLabels.label(node.start, language)

  /** The page view's support: the page root, the hidden break and the stories ahead of the flow
    * view's.
    */
  def paged(flow: FxViewSupport): FxViewSupport =
    FxViewSupport(blocks = Seq(root, hiddenSection), inlines = Seq(new FxFloatingImages(flow))) ++
      stories.paged ++ flow

  /** The flow view's support: a root that lists the notes after the body, the section breaks' line
    * and the stories.
    */
  def flow(base: FxViewSupport): FxViewSupport =
    FxViewSupport(blocks = Seq(flowRoot, sectionLine)) ++ stories.flow ++ base

object FxPageViews:

  /** The page views of a profile, sharing its resolver. */
  def of(
      profile: DocumentProfile,
      language: String = "en",
      options: FxPageOptions = FxPageOptions()
  ): FxPageViews =
    new FxPageViews(profile.resolver, language, options)

  /** The page root of a view, if it shows pages. */
  def column(view: FxDocumentView): Option[FxPageColumn] =
    view.rootView.collect { case column: FxPageColumn => column }

  /** Makes the page root of a view follow it; nothing for a view without pages. */
  def attach(view: FxDocumentView): Subscription =
    column(view).fold(Subscription.cancelled)(_.attach(view))

  /** Makes the root of a flow view list the notes after the body and follow it; nothing for a view
    * with another root.
    */
  def attachFlow(view: FxDocumentView): Subscription =
    view.rootView
      .collect { case root: FxFlowRoot => root }
      .fold(Subscription.cancelled)(_.attach(view))

  /** What the pages hand an `FxDocumentEditor` (D-WL109): the sections added to its profile, the
    * section line in its continuous view, and the page root with `options` for its page view.
    */
  def pages(options: FxPageOptions = FxPageOptions()): FxDocumentPages = new FxDocumentPages:
    def profile(base: DocumentProfile): DocumentProfile = Pages.profile(base)

    def flow(base: FxViewSupport, profile: DocumentProfile, language: String): FxViewSupport =
      FxPageViews.of(profile, language, options).flow(base)

    def paged(base: FxViewSupport, profile: DocumentProfile, language: String): FxViewSupport =
      FxPageViews.of(profile, language, options).paged(base)

    def attach(view: FxDocumentView): FxPagedView =
      val root      = column(view)
      val following = FxPageViews.attach(view)
      new FxPagedView:
        def pageCount: Int                               = root.fold(0)(_.pageCount)
        def pageOfNode(nodeId: NodeId): Option[Int]      = root.flatMap(_.pageOfNode(nodeId))
        def zoom: Double                                 = view.zoom
        def setZoom(value: Double): Unit                 = view.setZoom(value)
        def onLayout(listener: () => Unit): Subscription =
          root.fold(Subscription.cancelled)(_.onLayout(listener))
        override def print: Option[Window => Either[String, Boolean]] =
          root.map(column => FxPagePrinter.ask(column, _))
        def dispose(): Unit = following.dispose()

    override def prints: Boolean = true

    override def attachFlow(view: FxDocumentView): Subscription = FxPageViews.attachFlow(view)

/** A section break's line in the flow view: dashes on both sides of its name. */
final class FxSectionLine(initial: String, color: Color) extends HBox:

  private val name = new Label(initial)
  name.setStyle("-fx-font-size: 0.85em;")
  FxLabels.color(name, color)
  name.setPadding(new Insets(0, 6, 0, 6))

  private def dashes(): Region =
    val line = new Region()
    line.setMinHeight(1)
    line.setPrefHeight(1)
    line.setMaxHeight(1)
    line.setBorder(
      new Border(
        new BorderStroke(
          color,
          BorderStrokeStyle.DASHED,
          CornerRadii.EMPTY,
          new BorderWidths(1, 0, 0, 0)
        )
      )
    )
    HBox.setHgrow(line, Priority.ALWAYS)
    line

  getStyleClass.add("ember-fx-section-line")
  setAlignment(Pos.CENTER)
  setPadding(new Insets(4, 0, 4, 0))
  getChildren.setAll(dashes(), name, dashes())

  /** The name shown. */
  def text: String = name.getText

  def setText(value: String): Unit = if name.getText != value then name.setText(value)
