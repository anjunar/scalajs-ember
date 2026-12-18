package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.fx.*
import ember.editor.richtext.*
import ember.editor.table.*
import javafx.geometry.Pos
import javafx.scene.Parent
import javafx.scene.layout.{BorderStrokeStyle, Region, VBox}
import javafx.scene.paint.Color as FxColor
import javafx.scene.shape.Path
import javafx.scene.text.{Font, FontPosture, FontWeight, TextAlignment}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

import FxDocumentFixture.*

/** The Word profile on JavaFX (docs/WORD-LEVEL-PLAN.md, WL2 and section 8): one check per property
  * of `ember-format` that the flow view shows, the emulations with a look at their pixels.
  *
  * Character spacing waits (JavaFX has no API for it); the pagination properties (keep with next,
  * keep lines, widow control, page break before), the outline level and the language have no look
  * in a flow view.
  */
final class FxDocumentViewsSpec extends AnyFlatSpec with Matchers:

  private val long = "Ember zeichnet jeden Absatz als einen TextFlow mit seinen Formaten. " * 4

  private def near(actual: Double, expected: Double, tolerance: Double = 0.75): Unit =
    withClue(s"$actual against $expected: ") {
      math.abs(actual - expected) should be <= tolerance
    }

  private def layers(f: FxDocumentFixture, block: String): (Vector[Path], Vector[Path]) =
    f.fx {
      val children = f.frame(block).asInstanceOf[Parent].getChildrenUnmodifiable.asScala.toVector
      def paths(layer: javafx.scene.Node) =
        layer.asInstanceOf[Parent].getChildrenUnmodifiable.asScala.toVector.collect {
          case path: Path => path
        }
      (paths(children.head), paths(children.last))
    }

  "A paragraph" should "show its alignment, its indents and its space before and after" in {
    val f = FxDocumentFixture.of(
      Vector("c", "j", "e", "i", "s1", "s2"),
      plain("c", "Mitte", FormatSet.of(Alignment(Align.Center))) ++
        plain("j", long, FormatSet.of(Alignment(Align.Justify))) ++
        plain("e", "Ende", FormatSet.of(Alignment(Align.End))) ++
        plain("i", "Eingerückt", FormatSet.of(IndentStart(pt(36)), IndentEnd(pt(18)))) ++
        plain("s1", "Davor", FormatSet.of(SpaceBefore(pt(12)), SpaceAfter(pt(6)))) ++
        plain("s2", "Danach", FormatSet.of(SpaceBefore(pt(10)), SpaceAfter(Length.zero)))
    )
    try
      f.fx(f.flow("c").getTextAlignment) shouldBe TextAlignment.CENTER
      f.fx(f.flow("j").getTextAlignment) shouldBe TextAlignment.JUSTIFY
      f.fx(f.flow("e").getTextAlignment) shouldBe TextAlignment.RIGHT
      val margin = f.fx(VBox.getMargin(f.frame("i")))
      near(margin.getLeft, px(36))
      near(margin.getRight, px(18))
      near(f.fx(f.frame("i").getLayoutX - f.frame("c").getLayoutX), px(36))
      // Word adds the space after and the space before; CSS would take the larger.
      val gap =
        f.fx(f.frame("s2").getBoundsInParent.getMinY - f.frame("s1").getBoundsInParent.getMaxY)
      near(gap, px(16))
    finally f.dispose()
  }

  it should "indent its first line, or hang it" in {
    val f = FxDocumentFixture.of(
      Vector("first", "hang"),
      plain("first", long, FormatSet.of(FirstLineIndent(pt(18)))) ++
        plain("hang", long, FormatSet.of(IndentStart(pt(36)), FirstLineIndent(-pt(18))))
    )
    try
      def sceneX(block: String, index: Int): Double =
        val x = f.caretX(block, index)
        f.fx(f.flow(block).localToScene(x, 0).getX)
      val first = f.lines("first")
      first.length should be > 1
      near(sceneX("first", 0) - sceneX("first", first(1).start), px(18))
      val hang = f.lines("hang")
      near(sceneX("hang", hang(1).start) - sceneX("hang", 0), px(18))
      near(sceneX("hang", hang(1).start) - sceneX("first", first(1).start), px(36))
      // The spacer is no index of the model: the first character is still index 0.
      f.fx(f.block("first").plainText.take(5)) shouldBe "Ember"
    finally f.dispose()
  }

  it should "set its lines exactly or as a multiple of the font's line" in {
    val f = FxDocumentFixture.of(
      Vector("exact", "double", "single"),
      plain("exact", long, FormatSet.of(LineSpacing(LineRule.Exactly(pt(20))))) ++
        plain("double", long, FormatSet.of(LineSpacing(LineRule.Multiple(480)))) ++
        plain("single", long, FormatSet.of(LineSpacing(LineRule.Multiple(240))))
    )
    try
      def pitch(block: String): Double =
        val lines = f.lines(block)
        lines(2).top - lines(1).top
      near(pitch("exact"), px(20))
      near(pitch("double"), 2 * pitch("single"), 1.0)
    finally f.dispose()
  }

  it should "draw its borders outside its indent, and its shading inside them" in {
    val red  = Border(BorderStyle.Single, pt(1.5), Color.rgb(0xff0000), pt(4))
    val blue = Border(BorderStyle.Dotted, pt(1), Color.rgb(0x0000ff), Length.zero)
    val f    = FxDocumentFixture.of(
      Vector("b"),
      plain(
        "b",
        "Gerahmt",
        FormatSet.of(
          IndentStart(pt(36)),
          BorderTop(red),
          BorderStart(blue),
          Shading(Color.rgb(0xd9e2f3))
        )
      )
    )
    try
      val frame  = f.frame("b").asInstanceOf[Region]
      val stroke = f.fx(frame.getBorder.getStrokes.get(0))
      near(f.fx(stroke.getWidths.getTop), px(1.5))
      f.fx(stroke.getTopStroke) shouldBe FxColor.RED
      f.fx(stroke.getLeftStyle) shouldBe BorderStrokeStyle.DOTTED
      f.fx(stroke.getBottomStyle) shouldBe BorderStrokeStyle.NONE
      near(f.fx(f.flow("b").getPadding.getTop), px(4))
      // The border stands its width and space outside the text's indent.
      near(f.fx(VBox.getMargin(frame).getLeft), px(36) - px(1))
      f.fx(frame.getBackground.getFills.get(0).getFill) shouldBe FxColor.rgb(0xd9, 0xe2, 0xf3)
      val image = f.snapshot(frame)
      f.count(image, FxColor.RED) should be > 20
      f.count(image, FxColor.rgb(0xd9, 0xe2, 0xf3), 0.02) should be > 200
    finally f.dispose()
  }

  it should "stop at its tab stops, at its hanging indent and at Word's every half inch" in {
    val hanging = FormatSet.of(IndentStart(pt(36)), FirstLineIndent(-pt(18)))
    val f       = FxDocumentFixture.of(
      Vector("t", "i", "h", "hs"),
      plain("t", "a\tb\tc", FormatSet.of(TabStops(Vector(TabStop(pt(144)))))) ++
        plain("i", "a\tb", FormatSet.of(IndentStart(pt(20)))) ++
        plain("h", "1.\tText", hanging) ++
        plain("hs", "1.\tText", hanging + Shading(Color.rgb(0xeeeeee)))
    )
    try
      val edge                                      = f.fx(f.flow("t").localToScene(0, 0).getX)
      def column(block: String, index: Int): Double =
        val x = f.caretX(block, index)
        f.fx(f.flow(block).localToScene(x, 0).getX) - edge
      near(column("t", 2), px(144))
      near(column("t", 4), px(180))
      // Default stops count from the column's edge, not from the indent.
      near(column("i", 2), px(36))
      // The number hangs at 18 points, the text after the tab starts at the indent: a list item.
      near(column("h", 0), px(18))
      near(column("h", 3), px(36))
      near(column("hs", 3), px(36))
    finally f.dispose()
  }

  "Paragraphs beside each other" should "drop their space for the same style, share a border group" in {
    val red   = Border(BorderStyle.Single, pt(1), Color.rgb(0xff0000), Length.zero)
    val boxed = FormatSet.of(BorderTop(red), BorderBottom(red))
    val f     = FxDocumentFixture.of(
      Vector("l1", "l2", "g1", "g2"),
      plain("l1", "Eins", FormatSet.of(ParagraphStyle(StyleId("ListParagraph")))) ++
        plain("l2", "Zwei", FormatSet.of(ParagraphStyle(StyleId("ListParagraph")))) ++
        plain("g1", "Oben", boxed) ++
        plain("g2", "Unten", boxed)
    )
    try
      f.fx(VBox.getMargin(f.frame("l1")).getBottom) shouldBe 0.0
      f.fx(VBox.getMargin(f.frame("l2")).getTop) shouldBe 0.0
      def widths(block: String) =
        f.fx(f.frame(block).asInstanceOf[Region].getBorder.getStrokes.get(0).getWidths)
      widths("g1").getBottom shouldBe 0.0
      widths("g2").getTop shouldBe 0.0
      near(widths("g2").getBottom, px(1))
    finally f.dispose()
  }

  "A run" should "show every character property there is" in {
    val f = FxDocumentFixture.of(
      Vector("r"),
      paragraph(
        "r",
        FormatSet.empty,
        ("bold", "fett", MarkSet.of(StandardMarks.Strong)),
        ("italic", "kursiv", MarkSet.of(StandardMarks.Emphasis)),
        ("under", "unter", MarkSet.of(StandardMarks.Underline)),
        ("strike", "durch", MarkSet.of(StandardMarks.Strike)),
        ("font", "Times", MarkSet.of(FontFamily(FontName("Times New Roman")))),
        ("size", "groß", MarkSet.of(FontSize.points(14))),
        ("color", "rot", MarkSet.of(TextColor(Color.rgb(0xc00000)))),
        ("mark", "gelb", MarkSet.of(Highlight(Color.rgb(0xffff00)))),
        (
          "double",
          "doppelt",
          MarkSet.of(
            StandardMarks.Underline,
            UnderlineStyle(UnderlineKind.Double, Color.rgb(0x0000ff))
          )
        ),
        ("sup", "2", MarkSet.of(VerticalPosition(Script.Superscript))),
        ("sub", "3", MarkSet.of(VerticalPosition(Script.Subscript))),
        ("caps", "caps", MarkSet.of(AllCaps)),
        ("small", "Kapitälchen", MarkSet.of(SmallCaps)),
        ("hidden", "verborgen", MarkSet.of(Hidden)),
        ("plain", "schlicht", MarkSet.empty)
      )
    )
    try
      val size                = px(11)
      def font(value: String) = f.fx(f.textOf("r", value).getFont)
      font("fett").getStyle.toLowerCase should include("bold")
      font("kursiv").getStyle.toLowerCase should include("italic")
      f.fx(f.textOf("r", "unter").isUnderline) shouldBe true
      f.fx(f.textOf("r", "durch").isStrikethrough) shouldBe true
      font("Times") shouldBe Font.font(
        "Times New Roman",
        FontWeight.NORMAL,
        FontPosture.REGULAR,
        size
      )
      near(font("groß").getSize, px(14), 0.01)
      f.fx(f.textOf("r", "rot").getFill) shouldBe FxColor.rgb(0xc0, 0, 0)
      f.fx(f.textOf("r", "schlicht").getFill) shouldBe FxColor.BLACK
      // Raised and lowered: two thirds of the size, shifted.
      near(font("2").getSize, size * 2 / 3, 0.01)
      f.fx(f.textOf("r", "2").getTranslateY) should be < 0.0
      f.fx(f.textOf("r", "3").getTranslateY) should be > 0.0
      // Capitals mapped where they are shown, the model's text as it was.
      f.texts("r").map(_.getText) should contain("CAPS")
      f.fx(f.block("r").plainText) should include("caps")
      // Small capitals: the lower case as capitals at 80 % in a text of its own.
      near(font("APITÄLCHEN").getSize, size * 0.8, 0.01)
      near(font("K").getSize, size, 0.01)

      val (back, front) = layers(f, "r")
      f.fx(back.map(_.getFill)) shouldBe Vector(FxColor.rgb(0xff, 0xff, 0))
      // The double underline: two blue bars; hidden text: one dotted line.
      f.fx(front.count(_.getFill == FxColor.BLUE)) shouldBe 2
      f.fx(front.count(path => !path.getStrokeDashArray.isEmpty)) shouldBe 1
      f.fx(f.textOf("r", "doppelt").isUnderline) shouldBe false
      val image = f.snapshot(f.frame("r"))
      f.count(image, FxColor.rgb(0xff, 0xff, 0)) should be > 50
      f.count(image, FxColor.BLUE, 0.2) should be > 10
    finally f.dispose()
  }

  "A table cell" should "show its shading and the vertical alignment of its content" in {
    val f = FxDocumentFixture.of(
      Vector("t"),
      Vector(
        TableNode(NodeId("t"), Vector(NodeId("row")), header = false),
        TableRowNode(NodeId("row"), Vector(NodeId("c"))),
        TableCellNode(
          NodeId("c"),
          Vector(NodeId("cp")),
          format = FormatSet.of(
            CellShading(Color.rgb(0xd9e2f3)),
            CellVerticalAlignment(VerticalAlign.Center)
          )
        )
      ) ++ plain("cp", "Zelle")
    )
    try
      val cell = f.fx(f.view.viewFor(NodeId("c")).get.asInstanceOf[FxBlocks].box)
      f.fx(cell.getBackground.getFills.get(0).getFill) shouldBe FxColor.rgb(0xd9, 0xe2, 0xf3)
      f.fx(cell.getAlignment) shouldBe Pos.CENTER_LEFT
    finally f.dispose()
  }

  "A dark page" should "show automatic colours as the theme's and the document's so that they read" in {
    val dark = FxDocumentViews.theme.copy(
      textColor = FxColor.web("#e6e7ec"),
      background = FxColor.web("#1b1c22")
    )
    val auto = Border(BorderStyle.Single, pt(1))
    val blue = Border(BorderStyle.Single, pt(1), Color.rgb(0x2f5496))
    val f    = FxDocumentFixture.of(
      Vector("p", "t"),
      paragraph(
        "p",
        FormatSet.of(BorderTop(auto), BorderBottom(blue), Shading(Color.rgb(0xd9e2f3))),
        ("plain", "schlicht", MarkSet.empty),
        ("black", "schwarz", MarkSet.of(TextColor(Color.rgb(0)))),
        ("blue", "blau", MarkSet.of(TextColor(Color.rgb(0x2f5496)))),
        ("mark", "gelb", MarkSet.of(Highlight(Color.rgb(0xffff00))))
      ) ++ Vector(
        TableNode(NodeId("t"), Vector(NodeId("row")), header = false),
        TableRowNode(NodeId("row"), Vector(NodeId("c"))),
        TableCellNode(
          NodeId("c"),
          Vector(NodeId("cp")),
          format = FormatSet.of(CellShading(Color.rgb(0xd9e2f3)))
        )
      ) ++ plain("cp", "Zelle"),
      theme = dark
    )
    try
      val named             = FxColor.rgb(0x2f, 0x54, 0x96)
      val shading           = FxColor.rgb(0xd9, 0xe2, 0xf3)
      val frame             = f.frame("p").asInstanceOf[Region]
      val cell              = f.fx(f.view.viewFor(NodeId("c")).get.asInstanceOf[FxBlocks].box)
      def fill(box: Region) = f.fx(box.getBackground.getFills.get(0).getFill)
      f.fx(f.textOf("p", "schlicht").getFill) shouldBe dark.textColor
      f.fx(f.textOf("p", "schwarz").getFill) shouldBe dark.ink(FxColor.BLACK)
      f.fx(f.textOf("p", "blau").getFill) shouldBe dark.ink(named)
      dark.ink(named) should not be named
      val stroke = f.fx(frame.getBorder.getStrokes.get(0))
      stroke.getTopStroke shouldBe dark.textColor
      stroke.getBottomStroke shouldBe dark.ink(named)
      fill(frame) shouldBe dark.fill(shading)
      fill(cell) shouldBe dark.fill(shading)
      dark.fill(shading).getBrightness should be < 0.5
      f.fx(layers(f, "p")._1.map(_.getFill)) shouldBe Vector(dark.fill(FxColor.rgb(0xff, 0xff, 0)))
      // The document keeps the colours it names.
      f.session.document.node(NodeId("black")).collect { case run: TextNode =>
        run.marks
      } shouldBe Some(MarkSet.of(TextColor(Color.rgb(0))))
    finally f.dispose()
  }

  /** A table of three rows and three columns, `a` merged over two rows and two columns. */
  private def merged(format: FormatSet = FormatSet.empty): FxDocumentFixture =
    def cell(name: String, spans: FormatSet = FormatSet.empty): Vector[EditorNode] =
      TableCellNode(NodeId(name), Vector(NodeId(s"$name.p")), format = spans) +:
        plain(s"$name.p", name)
    FxDocumentFixture.of(
      Vector("t", "after"),
      Vector(
        TableNode(
          NodeId("t"),
          Vector(NodeId("r0"), NodeId("r1"), NodeId("r2")),
          header = false,
          Vector.fill(3)(ColumnAlignment.Default),
          format
        ),
        TableRowNode(NodeId("r0"), Vector(NodeId("a"), NodeId("x1"), NodeId("b"))),
        TableRowNode(NodeId("r1"), Vector(NodeId("x2"), NodeId("x3"), NodeId("c"))),
        TableRowNode(NodeId("r2"), Vector(NodeId("d"), NodeId("e"), NodeId("g")))
      ) ++ cell("a", FormatSet.of(ColumnSpan(2), RowSpan(2))) ++
        cell("x1", FormatSet.of(Covered)) ++ cell("x2", FormatSet.of(Covered)) ++
        cell("x3", FormatSet.of(Covered)) ++ cell("b") ++ cell("c") ++ cell("d") ++ cell("e") ++
        cell("g") ++ plain("after", "Danach")
    )

  private def box(f: FxDocumentFixture, id: String): Region =
    f.fx(f.view.viewFor(NodeId(id)).get.asInstanceOf[FxBlocks].box)

  private def sceneBounds(f: FxDocumentFixture, id: String) =
    f.fx(box(f, id).localToScene(box(f, id).getLayoutBounds))

  "A table" should "lay a merged cell out over the columns and rows it spans, and hide the covered" in {
    val f = merged(FormatSet.of(ColumnWidths(Vector(pt(100), pt(50), pt(80)))))
    try
      val a = sceneBounds(f, "a")
      near(a.getWidth, px(150))
      near(a.getHeight, sceneBounds(f, "b").getHeight + sceneBounds(f, "c").getHeight, 1.5)
      near(sceneBounds(f, "c").getMinX - a.getMinX, px(150))
      near(sceneBounds(f, "g").getWidth, px(80))
      f.fx(box(f, "x1").isVisible) shouldBe false
      f.fx(box(f, "x3").isVisible) shouldBe false
      // A click into the merged cell's second row finds the merged cell, not the covered one.
      val inside = f.fx {
        val bounds = f.view.content.sceneToLocal(a)
        f.view.positions.hit(bounds.getMinX + 10, bounds.getMaxY - 4)
      }
      inside.map(_._1.block) shouldBe Some(NodeId("a.p"))
    finally f.dispose()
  }

  it should "stand centred, and draw its style's lines and shading in its cells" in {
    val f = merged(
      FormatSet.of(
        TableStyle(DefaultTemplate.GridTable4),
        ColumnWidths(Vector(pt(100), pt(50), pt(80))),
        TableAlignment(TableAlign.Center)
      )
    )
    try
      val a     = sceneBounds(f, "a")
      val after = f.fx(f.frame("after").localToScene(f.frame("after").getLayoutBounds))
      near(a.getMinX - after.getMinX, (after.getWidth - px(230)) / 2, 2.0)
      f.fx(box(f, "a").getBackground.getFills.get(0).getFill) shouldBe FxColor.rgb(0x44, 0x72, 0xc4)
      val stroke = f.fx(box(f, "e").getBorder.getStrokes.get(0))
      stroke.getBottomStyle shouldBe BorderStrokeStyle.SOLID
      stroke.getBottomStroke shouldBe FxColor.rgb(0x8e, 0xaa, 0xdb)
      // The cell above draws the line between them.
      stroke.getTopStyle shouldBe BorderStrokeStyle.NONE
      // The first row's text is white, by the region of the style.
      f.fx(f.textOf("b.p", "b").getFill) shouldBe FxColor.WHITE
    finally f.dispose()
  }

  it should "take the widths a column edge is dragged to, in one step" in {
    val f = merged(FormatSet.of(ColumnWidths(Vector(pt(100), pt(50), pt(80)))))
    try
      val resize = f.fx(ember.editor.fxstandard.FxTableColumnResize.attach(f.view))
      val d      = sceneBounds(f, "d")
      val y      = d.getCenterY
      def mouse(kind: javafx.event.EventType[javafx.scene.input.MouseEvent], x: Double) =
        f.fx {
          javafx.event.Event.fireEvent(
            f.view.content,
            new javafx.scene.input.MouseEvent(
              kind,
              x,
              y,
              x,
              y,
              javafx.scene.input.MouseButton.PRIMARY,
              1,
              false,
              false,
              false,
              false,
              kind != javafx.scene.input.MouseEvent.MOUSE_RELEASED,
              false,
              false,
              false,
              false,
              kind != javafx.scene.input.MouseEvent.MOUSE_DRAGGED,
              null
            )
          )
        }
      mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED, d.getMaxX - 1)
      mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, d.getMaxX - 11)
      f.settle()
      // The grid shows the widths while the edge moves; the document has them at the end.
      near(f.fx(box(f, "d").getWidth), px(100) - 10)
      mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, d.getMaxX - 21)
      mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED, d.getMaxX - 21)
      f.settle()
      f.fx(
        f.session.document.node(NodeId("t")).get.asInstanceOf[TableNode].format.get(ColumnWidths)
      ).map(_.widths) shouldBe Some(Vector(pt(85), pt(65), pt(80)))
      near(sceneBounds(f, "d").getWidth, px(85))
      // Text selection did not start: the caret is where it was.
      f.fx(f.session.selection.collect { case _: TableSelection => true }) shouldBe None
      f.fx(resize.dispose())
    finally f.dispose()
  }

  it should "draw its cells again when a row goes in above them" in {
    val f = merged(FormatSet.of(TableStyle(DefaultTemplate.GridTable4)))
    try
      f.fx(f.textOf("b.p", "b").getFill) shouldBe FxColor.WHITE
      f.fx {
        val run = f.session.document.childrenOf(NodeId("d.p")).head
        f.session.update(_.select(RangeSelection.caret(Point.textBefore(run, 0))): Unit)
      }
      f.selectBlock("b.p")
      f.dispatch(TableCommands.InsertRow, RowPosition.Above)
      f.fx(f.textOf("b.p", "b").getFill) should not be FxColor.WHITE
    finally f.dispose()
  }

  "A change of a style" should "redraw every paragraph it reaches, and their neighbours" in {
    val f = FxDocumentFixture.of(
      Vector("p0", "p1"),
      plain("p0", "Eins", FormatSet.of(ParagraphStyle(StyleId("ListParagraph")))) ++
        plain("p1", "Zwei")
    )
    try
      near(f.fx(f.textOf("p1", "Zwei").getFont.getSize), px(11), 0.01)
      val normal = f.fx(StyleSheet.of(f.session.document).style(DefaultTemplate.Normal).get)
      f.dispatch(
        FormatCommands.ModifyStyle,
        normal.copy(format = normal.format.copy(marks = normal.format.marks + FontSize.points(20)))
      )
      near(f.fx(f.textOf("p1", "Zwei").getFont.getSize), px(20), 0.01)
      // The second paragraph takes the first's style: the first loses its space after.
      f.fx(VBox.getMargin(f.frame("p0")).getBottom) should be > 0.0
      f.selectBlock("p1")
      f.dispatch(FormatCommands.ApplyStyle, StyleId("ListParagraph"))
      f.fx(VBox.getMargin(f.frame("p0")).getBottom) shouldBe 0.0
    finally f.dispose()
  }

  "A numbered list" should "show each item's label in front of its first line (WL3)" in {
    val f = FxDocumentFixture.of(
      Vector("a", "b", "c"),
      plain("a", "Eins") ++ plain("b", "Zwei") ++ plain("c", "Drei")
    )
    try
      f.fx {
        val first = f.session.document.childrenOf(NodeId("a")).head
        val last  = f.session.document.childrenOf(NodeId("c")).head
        f.session.update(
          _.select(RangeSelection(Point.textBefore(first, 0), Point.textBefore(last, 4))): Unit
        )
      }
      f.dispatch(ember.editor.list.NumberingCommands.ApplyList, DefaultTemplate.Numbers)
      // A hanging indent of 18 pt: the label takes it, and the text starts at the indent.
      f.block("a").style.label shouldBe Some(FxLabel("1.", 24.0))
      f.block("c").style.label.map(_.text) shouldBe Some("3.")
      near(f.caretX("a", 0), 24.0, 1.5)
      f.fx {
        val first = f.session.document.childrenOf(NodeId("a")).head
        f.session.update(_.select(RangeSelection.caret(Point.textBefore(first, 4))): Unit)
      }
      f.dispatch(RichText.InsertParagraph, ())
      f.block("c").style.label.map(_.text) shouldBe Some("4.")
    finally f.dispose()
  }
