package ember.editor.fxhandles

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, Pictures}
import ember.editor.format.{ColumnWidths, DefaultTemplate, RowHeight}
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxpage.FxPageViews
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.handles.MenuEntry
import ember.editor.image.{ImageNode, MediaReference, MediaUrl, MediaUrlPolicy, PositivePixels}
import ember.editor.json.DocumentJson
import ember.editor.pageactions.PageActions
import ember.editor.richtext.ParagraphNode
import ember.editor.section.*
import ember.editor.table.*
import javafx.event.{Event, EventType}
import javafx.geometry.Point2D
import javafx.scene.Node
import javafx.scene.control.{ContextMenu, MenuItem}
import javafx.scene.input.{ContextMenuEvent, KeyCode, KeyEvent, MouseButton, MouseEvent}
import javafx.stage.{Stage, Window}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import scala.jdk.CollectionConverters.*

/** The handles of pictures and tables in the JavaFX document editor (WL11): the twin of the
  * browser's `handles.spec.mjs`, over the same document, with the pointer's events fired at the
  * view's content.
  */
final class FxHandlesSpec extends AnyFunSuite with Matchers:

  import FxHandlesSpec.*

  test("a click on a picture selects it and shows its frame, eight handles and the rotate handle") {
    Fixture() { f =>
      f.click(f.middleOf("inline"))
      f.selection shouldBe "inline"
      Vector("top-start", "top", "top-end", "end", "bottom-end", "bottom", "bottom-start", "start")
        .foreach(key => assert(f.find(s"ember-handle-resize-$key").isDefined, key))
      f.find("ember-handle-rotate") shouldBe defined
      f.fx(f.find("ember-picture-frame-inline").get.getAccessibleText) should include("Bild inline")
    }
  }

  test("a corner keeps the ratio, Shift frees it, and each drag is one step of the history") {
    Fixture() { f =>
      f.click(f.middleOf("inline"))
      // Along the diagonal; a corner keeps the ratio by the pointer's way along it (D-WL265).
      f.drag(f.handle("ember-handle-resize-bottom-end"), 60, 40)
      f.size("inline") shouldBe (180, 120)
      f.undo()
      f.size("inline") shouldBe (120, 80)
      f.click(f.middleOf("inline"))
      f.drag(f.handle("ember-handle-resize-bottom-end"), 30, 0, shift = true)
      f.size("inline") shouldBe (150, 80)
      f.drag(f.handle("ember-handle-resize-bottom"), 0, 20)
      f.size("inline") shouldBe (150, 100)
    }
  }

  test(
    "at a zoom of 150 % the handles stand on the picture and a drag is in the document's pixels"
  ) {
    Fixture() { f =>
      f.fx(f.editor.setZoom(1.5))
      f.settle()
      f.click(f.middleOf("inline"))
      val (x, y)   = f.handle("ember-handle-resize-bottom-end")
      val (cx, cy) = f.middleOf("inline")
      math.abs(x - cx - 90) should be <= 2.0
      math.abs(y - cy - 60) should be <= 2.0
      f.drag((x, y), 90, 60)
      f.size("inline") shouldBe (180, 120)
    }
  }

  test("the rotate handle turns the picture, Shift in steps of 15 degrees") {
    Fixture() { f =>
      f.click(f.middleOf("inline"))
      val (cx, cy) = f.middleOf("inline")
      val turn     = f.handle("ember-handle-rotate")
      // To the right of the middle, at its height: a quarter turn clockwise.
      f.drag(turn, cx + 80 - turn._1, cy - turn._2 + 3, shift = true)
      f.degrees("inline") shouldBe 90.0
      f.find("ember-handle-rotate") shouldBe defined
      f.drawn("inline").map(_._1) shouldBe Some(90.0)
    }
  }

  test("the keys size, turn and leave a picture without a pointer") {
    Fixture() { f =>
      f.select("inline")
      f.key(KeyCode.RIGHT, alt = true)
      f.degrees("inline") shouldBe 15.0
      f.key(KeyCode.RIGHT, shift = true)
      f.size("inline") shouldBe (128, 85)
      f.key(KeyCode.ESCAPE)
      f.selection shouldBe "range"
    }
  }

  test("crop mode shows the whole picture and crops by its handles; Enter ends it") {
    Fixture() { f =>
      f.click(f.middleOf("inline"))
      f.fx(f.editor.toolbar.button("image-crop").get.fire())
      f.settle()
      f.find("ember-picture-whole") shouldBe defined
      f.find("ember-handle-crop-end") shouldBe defined
      f.find("ember-handle-rotate") shouldBe None
      f.drag(f.handle("ember-handle-crop-end"), -30, 0)
      f.size("inline") shouldBe (90, 80)
      f.crop("inline").map(_(2)).getOrElse(0.0) should be > 0.0
      f.drawn("inline").map(_._2) shouldBe Some(true)
      f.key(KeyCode.ENTER)
      f.find("ember-handle-crop-end") shouldBe None
      f.find("ember-handle-resize-end") shouldBe defined
    }
  }

  test("Reset Picture and Size takes the turn and the crop off and gives the image's own size") {
    Fixture() { f =>
      f.click(f.middleOf("inline"))
      f.key(KeyCode.RIGHT, alt = true)
      f.fx(f.editor.toolbar.button("image-crop").get.fire())
      f.settle()
      f.drag(f.handle("ember-handle-crop-end"), -20, 0)
      f.key(KeyCode.ENTER)
      f.degrees("inline") shouldBe 15.0
      f.crop("inline") shouldBe defined
      f.fx(f.editor.toolbar.button("image-reset-size").get.fire())
      f.settle()
      f.size("inline") shouldBe (240, 160)
      f.degrees("inline") shouldBe 0.0
      f.crop("inline") shouldBe None
    }
  }

  test("a floating picture is dragged over the page, and its place follows") {
    Fixture() { f =>
      val before = f.floatOffsets("float")
      val (x, y) = f.middleOf("float")
      f.drag((x, y), 50, 30)
      f.selection shouldBe "float"
      val after = f.floatOffsets("float")
      math.abs(after._1 - before._1 - 50) should be <= 7.0
      math.abs(after._2 - before._2 - 30) should be <= 7.0
      f.undo()
      f.floatOffsets("float") shouldBe before
    }
  }

  test("the table's handles: move selects, + inserts, a row's edge and the corner size it") {
    Fixture() { f =>
      val (left, top, right, bottom) = f.cellBox("c00")
      f.move((left + 10, top + 5))
      f.find("ember-handle-table-move") shouldBe defined
      f.click(f.handle("ember-handle-table-move"))
      f.selection shouldBe "table:t"
      // The "+" beside the edge between the rows.
      f.move((left - 12, bottom))
      f.find("ember-handle-insert-row") shouldBe defined
      f.click(f.handle("ember-handle-insert-row"))
      f.rows.length shouldBe 3
      // The lower edge of the first row, dragged down.
      val (_, _, _, edge) = f.cellBox("c00")
      f.drag((left + 20, edge), 0, 40)
      f.rows.head should be >= 40
      // The corner, dragged to the right.
      f.move((right - 5, edge - 5))
      f.drag(f.handle("ember-handle-table-resize"), 60, 0)
      f.columns.length shouldBe 2
    }
  }

  test("on the continuous surface too: select, resize as one step, a row's edge; no float drag") {
    Fixture(flow = true) { f =>
      f.fx(f.editor.showsPages) shouldBe false
      f.click(f.middleOf("inline"))
      f.selection shouldBe "inline"
      f.find("ember-handle-resize-bottom-end") shouldBe defined
      f.drag(f.handle("ember-handle-resize-bottom-end"), 60, 40)
      f.size("inline") shouldBe (180, 120)
      f.undo()
      f.size("inline") shouldBe (120, 80)
      // A floating picture is no page's here: it is resized and turned as any, and not dragged
      // (D-WL277).
      val before = f.floatOffsets("float")
      f.drag(f.middleOf("float"), 50, 30)
      f.floatOffsets("float") shouldBe before
      f.click(f.middleOf("float"))
      f.selection shouldBe "float"
      f.find("ember-handle-resize-bottom-end") shouldBe defined
      val (left, _, _, bottom) = f.cellBox("c00")
      f.drag((left + 20, bottom), 0, 40)
      f.rows.head should be >= 40
    }
  }

  test("the context menu of a picture and of a table, by the pointer and by Shift+F10") {
    val menus = new Recording
    Fixture(menus) { f =>
      f.contextMenu(f.middleOf("inline"))
      f.selection shouldBe "inline"
      menus.ids should contain allOf ("image-crop", "image-rotate-right", "alt-text", "wrap-text")
      menus.choose("image-rotate-right")
      f.degrees("inline") shouldBe 90.0
      val (left, top, _, _) = f.cellBox("c11")
      f.contextMenu((left + 8, top + 8))
      menus.ids should contain allOf ("insert-row-above", "delete-table", "table-properties")
      f.select("inline")
      f.key(KeyCode.F10, shift = true)
      menus.ids should contain("image-reset-size")
    }
  }

  test("JavaFX's own context menu shows the entries by their ids and runs the chosen one") {
    Fixture() { f =>
      var ran   = Vector.empty[String]
      val shown = f.fx {
        FxMenuHost.native.show(
          f.editor.editor.view.content,
          100,
          100,
          "Kontextmenü",
          Vector(
            MenuEntry("one", "Eins", run = () => { ran :+= "one"; Right(()) }),
            MenuEntry(MenuEntry.Separator, ""),
            MenuEntry("two", "Zwei", enabled = false, run = () => Right(()))
          ),
          () => ()
        )
      }
      val menu = f.fx(Window.getWindows.asScala.collectFirst { case found: ContextMenu => found })
      menu shouldBe defined
      val items = f.fx(menu.get.getItems.asScala.toVector)
      items.map(_.getId) shouldBe Vector("one", null, "two")
      f.fx(items(2).isDisable) shouldBe true
      f.fx(items.head.fire())
      ran shouldBe Vector("one")
      f.fx(shown.dispose())
    }
  }

