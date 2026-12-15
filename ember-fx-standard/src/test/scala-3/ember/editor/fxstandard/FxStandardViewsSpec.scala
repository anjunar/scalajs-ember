package ember.editor.fxstandard

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.image.*
import ember.editor.link.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.table.*
import javafx.scene.control.Label
import javafx.scene.image.{ImageView, WritableImage}
import javafx.scene.text.Text
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

/** The standard node views on JavaFX: what each node looks like, and what an update keeps. */
final class FxStandardViewsSpec extends AnyFlatSpec with Matchers {

  import FxFixture.*

  private def id(value: String): NodeId = NodeId(value)

  "A heading" should "be drawn bold and larger by its level" in {
    val f = new FxFixture(
      Vector(
        root("h", "p"),
        HeadingNode(id("h"), Vector(id("ht")), HeadingLevel.H1),
        TextNode(id("ht"), "Titel")
      ) ++
        paragraph("p", "pt" -> "Text")
    )
    try
      val heading = f.texts("h").head
      val body    = f.texts("p").head
      f.fx(heading.getFont.getSize) shouldBe f.fx(body.getFont.getSize * 2.0)
      f.fx(heading.getFont.getStyle.toLowerCase) should include("bold")
    finally f.dispose()
  }

  it should "keep its TextFlow when a paragraph becomes one, and when its level changes" in {
    val f = new FxFixture(twoParagraphs)
    try
      val flow = f.flow("p0")
      f.edit(_.replace(id("p0"), HeadingNode(id("p0"), Vector(id("t0")), HeadingLevel.H2)): Unit)
      (f.flow("p0") eq flow) shouldBe true
      f.fx(f.texts("p0").head.getFont.getSize) shouldBe (FxTheme.default.fontSize * 1.6 +- 0.01)
      f.edit(_.replace(id("p0"), HeadingNode(id("p0"), Vector(id("t0")), HeadingLevel.H3)): Unit)
      (f.flow("p0") eq flow) shouldBe true
      f.fx(f.texts("p0").head.getFont.getSize) shouldBe (FxTheme.default.fontSize * 1.35 +- 0.01)
    finally f.dispose()
  }

  "A code block" should "be monospace on the code background, its language as a caption" in {
    val f = new FxFixture(
      Vector(
        root("c"),
        CodeBlockNode(id("c"), Vector(id("ct")), CodeInfo(CodeLanguage.parse("scala"))),
        TextNode(id("ct"), "val x = 1")
      )
    )
    try
      val block = f.block("c")
      block.captioned shouldBe true
      f.fx(block.captionText) shouldBe "scala"
      f.fx(f.texts("c").head.getFont.getFamily) shouldBe FxTheme.default.monoFamily
      f.fx(block.flow.getBackground) should not be null
      f.edit(
        _.replace(
          id("c"),
          CodeBlockNode(id("c"), Vector(id("ct")), CodeInfo(CodeLanguage.parse("java")))
        ): Unit
      )
      (f.block("c") eq block) shouldBe true
      f.fx(block.captionText) shouldBe "java"
    finally f.dispose()
  }

  it should "replace the view of a paragraph that becomes one" in {
    val f = new FxFixture(twoParagraphs)
    try
      val before = f.block("p0")
      f.edit(_.replace(id("p0"), CodeBlockNode(id("p0"), Vector(id("t0")))): Unit)
      val after = f.block("p0")
      (after eq before) shouldBe false
      after.captioned shouldBe true
      f.fx(f.view.rootView.get.children.get(0)) shouldBe after.node
    finally f.dispose()
  }

  "A list" should "number its items, and renumber them when one is inserted" in {
    val nodes = Vector(
      root("l"),
      ListNode(id("l"), Vector(id("i1"), id("i2")), ListKind.Ordered, start = 3),
      ListItemNode(id("i1"), Vector(id("p1"))),
      ListItemNode(id("i2"), Vector(id("p2")))
    ) ++ paragraph("p1", "t1" -> "eins") ++ paragraph("p2", "t2" -> "zwei")
    val f = new FxFixture(nodes)
    try
      def markers: Vector[String] =
        f.fx(f.view.viewFor(id("l")).get.asInstanceOf[FxListBlocks].placed.collect {
          case item: FxListItemView => item.marker
        })
      markers shouldBe Vector("3.", "4.")
      f.edit(tx =>
        tx.insert(
          id("l"),
          0,
          ListItemNode(id("i0"), Vector(id("p0"))),
          Vector(ParagraphNode(id("p0"), Vector(id("t0"))), TextNode(id("t0"), "null"))
        ): Unit
      )
      markers shouldBe Vector("3.", "4.", "5.")
      f.edit(
        _.replace(
          id("l"),
          ListNode(id("l"), Vector(id("i0"), id("i1"), id("i2")), ListKind.Unordered)
        ): Unit
      )
      markers shouldBe Vector("•", "•", "•")
    finally f.dispose()
  }

