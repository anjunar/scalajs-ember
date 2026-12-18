package ember.editor.integration

import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.browserhandles.BrowserHandles
import ember.editor.core.*
import ember.editor.document.Pictures
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.format.{DefaultTemplate, RowHeight}
import ember.editor.image.{ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.input.WriteIntent
import ember.editor.json.DocumentJson
import ember.editor.layout.Pages
import ember.editor.page.{PageView, PageViews}
import ember.editor.pageactions.PageActions
import ember.editor.richtext.ParagraphNode
import ember.editor.section.*
import ember.editor.table.*
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.annotation.{JSExport, JSExportTopLevel}

/** The handles of pictures and tables (WL11 of docs/WORD-LEVEL-PLAN.md) for `handles.spec.mjs`: the
  * Word editor on pages with `BrowserHandles`, over a document of a floating picture, an inline
  * one, a table of two rows and two columns and a few paragraphs, and what the tests read back.
  * Only for tests, never published.
  */
@JSExportTopLevel("handleFixtures")
object HandleFixtures:

  private var editor: DocumentEditor = null
  private var errors                 = Vector.empty[String]

  private def px(value: Double): Length = Length.ofUnits(value, Length.PerPixel).get

  /** Mounts the editor in `language` (`de` or `en`) over the document of the handles at `zoom`, on
    * pages or, with `flow`, on the continuous surface.
    */
  @JSExport
  def mount(
      container: dom.Element,
      language: String,
      zoom: Double = 1.0,
      flow: Boolean = false
  ): String =
    dispose()
    errors = Vector.empty
    val options = DocumentEditorOptions(
      text = ActionText.forLanguage(language),
      view = if flow then DocumentViewOption.Flow else DocumentViewOption.Page,
      pages = Some(PageViews.pages()),
      additions = Vector(PageActions, new BrowserHandles()),
      name = "Dokument"
    )
    val profile  = Pages.profile(options.profile)
    val resolved =
      ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("s"))) match
        case Right(value) => value
        case Left(found)  => return found.map(_.render).mkString("; ")
    val source = document(resolved.schema).flatMap(built =>
      DocumentJson.encodeToString(built, profile.json).left.map(_.toString)
    )
    source match
      case Left(error) => error
      case Right(json) =>
        DocumentEditor.mount(container, Some(json), options) match
          case Right(mounted) =>
            editor = mounted
            if zoom != 1.0 then editor.setZoom(zoom)
            ""
          case Left(error) => error

  private def document(schema: Schema): Either[String, Document] =
    val root                                                            = NodeId("root")
    val head                                                            = NodeId("head")
    def picture(id: String, width: Int, height: Int, format: FormatSet) = ImageNode(
      NodeId(id),
      MediaReference(MediaUrlPolicy.default.parse("/media/assets/fixture.png").toOption.get, None),
      s"Bild $id",
      None,
      PositivePixels.parse(width),
      PositivePixels.parse(height),
      format
    )
    def paragraph(name: String, text: String, more: String*) = Vector(
      ParagraphNode(NodeId(name), (NodeId(s"$name-t") +: more.map(NodeId(_))).toVector),
      TextNode(NodeId(s"$name-t"), text)
    )
    def cell(name: String) = Vector(
      TableCellNode(NodeId(name), Vector(NodeId(s"$name-p"))),
      ParagraphNode(NodeId(s"$name-p"), Vector(NodeId(s"$name-t"))),
      TextNode(NodeId(s"$name-t"), s"Zelle $name")
    )
    val floating = Floating(
      FloatAxis(FloatFrom.Margin, px(40)),
      FloatAxis(FloatFrom.Paragraph, px(10)),
      FloatWrap.Square
    )
    val table = Vector(
      TableNode(NodeId("t"), Vector(NodeId("r0"), NodeId("r1")), header = false),
      TableRowNode(NodeId("r0"), Vector(NodeId("c00"), NodeId("c01"))),
      TableRowNode(NodeId("r1"), Vector(NodeId("c10"), NodeId("c11")))
    ) ++ Vector("c00", "c01", "c10", "c11").flatMap(cell)
    val prose = "Ein Absatz mit etwas Text, der eine Zeile füllt und weiterläuft. " * 4
    val nodes =
      paragraph("p0", prose, "float") ++ paragraph("p1", "Ein Bild in der Zeile: ", "inline") ++
        table ++ paragraph("p2", prose) ++ paragraph("p3", prose) ++ Vector(
          picture("float", 160, 80, FormatSet.empty + floating),
          picture("inline", 120, 80, FormatSet.empty)
        )
    val template = DefaultTemplate.nodes
    Document
      .build(
        schema,
        root,
        (RootNode(root, Vector("p0", "p1", "t", "p2", "p3").map(NodeId(_))) +: nodes) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .left
      .map(_.map(_.render).mkString("; "))

  @JSExport
  def dispose(): Unit =
    if editor != null then editor.dispose()
    editor = null

  @JSExport
  def focus(): Unit = editor.focus()

  @JSExport
  def errorList(): js.Array[String] = js.Array(errors*)

  /** Selects a picture as a node. */
  @JSExport
  def selectPicture(id: String): Boolean =
    editor.session.update(_.select(NodeSelection(Set(NodeId(id)))): Unit).isRight &&
      editor.selection.write(editor.session.selection, WriteIntent.Explicit) != null

  /** The selected nodes, or the kind of the selection. */
  @JSExport
  def selection(): String = editor.session.selection match
    case Some(NodeSelection(ids))          => ids.map(_.value).toVector.sorted.mkString(",")
    case Some(TableSelection(table, _, _)) => s"table:${table.value}"
    case Some(_: RangeSelection)           => "range"
    case _                                 => ""

  /** A picture as the model has it: its size, turn and crop, and where it floats. */
  @JSExport
  def picture(id: String): js.Dictionary[Any] =
    val document = editor.session.document
    document.node(NodeId(id)) match
      case Some(image: ImageNode) =>
        val float                       = image.format.get(Floating)
        def axis(of: Option[FloatAxis]) = of.fold[js.Any](null)(axis =>
          js.Dictionary[Any](
            "from"   -> axis.from.toString,
            "offset" -> math.round(axis.offset.toEmu.toDouble / Length.PerPixel * 10) / 10.0,
            "align"  -> axis.align.fold("")(_.toString)
          )
        )
        js.Dictionary[Any](
          "width"   -> image.width.fold(-1)(_.value),
          "height"  -> image.height.fold(-1)(_.value),
          "degrees" -> Pictures.degrees(image),
          "crop"    -> Pictures
            .crop(image)
            .fold[js.Any](null)(crop => js.Array(crop.left, crop.top, crop.right, crop.bottom)),
          "horizontal" -> axis(float.map(_.horizontal)),
          "vertical"   -> axis(float.map(_.vertical)),
          "block"      -> document.ancestorsOf(image.id).headOption.fold("")(_.value)
        )
      case _ => null

  /** The blocks of the body, by id. */
  @JSExport
  def blocks(): js.Array[String] =
    val document = editor.session.document
    js.Array(document.childrenOf(document.rootId).map(_.value)*)

  /** The table's rows, each with its least height in pixels or -1, and its cells' count. */
  @JSExport
  def rows(): js.Array[js.Array[Int]] =
    val document = editor.session.document
    js.Array(
      Tables
        .grid(document, NodeId("t"))
        .fold(Vector.empty)(grid =>
          grid.rows.map { row =>
            val height = row.format
              .get(RowHeight)
              .fold(-1)(found => math.round(found.height.toEmu.toDouble / Length.PerPixel).toInt)
            js.Array(height, document.childrenOf(row.id).length)
          }
        )*
    )

  /** The width of each column of the table in pixels, as its format has them. */
  @JSExport
  def columns(): js.Array[Int] =
    val document = editor.session.document
    js.Array(
      Tables
        .grid(document, NodeId("t"))
        .flatMap(grid => grid.table.format.get(ember.editor.format.ColumnWidths))
        .fold(Vector.empty)(
          _.widths.map(width => math.round(width.toEmu.toDouble / Length.PerPixel).toInt)
        )*
    )

  /** Undoes the last step. */
  @JSExport
  def undo(): Boolean = editor.history.undo().exists(identity)

  /** The number of pages. */
  @JSExport
  def pageCount(): Int = editor.pages.fold(-1)(_.pageCount)

  /** Whether the editor shows pages, not the continuous surface. */
  @JSExport
  def showsPages(): Boolean = editor.showsPages

  /** The page's zoom. */
  @JSExport
  def zoom(): Double = editor.zoom

  /** Whether the page view has laid out the document since its last change. */
  @JSExport
  def composing(): Boolean =
    editor.pages.collect { case view: PageView => view.isComposing }.getOrElse(false)

  /** What the editor announced last, for a screen reader. */
  @JSExport
  def announced(): String =
    Option(dom.document.querySelector("[aria-live]")).fold("")(_.textContent)

  /** Shows a dialog by its command id, as the context menu does. */
  @JSExport
  def showDialog(id: String): Boolean = editor.showDialog(id).isRight