object FxHandlesSpec:

  /** A menu host that keeps what it was asked to show. */
  final class Recording extends FxMenuHost:
    var entries = Vector.empty[MenuEntry]

    def ids: Vector[String] = entries.map(_.id)

    def choose(id: String): Unit =
      FxTestRuntime.runOnFxAndWait()(entries.find(_.id == id).get.run(): Unit)

    def show(
        owner: Node,
        x: Double,
        y: Double,
        label: String,
        entries: Vector[MenuEntry],
        back: () => Unit
    ): Subscription =
      this.entries = entries
      Subscription.cancelled

  final class Fixture(menus: FxMenuHost, flow: Boolean = false):

    var stage: Stage             = null
    var root: AbstractComponent  = null
    var editor: FxDocumentEditor = null

    private val media = MediaUrlPolicy(schemes = Set("https", "data", "file"))

    def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

    fx {
      stage = new Stage()
      root = FxRuntime.mountRootStage(stage, "Griffe", 1100, 800, show = false)(new VBox)
      val box     = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      val pages   = FxPageViews.pages()
      val profile = new DocumentProfile(media = media)
      val options = FxDocumentEditorOptions(
        text = ActionText.German,
        view = if flow then DocumentViewOption.Flow else DocumentViewOption.Page,
        profile = profile,
        pages = Some(pages),
        additions = Vector(PageActions, new FxHandles(menus))
      )
      val used     = pages.profile(profile)
      val resolved = ExtensionResolver
        .resolve(used.extensions(NodeIdGenerator.sequential("s")))
        .fold(error => throw new AssertionError(error.map(_.render)), identity)
      val json = DocumentJson
        .encodeToString(
          document(resolved.schema, media.parse(FxHandlesSpec.picture).toOption.get),
          used.json
        )
        .fold(error => throw new AssertionError(error.toString), identity)
      editor = FxDocumentEditor
        .create(Some(json), options)
        .fold(error => throw new AssertionError(error), identity)
      Runtime.mount(editor, box)
      javafx.scene.layout.VBox.setVgrow(editor.node, javafx.scene.layout.Priority.ALWAYS)
      stage.show()
    }
    settle()
    loaded()

    // The picture loads in the background, as the editor's image loader does; its box is sized by the
    // node, the drawing waits for it.
    private def loaded(): Unit =
      val until = System.currentTimeMillis + 10000
      while !fx(view.options.images(FxHandlesSpec.picture).exists(_.getProgress >= 1.0)) &&
        System.currentTimeMillis < until
      do Thread.sleep(20)
      settle()

    /** The picture as JavaFX draws it: its turn and the part of its image that shows. */
    def drawn(id: String): Option[(Double, Boolean)] = fx {
      stage.getScene.getRoot
        .lookupAll("*")
        .asScala
        .collectFirst {
          case found: ember.editor.fxdocument.FxPicture if found.image.id.value == id => found
        }
        .map(found => (found.degrees, found.shown.isDefined))
    }

    def settle(): Unit =
      fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
      fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))

    def dispose(): Unit = fx {
      root.dispose()
      stage.close()
    }

    def session: EditorSession = editor.session
    private def view           = editor.editor.view
    private def content        = view.content

    // ------------------------------------------------------------------------------------------
    // What the model holds
    // ------------------------------------------------------------------------------------------

    def selection: String = fx(session.selection match
      case Some(NodeSelection(ids))          => ids.map(_.value).toVector.sorted.mkString(",")
      case Some(TableSelection(table, _, _)) => s"table:${table.value}"
      case Some(_: RangeSelection)           => "range"
      case _                                 => "")

    private def image(id: String): ImageNode =
      fx(session.document.node(NodeId(id)).collect { case found: ImageNode => found }.get)

    def size(id: String): (Int, Int) =
      val found = image(id)
      (found.width.fold(-1)(_.value), found.height.fold(-1)(_.value))

    def degrees(id: String): Double = Pictures.degrees(image(id))

    def crop(id: String): Option[Vector[Double]] =
      Pictures
        .crop(image(id))
        .map(found => Vector(found.left, found.top, found.right, found.bottom))

    private def pixels(length: Length): Double =
      math.round(length.toEmu.toDouble / Length.PerPixel * 10) / 10.0

    def floatOffsets(id: String): (Double, Double) =
      val float = image(id).format.get(Floating).get
      (pixels(float.horizontal.offset), pixels(float.vertical.offset))

    def rows: Vector[Int] = fx {
      Tables
        .grid(session.document, NodeId("t"))
        .fold(Vector.empty)(grid =>
          grid.rows.map(row =>
            row.format.get(RowHeight).fold(-1)(found => pixels(found.height).round.toInt)
          )
        )
    }

    def columns: Vector[Int] = fx {
      Tables
        .grid(session.document, NodeId("t"))
        .flatMap(grid => grid.table.format.get(ColumnWidths))
        .fold(Vector.empty)(_.widths.map(width => pixels(width).round.toInt))
    }

    def undo(): Unit =
      fx(editor.history.undo(): Unit)
      settle()

    def select(id: String): Unit =
      fx(session.update(_.select(NodeSelection(Set(NodeId(id)))): Unit): Unit)
      fx(editor.focus())
      settle()

    // ------------------------------------------------------------------------------------------
    // Where things are, in the scene
    // ------------------------------------------------------------------------------------------

    /** The middle of a picture, in the scene. */
    def middleOf(id: String): (Double, Double) = fx {
      val box   = view.positions.atomBoundsOf(NodeId(id)).head
      val scene = content.localToScene(box.getCenterX, box.getCenterY)
      (scene.getX, scene.getY)
    }

    /** A cell's box, in the scene: left, top, right, bottom. */
    def cellBox(id: String): (Double, Double, Double, Double) = fx {
      val box  = view.positions.boundsOf(NodeId(id)).get
      val from = content.localToScene(box.getMinX, box.getMinY)
      val to   = content.localToScene(box.getMaxX, box.getMaxY)
      (from.getX, from.getY, to.getX, to.getY)
    }

    def find(id: String): Option[Node] = fx(Option(stage.getScene.getRoot.lookup(s"#$id")))

    /** The middle of a handle, in the scene. */
    def handle(id: String): (Double, Double) = fx {
      val node = stage.getScene.getRoot.lookup(s"#$id")
      assert(node != null, id)
      val box = node.localToScene(node.getBoundsInLocal)
      (box.getCenterX, box.getCenterY)
    }

    // ------------------------------------------------------------------------------------------
    // The pointer and the keys
    // ------------------------------------------------------------------------------------------

    private def mouse(
        kind: EventType[MouseEvent],
        at: (Double, Double),
        shift: Boolean = false,
        down: Boolean = false,
        still: Boolean = true
    ): Unit =
      Event.fireEvent(
        content,
        new MouseEvent(
          kind,
          at._1,
          at._2,
          at._1,
          at._2,
          if kind == MouseEvent.MOUSE_MOVED then MouseButton.NONE else MouseButton.PRIMARY,
          1,
          shift,
          false,
          false,
          false,
          down,
          false,
          false,
          false,
          false,
          still,
          null
        )
      )

    def move(at: (Double, Double)): Unit =
      fx(mouse(MouseEvent.MOUSE_MOVED, at))
      settle()

    def click(at: (Double, Double)): Unit =
      fx {
        mouse(MouseEvent.MOUSE_MOVED, at)
        mouse(MouseEvent.MOUSE_PRESSED, at, down = true)
        mouse(MouseEvent.MOUSE_RELEASED, at)
        mouse(MouseEvent.MOUSE_CLICKED, at)
      }
      settle()

    /** Presses at `from`, moves by `(dx, dy)` in four steps and lets go. */
    def drag(from: (Double, Double), dx: Double, dy: Double, shift: Boolean = false): Unit =
      fx {
        mouse(MouseEvent.MOUSE_MOVED, from)
        mouse(MouseEvent.MOUSE_PRESSED, from, shift, down = true)
        (1 to 4).foreach { step =>
          val at = (from._1 + dx * step / 4, from._2 + dy * step / 4)
          mouse(MouseEvent.MOUSE_DRAGGED, at, shift, down = true, still = false)
        }
        mouse(MouseEvent.MOUSE_RELEASED, (from._1 + dx, from._2 + dy), shift, still = false)
      }
      settle()

    def contextMenu(at: (Double, Double)): Unit =
      fx {
        Event.fireEvent(
          content,
          new ContextMenuEvent(
            ContextMenuEvent.CONTEXT_MENU_REQUESTED,
            at._1,
            at._2,
            at._1,
            at._2,
            false,
            null
          )
        )
      }
      settle()

    def key(code: KeyCode, shift: Boolean = false, alt: Boolean = false): Unit =
      fx {
        Event.fireEvent(
          content,
          new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, false, alt, false)
        )
      }
      settle()

  object Fixture:
    def apply[A](menus: FxMenuHost = FxMenuHost.native, flow: Boolean = false)(
        body: Fixture => A
    ): A =
      val made = new Fixture(menus, flow)
      try body(made)
      finally made.dispose()

  /** A picture of 240 by 160 pixels in a file of its own: JavaFX loads `file:` sources. */
  lazy val picture: String =
    val folder = Files.createTempDirectory("ember-fx-handles")
    val file   = folder.resolve("picture.png")
    val image  = new BufferedImage(240, 160, BufferedImage.TYPE_INT_RGB)
    val pen    = image.createGraphics()
    pen.setColor(new java.awt.Color(0x2b579a))
    pen.fillRect(0, 0, 240, 160)
    pen.setColor(java.awt.Color.ORANGE)
    pen.fillOval(150, 20, 60, 60)
    pen.dispose()
    ImageIO.write(image, "png", file.toFile)
    file.toFile.deleteOnExit()
    folder.toFile.deleteOnExit()
    file.toUri.toString

  private def px(value: Double): Length = Length.ofUnits(value, Length.PerPixel).get

  /** The document of the browser's tests: a floating picture, an inline one, a table of two by two.
    */
  def document(schema: Schema, source: MediaUrl): Document =
    val root                                                            = NodeId("root")
    val head                                                            = NodeId("head")
    def picture(id: String, width: Int, height: Int, format: FormatSet) = ImageNode(
      NodeId(id),
      MediaReference(source, None),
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
      .fold(error => throw new AssertionError(error.map(_.render)), identity)