  "A link" should "draw its runs underlined in the link colour, inside its paragraph's flow" in {
    val nodes = Vector(
      root("p"),
      ParagraphNode(id("p"), Vector(id("a"), id("l"))),
      TextNode(id("a"), "Siehe "),
      LinkNode(id("l"), Vector(id("lt")), LinkTarget(link("https://example.org"))),
      TextNode(id("lt"), "hier")
    )
    val f = new FxFixture(nodes)
    try
      val texts = f.texts("p")
      texts.map(_.getText) shouldBe Vector("Siehe ", "hier")
      f.fx(texts(1).isUnderline) shouldBe true
      f.fx(texts(1).getFill) shouldBe FxTheme.default.linkColor
      f.fx(texts(0).isUnderline) shouldBe false
      f.view.viewFor(id("l")) shouldBe None
      f.fx(f.block("p").indexOf(Point.textBefore(id("lt"), 2))) shouldBe Some(8)
      f.fx(f.block("p").pointAt(6)) shouldBe Point.textBefore(id("a"), 6)
      f.fx(f.block("p").pointAt(9)) shouldBe Point.textBefore(id("lt"), 3)
      f.fx(f.block("p").indexOf(Point.childrenBefore(id("l"), 1))) shouldBe Some(10)
    finally f.dispose()
  }

  "An image" should "stand in its flow as the picture, one index wide" in {
    val nodes = Vector(
      root("p"),
      ParagraphNode(id("p"), Vector(id("a"), id("img"), id("b"))),
      TextNode(id("a"), "vor "),
      ImageNode(
        id("img"),
        MediaReference(url("https://example.org/a.png")),
        alt = "Bild",
        width = Some(PositivePixels(40))
      ),
      TextNode(id("b"), " nach")
    )
    val picture = new WritableImage(80, 20)
    val f = new FxFixture(nodes, options = FxViewOptions(images = new FxImages(_ => Some(picture))))
    try
      val children = f.fx(f.flow("p").getChildren.asScala.toVector)
      children.length shouldBe 3
      val image = children(1).asInstanceOf[ImageView]
      f.fx(image.getFitWidth) shouldBe 40.0
      f.block("p").length shouldBe 10
      f.fx(f.block("p").plainText) shouldBe "vor ￼ nach"
      f.fx(f.block("p").pointAt(4)) shouldBe Point.textBefore(id("a"), 4)
      f.fx(f.block("p").pointAt(5)) shouldBe Point.textBefore(id("b"), 0)
      f.edit(_.spliceText(id("b"), 5, 0, "!"): Unit)
      (f.fx(f.flow("p").getChildren.get(1)) eq image) shouldBe true
    finally f.dispose()
  }

  it should "show its alternative text while there is no picture" in {
    val nodes = Vector(
      root("p"),
      ParagraphNode(id("p"), Vector(id("img"))),
      ImageNode(id("img"), MediaReference(url("https://example.org/a.png")), alt = "Bild")
    )
    val f = new FxFixture(nodes, options = FxViewOptions(images = FxImages.none))
    try
      val label =
        f.fx(f.flow("p").getChildren.asScala.collectFirst { case label: Label => label }).get
      f.fx(label.getText) shouldBe "[Bild]"
      f.fx(f.block("p").pointAt(0)) shouldBe Point.childrenBefore(id("p"), 0)
      f.fx(f.block("p").pointAt(1)) shouldBe Point.childrenBefore(id("p"), 1)
    finally f.dispose()
  }

