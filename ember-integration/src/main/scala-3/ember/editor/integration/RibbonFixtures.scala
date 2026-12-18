package ember.editor.integration

import ember.editor.actions.*
import ember.editor.autocorrect.{AutoCorrect, AutoCorrectAddition, AutoCorrectSettings}
import ember.editor.browserreview.BrowserReview
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.icons.EmberIcons
import ember.editor.image.*
import ember.editor.input.WriteIntent
import ember.editor.link.LinkNode
import ember.editor.page.PageViews
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.review.Review
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.ribbon.*
import ember.editor.richtext.{Flow, ParagraphNode, RichText}
import ember.editor.section.HeaderFooterNode
import ember.editor.table.{TableCellNode, TableCommands, TableNode, TableSize, Tables}
import ember.editor.templates.TemplateAddition
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.scalajs.js.annotation.{JSExport, JSExportTopLevel}

/** The ribbon (RB3 of docs/RIBBON-PLAN.md) for `ribbon.spec.mjs`: the Word profile's editor with
  * every addition of the demos under it, over a document of a sentence, a table of two by two and a
  * picture, the same one the JavaFX tests have, and what the tests read back. Only for tests.
  */
@JSExportTopLevel("ribbonFixtures")
object RibbonFixtures:

  private var editor: DocumentEditor = null
  private val media                  = MediaUrlPolicy(schemes = Set("https", "data"))

  // A grey PNG of one pixel.
  private val Picture =
    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYGD4DwABBAEAX+XDSwAAAABJRU5ErkJggg=="

  private def ribbon: EditorRibbon   = EditorRibbon.of(editor).get
  private def session: EditorSession = editor.session

  /** Mounts the editor. `tab` and `collapsed` are the state the ribbon starts with. */
  @JSExport
  def mount(
      container: dom.Element,
      language: String = "de",
      theme: String = "light",
      tab: String = "home",
      collapsed: Boolean = false
  ): String =
    dispose()
    val options = DocumentEditorOptions(
      text = ActionText.forLanguage(language),
      view = DocumentViewOption.Page,
      pages = Some(PageViews.pages()),
      name = "Dokument",
      profile = new DocumentProfile(media = media, additions = Vector(Review.addition())),
      additions = Vector(
        PageActions,
        HeaderFooterActions,
        ReferenceActions,
        MailingsActions,
        new BrowserReview(),
        new CompareAddition(DocumentVersions.asOpened()),
        new ProtectAddition(),
        new AutoCorrectAddition(new AutoCorrect(AutoCorrectSettings(language = "de-DE"))),
        new TemplateAddition(),
        EditorRibbon.addition(
          RibbonOptions()
            .withIcons(EmberIcons)
            .withTheme(RibbonTheme.values.find(_.key == theme).getOrElse(RibbonTheme.Light))
            .withState(new RibbonState(tab = Some(tab), collapsed = collapsed))
        )
      )
    )
    DocumentEditor.mount(container, None, options) match
      case Left(error)    => error
      case Right(mounted) =>
        editor = mounted
        fill()
        ""

  private def fill(): Unit =
    val first = session.document.inDocumentOrder.collectFirst { case p: ParagraphNode => p.id }.get
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session.dispatch(RichText.InsertText, "Ein Satz hier.")
    session.dispatch(RichText.InsertParagraph, ())
    session.dispatch(TableCommands.InsertTable, TableSize(2, 2, header = false))
    val last =
      session.document.inDocumentOrder.collect { case p: ParagraphNode => p.id }.toVector.last
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(last, 0))): Unit)
    session.dispatch(
      ImageCommands.InsertImage,
      ImageNode(
        NodeId("picture"),
        MediaReference(media.parse(Picture).toOption.get),
        "Ein Bild",
        width = Some(PositivePixels(120)),
        height = Some(PositivePixels(80))
      )
    )
    caret(0, 0): Unit

  @JSExport
  def dispose(): Unit =
    if editor != null then editor.dispose()
    editor = null

  /** Puts the focus into the document, at the session's selection. */
  @JSExport
  def focus(): Unit = editor.focus()

  /** Selects a part of the first paragraph's text. */
  @JSExport
  def caret(from: Int, to: Int): Boolean =
    val document = session.document
    val first    = document.inDocumentOrder.collectFirst { case p: ParagraphNode => p.id }.get
    val runs     = Flow
      .runs(document, first)
      .flatMap(document.node)
      .collect { case run: TextNode => run }
      .toVector
    def at(offset: Int): Point =
      val starts = runs.scanLeft(0)(_ + _.text.length)
      val run    = math.max(0, starts.lastIndexWhere(_ < math.max(1, offset)))
      Point.textBefore(runs(run).id, offset - starts(run))
    show(RangeSelection(at(from), at(to)))

  // In the session, and where the focus is in the document also in the browser.
  private def show(selection: Selection): Boolean =
    session.update(_.select(selection): Unit).isRight && {
      if editor.selection.scope.focusWithin then
        editor.selection.write(session.selection, WriteIntent.Explicit): Unit
      true
    }

  /** Puts the caret into the table's first cell. */
  @JSExport
  def caretInTable(): Boolean =
    val document = session.document
    val cell     = document.inDocumentOrder.collectFirst { case cell: TableCellNode => cell.id }.get
    show(RangeSelection.caret(Flow.firstCaret(document, document.childrenOf(cell).head).get))

  private def picture: Option[ImageNode] =
    session.document.inDocumentOrder.collectFirst { case image: ImageNode => image }

  @JSExport
  def selectPicture(): Boolean = show(NodeSelection(Set(picture.get.id)))

  /** What is selected: `caret`, `range` or `picture`. */
  @JSExport
  def selected(): String = session.selection match
    case Some(range: RangeSelection) =>
      if range.isCollapsed then "caret" else "range"
    case Some(nodes: NodeSelection) if picture.exists(p => nodes.nodes == Set(p.id)) => "picture"
    case other => other.toString

  @JSExport
  def text(): String =
    session.document.inDocumentOrder.collect { case text: TextNode => text.text }.mkString

  /** The Ember JSON of the document. */
  @JSExport
  def json(): String = editor.json

  @JSExport
  def tables(): Int = session.document.inDocumentOrder.count(_.isInstanceOf[TableNode])

  @JSExport
  def pictures(): Int = session.document.inDocumentOrder.count(_.isInstanceOf[ImageNode])

  /** Whether the caret is in a header or a footer. */
  @JSExport
  def inHeader(): Boolean = session.selection.exists {
    case range: RangeSelection =>
      val document = session.document
      document
        .node(Flow.storyOfPoint(document, range.focus))
        .exists(_.isInstanceOf[HeaderFooterNode])
    case _ => false
  }

  /** A table of two by two at the caret, which is in its first cell then. */
  @JSExport
  def insertTable(): Boolean =
    session
      .dispatch(TableCommands.InsertTable, TableSize(2, 2, header = false))
      .exists(_.result == CommandResult.Handled) && show(session.selection.get)

  /** The links: the address, the screen tip and the text of each. */
  @JSExport
  def links(): js.Array[String] =
    val document = session.document
    document.inDocumentOrder.collect { case link: LinkNode =>
      val shown = link.children.flatMap(document.node).collect { case run: TextNode => run.text }
      s"${link.url.value}|${link.title.getOrElse("")}|${shown.mkString}"
    }.toJSArray

  /** The pictures: the alternative text and the address of each. */
  @JSExport
  def pictureTexts(): js.Array[String] =
    session.document.inDocumentOrder.collect { case image: ImageNode =>
      s"${image.alt}|${image.src.value}"
    }.toJSArray

  /** The tables, each as its rows by its columns: the body's, then those of headers and footers. */
  @JSExport
  def shapes(): js.Array[String] =
    val document = session.document
    (document.inDocumentOrder ++ document.inHeadOrder)
      .collect { case table: TableNode => Tables.grid(document, table.id) }
      .flatten
      .map(grid => s"${grid.rowCount}x${grid.columns}")
      .toJSArray

  // -------------------------------------------------------------------------------------------
  // The ribbon
  // -------------------------------------------------------------------------------------------

  @JSExport
  def selectTab(id: String): Unit = ribbon.select(id)

  /** The tabs in the strip. */
  @JSExport
  def tabs(): js.Array[String] = ribbon.model.strip.map(_.id).toJSArray

  @JSExport
  def selectedTab(): String = ribbon.model.selected.fold("")(_.id)

  @JSExport
  def collapsed(): Boolean = ribbon.collapsed

  /** The layouts shown, by group: an index, -1 for a collapsed group. */
  @JSExport
  def layouts(): js.Array[Int] = ribbon.layouts.map(_._2).toJSArray

  /** The layouts the solver gives at `width` for the widths the ribbon measured. */
  @JSExport
  def solved(width: Double): js.Array[Int] =
    val tab = ribbon.model.selected.get
    tab.groups
      .zip(RibbonScaling.solve(ribbon.widths, tab.order, 0, width))
      .map((group, at) => if at == group.layouts.size then -1 else at)
      .toJSArray

  /** The measured widths by group and layout, the collapsed button's last. */
  @JSExport
  def widths(): js.Array[js.Array[Double]] = ribbon.widths.map(_.toJSArray).toJSArray

  /** Where typing key tips stands: `idle`, `tabs` or `controls`. */
  @JSExport
  def keyTips(): String = ribbon.keyTips match
    case KeyTipState.Idle           => "idle"
    case KeyTipState.Tabs(_)        => "tabs"
    case KeyTipState.Controls(_, _) => "controls"

  @JSExport
  def message(): String = ribbon.message

  /** Reads the states again `count` times, as after a change of the selection. */
  @JSExport
  def refresh(count: Int): Unit = (1 to count).foreach(_ => ribbon.refresh())
