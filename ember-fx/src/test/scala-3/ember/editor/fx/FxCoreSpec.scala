package ember.editor.fx

import ember.editor.core.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.richtext.*
import javafx.scene.Node
import javafx.scene.layout.Region
import javafx.scene.paint.Color
import javafx.scene.text.Text
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

/** The pieces of `ember-fx` on their own: text styles, the keyed placement of a flow's children,
  * the block cull, and a text block's model indices with and without a composition.
  */
final class FxCoreSpec extends AnyFlatSpec with Matchers {

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  private val theme = FxTheme.default

  "A text style" should "write only what differs, and reuse the theme's fonts" in {
    fx {
      val text = new Text("x")
      val bold = FxTextStyle(bold = true)
      bold.applyTo(text, theme)
      val font = text.getFont
      font.getStyle.toLowerCase should include("bold")
      var writes = 0
      text.fontProperty.addListener((_, _, _) => writes += 1)
      text.fillProperty.addListener((_, _, _) => writes += 1)
      FxTextStyle(bold = true).applyTo(text, theme)
      writes shouldBe 0
      (theme.font(FxTextStyle(bold = true)) eq font) shouldBe true
      FxTextStyle(color = FxTextColor.Link).applyTo(text, theme)
      text.getFill shouldBe theme.linkColor
    }
  }

  "A light theme" should "show the colours a document names as they are" in {
    val blue = Color.web("#2f5496")
    Seq(Color.BLACK, Color.WHITE, Color.YELLOW, blue).foreach { color =>
      theme.ink(color) shouldBe color
      theme.fill(color) shouldBe color
    }
    theme.isDark shouldBe false
  }

  "A dark theme" should "lighten what could not be read, darken light surfaces and keep the rest" in {
    val dark = theme.copy(textColor = Color.web("#e6e7ec"), background = Color.web("#1b1c22"))
    dark.isDark shouldBe true
    // Black is the text's colour, white on a surface the page's.
    near(dark.ink(Color.BLACK), dark.textColor)
    near(dark.fill(Color.WHITE), dark.background)
    // A colour keeps its hue and can be read: a heading's dark blue, a highlight's yellow.
    val blue = Color.web("#2f5496")
    dark.ink(blue).getHue shouldBe blue.getHue +- 2.0
    contrast(dark.ink(blue), dark.background) should be >= 4.5
    contrast(blue, dark.background) should be < 4.5
    dark.fill(Color.YELLOW).getHue shouldBe Color.YELLOW.getHue +- 2.0
    contrast(dark.textColor, dark.fill(Color.YELLOW)) should be >= 4.5
    // What reads already stays: light text, a dark surface under it.
    dark.ink(Color.YELLOW) shouldBe Color.YELLOW
    dark.fill(blue) shouldBe blue
    // Every colour of the cube can be read as text, and text on it as a surface.
    for
      r <- 0 to 4
      g <- 0 to 4
      b <- 0 to 4
    do
      val color = Color.color(r / 4.0, g / 4.0, b / 4.0)
      withClue(color) {
        contrast(dark.ink(color), dark.background) should be >= 4.49
        contrast(dark.textColor, dark.fill(color)) should be >= 4.49
      }
    // A translucent colour stays one.
    dark.ink(Color.rgb(0, 0, 0, 0.5)).getOpacity shouldBe 0.5 +- 0.01
  }

  private def near(one: Color, other: Color): Unit =
    one.getRed shouldBe other.getRed +- 0.05
    one.getGreen shouldBe other.getGreen +- 0.05
    one.getBlue shouldBe other.getBlue +- 0.05

  /** The contrast ratio of WCAG 2.2. */
  private def contrast(one: Color, other: Color): Double =
    def luminance(color: Color): Double =
      def linear(part: Double): Double =
        if part <= 0.04045 then part / 12.92 else math.pow((part + 0.055) / 1.055, 2.4)
      0.2126 * linear(color.getRed) + 0.7152 * linear(color.getGreen) +
        0.0722 * linear(color.getBlue)
    val all = Seq(luminance(one), luminance(other))
    (all.max + 0.05) / (all.min + 0.05)

  "The keyed placement" should "move only what moved, and leave a list in order" in {
    fx {
      val nodes = Vector.tabulate(6)(i => new Text(s"$i"): Node)
      val list  = javafx.collections.FXCollections.observableArrayList[Node]()
      FxTextBlock.place(list, nodes)
      list.asScala.toVector shouldBe nodes
      var changes = 0
      list.addListener((_: javafx.collections.ListChangeListener.Change[? <: Node]) => changes += 1)
      FxTextBlock.place(list, nodes)
      changes shouldBe 0
      val reordered = Vector(nodes(0), nodes(1), nodes(4), nodes(2), nodes(3), nodes(5))
      FxTextBlock.place(list, reordered)
      list.asScala.toVector shouldBe reordered
      val fewer = reordered.filterNot(_ eq nodes(2)) :+ new Text("neu")
      FxTextBlock.place(list, fewer)
      list.asScala.toVector shouldBe fewer
    }
  }