  it should "show its alternative text while the picture loads, the picture once it is there, and the text if it fails" in {
    val file = java.io.File.createTempFile("ember-fx-image", ".png")
    file.deleteOnExit()
    val pixels =
      new java.awt.image.BufferedImage(30, 10, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    javax.imageio.ImageIO.write(pixels, "png", file)
    val nodes = Vector(
      root("p"),
      ParagraphNode(id("p"), Vector(id("ok"), id("bad"))),
      ImageNode(id("ok"), MediaReference(url("https://example.org/ok.png")), alt = "gut"),
      ImageNode(id("bad"), MediaReference(url("https://example.org/bad.png")), alt = "kaputt")
    )
    val images = new FxImages(source =>
      Some(
        if source.endsWith("ok.png") then new javafx.scene.image.Image(file.toURI.toString, true)
        else new javafx.scene.image.Image(file.toURI.toString + ".missing", true)
      )
    )
    val f = new FxFixture(nodes, options = FxViewOptions(images = images))
    try
      def boxes = f.fx(f.flow("p").getChildren.asScala.toVector)
      // A collection while the picture loads must not take the listener that shows it.
      (1 to 3).foreach { _ =>
        System.gc()
        Thread.sleep(20)
      }
      val deadline = System.nanoTime + 10_000_000_000L
      def loaded   = boxes.head match
        case loading: FxLoadingImage => f.fx(loading.loaded)
        case _: ImageView            => true
        case _                       => false
      while !loaded && System.nanoTime < deadline do Thread.sleep(20)
      loaded shouldBe true
      Thread.sleep(100)
      val failed = boxes(1)
      val text   = failed match
        case loading: FxLoadingImage => f.fx(loading.getChildren.get(0).asInstanceOf[Label].getText)
        case label: Label            => f.fx(label.getText)
        case other                   => fail(s"unexpected $other")
      text shouldBe "[kaputt]"
      f.block("p").length shouldBe 2
    finally f.dispose()
  }

  "A line break" should "be a newline in its flow, with a line box after it" in {
    val nodes = Vector(
      root("p"),
      ParagraphNode(id("p"), Vector(id("a"), id("br"))),
      TextNode(id("a"), "Zeile"),
      BreakNode(id("br"), BreakKind.Hard)
    )
    val f = new FxFixture(nodes)
    try
      f.shownText("p") shouldBe "Zeile\n"
      f.fx(f.block("p").plainText) shouldBe "Zeile\n"
      f.block("p").length shouldBe 6
    finally f.dispose()
  }

  "A thematic break and a quote" should "be a rule, and blocks behind a rule" in {
    val nodes =
      Vector(root("q", "hr"), QuoteNode(id("q"), Vector(id("p"))), ThematicBreakNode(id("hr"))) ++
        paragraph("p", "t" -> "Zitat")
    val f = new FxFixture(nodes)
    try
      f.view.viewFor(id("hr")).get shouldBe a[FxLeafView]
      val quote = f.view.viewFor(id("q")).get.asInstanceOf[FxBlocks]
      f.fx(quote.box.getBorder) should not be null
      f.fx(quote.children.get(0)) shouldBe f.flow("p")
    finally f.dispose()
  }

  "A table" should "lay its cells out in columns of equal width, and highlight a cell selection" in {
    def cell(name: String, text: String, header: Boolean = false): Vector[EditorNode] =
      Vector(TableCellNode(id(name), Vector(id(s"$name-p")), header)) ++ paragraph(
        s"$name-p",
        s"$name-t" -> text
      )
    val nodes = Vector(
      root("t"),
      TableNode(id("t"), Vector(id("r0"), id("r1"))),
      TableRowNode(id("r0"), Vector(id("a"), id("b"))),
      TableRowNode(id("r1"), Vector(id("c"), id("d")))
    ) ++ cell("a", "A", header = true) ++ cell("b", "B", header = true) ++ cell("c", "C") ++ cell(
      "d",
      "D"
    )
    val f = new FxFixture(nodes, shown = true)
    try
      val bounds =
        Vector("a", "b", "c", "d").map(name => f.fx(f.view.positions.boundsOf(id(name)).get))
      bounds(0).getWidth shouldBe (bounds(1).getWidth +- 1.0)
      bounds(0).getMinX shouldBe (bounds(2).getMinX +- 0.5)
      bounds(1).getMinX shouldBe (bounds(0).getMaxX +- 0.5)
      bounds(2).getMinY shouldBe (bounds(0).getMaxY +- 0.5)
      f.fx(f.view.viewFor(id("a")).get.asInstanceOf[FxTableCellView].isHeader) shouldBe true

      f.edit(_.select(TableSelection(id("t"), id("a"), id("c"))): Unit)
      f.settle()
      // Two cells, a rectangle of five path elements each.
      f.fx(f.view.highlightElements.length) shouldBe 10
      f.fx(f.view.caretElements) shouldBe empty
    finally f.dispose()
  }
}
