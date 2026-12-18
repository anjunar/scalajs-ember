package ember.editor.handles

import ember.editor.actions.ActionText
import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, PictureCrop, PictureRotation, ProfileAddition}
import ember.editor.format.{ColumnWidths, DefaultTemplate, HeightRule, NumberFormat, RowHeight}
import ember.editor.history.{History, HistoryCommands}
import ember.editor.image.{ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.layout.*
import ember.editor.review.{Review, ReviewCommands}
import ember.editor.richtext.*
import ember.editor.section.*
import ember.editor.table.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

/** The gestures as edits of a Word document (WL11): one step of history each, the review's say, the
  * floating picture's new place and paragraph, the table's handles, the commands and the context
  * menus.
  */
final class HandleEditsSpec extends AnyFunSuite with Matchers:

  private val pages = ProfileAddition(
    "pages",
    generator => Vector(SectionExtension(generator)),
    SectionJsonCodecs.json,
    SectionHtml.html
  )

  private def px(value: Double): Length = Length.ofUnits(value, Length.PerPixel).get

  private val floating = Floating(
    FloatAxis(FloatFrom.Margin, px(40)),
    FloatAxis(FloatFrom.Paragraph, px(10)),
    FloatWrap.Square
  )

  private final class Fixture(tracking: Boolean = false):
    private val root      = NodeId("root")
    private val head      = NodeId("head")
    private val generator = NodeIdGenerator.sequential("g")
    val history           = new History()
    private val additions = Vector(pages) ++ Option.when(tracking)(Review.addition())
    private val resolved  = ExtensionResolver
      .resolve(
        new DocumentProfile(additions = additions).extensions(generator) :+ history :+
          new ClipboardExtension(generator)
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    private def picture(id: String, width: Int, height: Int, format: FormatSet) = ImageNode(
      NodeId(id),
      MediaReference(MediaUrlPolicy.default.parse(s"media/$id.png").toOption.get, None),
      id,
      None,
      PositivePixels.parse(width),
      PositivePixels.parse(height),
      format
    )
    private def paragraph(name: String, more: String*) = Vector(
      ParagraphNode(NodeId(name), (NodeId(s"$name-t") +: more.map(NodeId(_))).toVector),
      TextNode(NodeId(s"$name-t"), s"Text $name")
    )
    private def cell(name: String) = Vector(
      TableCellNode(NodeId(name), Vector(NodeId(s"$name-p"))),
      ParagraphNode(NodeId(s"$name-p"), Vector(NodeId(s"$name-t"))),
      TextNode(NodeId(s"$name-t"), name)
    )
    private val table = Vector(
      TableNode(NodeId("t"), Vector(NodeId("r0"), NodeId("r1")), header = false),
      TableRowNode(NodeId("r0"), Vector(NodeId("c00"), NodeId("c01"))),
      TableRowNode(NodeId("r1"), Vector(NodeId("c10"), NodeId("c11")))
    ) ++ Vector("c00", "c01", "c10", "c11").flatMap(cell)
    private val nodes = paragraph("p0", "float") ++ paragraph("p1", "inline") ++ table ++
      paragraph("p2") ++ Vector(
        picture("float", 160, 80, FormatSet.empty + floating),
        picture("inline", 120, 80, FormatSet.empty)
      )
    private val template = DefaultTemplate.nodes
    private val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, Vector("p0", "p1", "t", "p2").map(NodeId(_))) +: nodes) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session: EditorSession = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = (_: EditorError) => ()))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    if tracking then
      session.dispatch(ReviewCommands.SetTracking, true).fold(e => fail(e.render), identity): Unit
    val pictures = new PictureEdits(session)
    val tables   = new TableEdits(session)

    def image(id: String): ImageNode = pictures.picture(NodeId(id)).get
    def undo(): Unit                 =
      session.dispatch(HistoryCommands.Undo).fold(e => fail(e.render), identity): Unit
    def parentOf(id: String): Option[NodeId] = session.document.parentOf(NodeId(id))

    // A page of 800 by 1000 pixels, margins of 100, the four blocks 100 pixels high each.
    val geometry = PageGeometry(800, 1000, 100, 100, 100, 100)
    val layout   = PageLayout(
      Vector(
        Page(
          0,
          1,
          NumberFormat.Decimal,
          0,
          geometry,
          Vector(
            Region(
              0,
              0,
              800,
              Vector(
                Column(
                  ColumnBox(0, 600),
                  Vector("p0", "p1", "t", "p2").zipWithIndex.map((block, index) =>
                    Fragment(NodeId(block), 0, 0, None, index * 100.0, 100)
                  )
                )
              )
            )
          )
        )
      ),
      Vector.empty,
      Vector("p0", "p1", "t", "p2").map(NodeId(_))
    )

  test("a resize is one step of history, and a floating picture keeps its far side") {
    val f      = new Fixture()
    val before = f.image("inline")
    val change = PictureFrame.of(before).get.resized(Handle.BottomEnd, 30, 0, keepRatio = true)
    f.pictures.frame(NodeId("inline"), change, "picture-resize") shouldBe Right(())
    f.image("inline").width.map(_.value) shouldBe Some(141)
    f.session.selection shouldBe Some(NodeSelection(Set(NodeId("inline"))))
    f.undo()
    f.image("inline") shouldBe before
    val start =
      PictureFrame.of(f.image("float")).get.resized(Handle.Start, -20, 0, keepRatio = false)
    f.pictures.frame(NodeId("float"), start, "picture-resize") shouldBe Right(())
    val moved = f.image("float").format.get(Floating).get
    Px.of(moved.horizontal.offset) shouldBe 20.0 +- 0.01
    Px.of(moved.vertical.offset) shouldBe 10.0 +- 0.01
  }

  test("turning, cropping and resetting write the picture's properties, each one step") {
    val f  = new Fixture()
    val id = NodeId("inline")
    f.pictures.turnBy(id, 90) shouldBe Right(())
    f.pictures.turnBy(id, 90) shouldBe Right(())
    f.image("inline").format.get(PictureRotation).map(_.degrees) shouldBe Some(180.0)
    f.undo()
    f.image("inline").format.get(PictureRotation).map(_.degrees) shouldBe Some(90.0)
    val crop = PictureFrame.of(f.image("inline")).get.cropped(Handle.Start, 30, 0)
    f.pictures.frame(id, crop, "picture-crop") shouldBe Right(())
    f.image("inline").format.get(PictureCrop) shouldBe PictureCrop.of(25000, 0, 0, 0)
    f.image("inline").width.map(_.value) shouldBe Some(90)
    f.pictures.reset(id, None) shouldBe Right(())
    f.image("inline").width.map(_.value) shouldBe Some(120)
    f.image("inline").format.get(PictureRotation) shouldBe None
    f.image("inline").format.get(PictureCrop) shouldBe None
    f.pictures.reset(id, Some((300, 200))) shouldBe Right(())
    f.image("inline").height.map(_.value) shouldBe Some(200)
  }

  test("a floating picture moves by the keys and snaps to the margins when dropped") {
    val f  = new Fixture()
    val id = NodeId("float")
    FloatPlacement.boxOf(f.session.document, f.layout, id).map(_._2) shouldBe
      Some(FloatBox(id, 140, 110, 160, 80, 0, behind = false))
    f.pictures.nudge(id, f.layout, 8, 0) shouldBe Right(())
    Px.of(f.image("float").format.get(Floating).get.horizontal.offset) shouldBe 48.0 +- 0.01
    f.pictures.drop(id, f.layout, 0, 103, 140) shouldBe Right(())
    val snapped = f.image("float").format.get(Floating).get
    snapped.horizontal shouldBe FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Start))
    Px.of(snapped.vertical.offset) shouldBe 40.0 +- 0.01
    f.pictures.drop(id, f.layout, 0, 320, 140) shouldBe Right(())
    f.image("float").format.get(Floating).get.horizontal shouldBe
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center))
    f.pictures.drop(id, f.layout, 0, 700 - 160 + 2, 140) shouldBe Right(())
    f.image("float").format.get(Floating).get.horizontal.align shouldBe Some(FloatAlign.End)
  }

  test("a floating picture dropped beside another paragraph moves into it, in one step") {
    val f  = new Fixture()
    val id = NodeId("float")
    f.pictures.drop(id, f.layout, 0, 200, 415) shouldBe Right(())
    f.parentOf("float") shouldBe Some(NodeId("p2"))
    val placed = f.image("float").format.get(Floating).get
    placed.vertical.from shouldBe FloatFrom.Paragraph
    Px.of(placed.vertical.offset) shouldBe 15.0 +- 0.01
    Px.of(placed.horizontal.offset) shouldBe 100.0 +- 0.01
    f.undo()
    f.parentOf("float") shouldBe Some(NodeId("p0"))
    f.image("float").format.get(Floating) shouldBe Some(floating)
  }

  test(
    "while the review records, a dropped picture keeps its paragraph and its place is measured from it"
  ) {
    val f  = new Fixture(tracking = true)
    val id = NodeId("float")
    f.pictures.drop(id, f.layout, 0, 200, 415) shouldBe Right(())
    f.parentOf("float") shouldBe Some(NodeId("p0"))
    Px.of(f.image("float").format.get(Floating).get.vertical.offset) shouldBe 315.0 +- 0.01
  }

  test(
    "while the review records, a turn is recorded and a resize, which it cannot record, refused"
  ) {
    val f      = new Fixture(tracking = true)
    val before = f.image("inline")
    val change = PictureFrame.of(before).get.resized(Handle.End, 40, 0, keepRatio = false)
    f.pictures.frame(NodeId("inline"), change, "picture-resize").isLeft shouldBe true
    f.image("inline") shouldBe before
    f.pictures.turnBy(NodeId("inline"), 90) shouldBe Right(())
    f.image("inline").format.get(PictureRotation).map(_.degrees) shouldBe Some(90.0)
    f.image("inline").format.properties.size shouldBe 2
  }

  test(
    "the table's handles: a row's height, the whole size, a row and a column inserted, selected"
  ) {
    val f     = new Fixture()
    val table = NodeId("t")
    f.tables.rowHeight(table, 1, 40.4) shouldBe Right(())
    f.session.document
      .node(NodeId("r1"))
      .collect { case row: TableRowNode =>
        row.format.get(RowHeight)
      }
      .flatten shouldBe Some(RowHeight(px(40), HeightRule.AtLeast))
    f.undo()
    f.session.document
      .node(NodeId("r1"))
      .collect { case row: TableRowNode =>
        row.format.get(RowHeight)
      }
      .flatten shouldBe None
    f.tables.resize(table, Vector(100, 200), 450, Vector(20, 30), 100) shouldBe Right(())
    val grid = f.tables.grid(table).get
    grid.table.format.get(ColumnWidths).map(_.widths.map(Px.of(_).round)) shouldBe Some(
      Vector(150, 300)
    )
    grid.rows.map(_.format.get(RowHeight).map(height => Px.of(height.height).round)) shouldBe
      Vector(Some(40), Some(60))
    f.undo()
    f.tables.grid(table).get.table.format.get(ColumnWidths) shouldBe None
    f.tables.insertRow(table, 0, RowPosition.Below) shouldBe Right(())
    f.tables.grid(table).get.rowCount shouldBe 3
    f.tables.insertColumn(table, 1, ColumnPosition.After) shouldBe Right(())
    f.tables.grid(table).get.columns shouldBe 3
    f.tables.select(table) shouldBe Right(())
    f.session.selection.collect { case cells: TableSelection => cells.table } shouldBe Some(table)
    f.tables.move(table, None) shouldBe Right(())
    f.session.document.childrenOf(f.session.document.rootId).last shouldBe table
    f.undo()
    f.session.document.childrenOf(f.session.document.rootId)(2) shouldBe table
  }

  test("Escape leaves a picture: the caret after it, in its paragraph") {
    val f = new Fixture()
    f.session.update(_.select(NodeSelection(Set(NodeId("inline")))): Unit).isRight shouldBe true
    f.pictures.leave(NodeId("inline")) shouldBe Right(())
    f.session.selection shouldBe Some(RangeSelection.caret(Point.childrenAfter(NodeId("p1"), 2)))
    f.pictures.leave(NodeId("nothing")).isLeft shouldBe true
  }

  test("the commands turn, crop and reset the selected picture, and select the table") {
    val f     = new Fixture()
    val items = HandleActions.items(f.session, ActionText.German, () => true)
    items.map(_.id) shouldBe HandleActions.ids
    items.map(_.label).take(2) shouldBe Vector("Zuschneiden", "Rechts drehen 90°")
    def action(id: String) = items.collectFirst {
      case item: ToolbarAction if item.id == id => item
    }.get
    action("image-rotate-right").state().enabled shouldBe false
    f.session.update(_.select(NodeSelection(Set(NodeId("inline")))): Unit)
    action("image-rotate-right").activate() shouldBe Right(())
    f.image("inline").format.get(PictureRotation).map(_.degrees) shouldBe Some(90.0)
    action("image-rotate-left").activate() shouldBe Right(())
    f.image("inline").format.get(PictureRotation) shouldBe None
    action("image-crop").activate() shouldBe Right(())
    HandleState.of(f.session).cropping shouldBe Some(NodeId("inline"))
    action("image-crop").state().pressed shouldBe Some("true")
    action("image-crop").activate() shouldBe Right(())
    HandleState.of(f.session).cropping shouldBe None
    action("table-select").state().enabled shouldBe false
    f.session.update(_.select(RangeSelection.caret(Point.textBefore(NodeId("c10-t"), 0))): Unit)
    action("table-select").activate() shouldBe Right(())
    f.session.selection.collect { case cells: TableSelection => cells.table } shouldBe Some(
      NodeId("t")
    )
  }

  test("a context menu runs the items of its ids and leaves out what the editor does not have") {
    var opened = Vector.empty[String]
    var chosen = Vector.empty[String]
    val items  = Vector[ToolbarItem](
      ToolbarAction("image-crop", "Crop", () => CommandState(true, Some("true")), () => Right(())),
      ToolbarDialog(
        "alt-text",
        "Alt text",
        () => CommandState(true),
        () => Left(ToolbarFailure("x"))
      ),
      ToolbarChoice[String](
        "wrap-text",
        "Wrap",
        Vector(ToolbarOption("inline", "In line"), ToolbarOption("square", "Square")),
        () => ValueState(true, Some("square")),
        value =>
          chosen :+= value
          Right(())
      )
    )
    val menu = ContextMenus.entries(
      ContextMenus.picture,
      items,
      id =>
        opened :+= id
        Right(())
    )
    menu.map(_.id) shouldBe Vector("image-crop", "-", "wrap-text", "-", "alt-text")
    menu.head.checked shouldBe true
    menu(2).children.map(entry => (entry.label, entry.checked)) shouldBe
      Vector(("In line", false), ("Square", true))
    menu(2).children.head.run() shouldBe Right(())
    chosen shouldBe Vector("inline")
    menu.last.run() shouldBe Right(())
    opened shouldBe Vector("alt-text")
  }