  "The block cull" should "show the blocks near the band and hide the rest" in {
    fx {
      val blocks = new FxBlocks(NodeId("root"), 0)
      val views  = Vector.tabulate(100) { i =>
        val region = new Region()
        region.setLayoutY(i * 20.0)
        new FxLeafView(NodeId(s"b$i"), region)
      }
      blocks.place(views)
      val cull = new FxBlockCull(() => Some(blocks))
      cull.cull(FxBand(400, 500))
      val visible = views.filter(_.node.isVisible).map(_.nodeId.value)
      // The band and a screen's height on each side.
      visible.head shouldBe "b15"
      visible.last shouldBe "b30"
      cull.near(FxBand(400, 500)).map(_.value) shouldBe (20 to 25).map(i => s"b$i").toVector
      cull.cull(FxBand(1500, 1600))
      views.filter(_.node.isVisible).map(_.nodeId.value).head shouldBe "b70"
      views.take(60).exists(_.node.isVisible) shouldBe false
      cull.showAll()
      views.forall(_.node.isVisible) shouldBe true
    }
  }

  "A text block" should "map model indices to display indices around a composition" in {
    val resolved =
      ExtensionResolver.resolve(Vector(RichText(NodeIdGenerator.sequential("g")))).toOption.get
    val document = Document.unsafe(
      resolved.schema,
      NodeId("root"),
      Vector(
        RootNode(NodeId("root"), Vector(NodeId("p"))),
        ParagraphNode(NodeId("p"), Vector(NodeId("a"), NodeId("b"))),
        TextNode(NodeId("a"), "ab"),
        TextNode(NodeId("b"), "cd", MarkSet.empty)
      )
    )
    fx {
      val context = new FxViewContext(theme, FxCoreViews.support, FxImages.none)
      val block   = new FxTextBlock(NodeId("p"), context, FxBlockStyle())
      block.render(document.node(NodeId("p")).get.asInstanceOf[ElementNode], document) shouldBe true
      block.render(
        document.node(NodeId("p")).get.asInstanceOf[ElementNode],
        document
      ) shouldBe false
      block.plainText shouldBe "abcd"
      block.length shouldBe 4
      block.indexOf(Point.textBefore(NodeId("b"), 1)) shouldBe Some(3)
      block.pointAt(2) shouldBe Point.textBefore(NodeId("a"), 2)
      block.pointAt(3) shouldBe Point.textBefore(NodeId("b"), 1)
      block.showComposition(Some(FxComposition(1, "XYZ", 3)))
      block.length shouldBe 4
      block.displayIndex(1) shouldBe 1
      block.displayIndex(2) shouldBe 5
      block.displayIndex(0) shouldBe 0
      block.modelIndex(2) shouldBe 1
      block.modelIndex(5) shouldBe 2
      block.flow.getChildren.asScala.collect { case t: Text =>
        t.getText
      }.mkString shouldBe "aXYZbcd"
      block.showComposition(None)
      block.flow.getChildren.asScala.collect { case t: Text => t.getText }.mkString shouldBe "abcd"
    }
  }

  it should "leave out the runs its context hides, and stand a point in one where it starts" in {
    val resolved =
      ExtensionResolver.resolve(Vector(RichText(NodeIdGenerator.sequential("g")))).toOption.get
    val document = Document.unsafe(
      resolved.schema,
      NodeId("root"),
      Vector(
        RootNode(NodeId("root"), Vector(NodeId("p"))),
        ParagraphNode(NodeId("p"), Vector(NodeId("a"), NodeId("b"), NodeId("c"))),
        TextNode(NodeId("a"), "ab"),
        TextNode(NodeId("b"), "XY"),
        TextNode(NodeId("c"), "cd")
      )
    )
    fx {
      val context   = new FxViewContext(theme, FxCoreViews.support, FxImages.none)
      val block     = new FxTextBlock(NodeId("p"), context, FxBlockStyle())
      val paragraph = document.node(NodeId("p")).get.asInstanceOf[ElementNode]
      context.hideRuns(Some((run, _) => run.id == NodeId("b")))
      context.hides(document.node(NodeId("b")).get.asInstanceOf[TextNode], document) shouldBe true
      block.render(paragraph, document) shouldBe true
      block.plainText shouldBe "abcd"
      block.length shouldBe 4
      block.flow.getChildren.asScala.collect { case t: Text => t.getText }.mkString shouldBe "abcd"
      block.indexOf(Point.textBefore(NodeId("b"), 1)) shouldBe Some(2)
      block.indexOf(Point.textBefore(NodeId("c"), 1)) shouldBe Some(3)
      // The caret between "ab" and "cd" stands in a shown run, never in the hidden one.
      block.pointAt(2) shouldBe Point.textBefore(NodeId("a"), 2)
      block.pointAt(3) shouldBe Point.textBefore(NodeId("c"), 1)
      context.hideRuns(None)
      block.invalidate()
      block.render(paragraph, document) shouldBe true
      block.plainText shouldBe "abXYcd"
      block.indexOf(Point.textBefore(NodeId("c"), 1)) shouldBe Some(5)
    }
  }
}
