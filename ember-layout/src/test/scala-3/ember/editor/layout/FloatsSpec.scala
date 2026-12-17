package ember.editor.layout

import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.richtext.*
import ember.editor.section.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import LayoutTestKit.*

/** Floating pictures and the composer (WL9): the text keeps above and below the stretch a wrapped
  * picture takes in its column, a picture in front of or behind the text leaves it alone, and each
  * picture stands where its anchor's paragraph began. A page's body is ten lines of 20 px.
  */
final class FloatsSpec extends AnyFlatSpec with Matchers:

  /** Fixed metrics, and the bands of each block as given. */
  private final class BandMeasurer(specs: Map[String, Spec], bands: Map[String, Vector[FloatBand]])
      extends BlockMeasurer
      with FloatMeasurer:
    private val fixed = FixedMeasurer(specs.map((name, spec) => id(name) -> spec))
    def extent(block: NodeId, width: Double): BlockExtent = fixed.extent(block, width)
    def breakPoints(block: NodeId, width: Double): IndexedSeq[BreakPoint] =
      fixed.breakPoints(block, width)
    def floatBands(block: NodeId, geometry: PageGeometry): Vector[FloatBand] =
      bands.getOrElse(block.value, Vector.empty)

  private def lines(count: Int): Spec = Spec(lines = count)

  private def composed(
      specs: Map[String, Spec],
      bands: Map[String, Vector[FloatBand]]
  ): PageLayout =
    PageComposer.compose(
      LayoutInput(Vector(section(specs.keys.toVector.sorted.map(text(_))))),
      BandMeasurer(specs, bands)
    )

  private def tops(layout: PageLayout): Vector[Vector[(Double, Double)]] =
    layout.pages.map(_.regions.flatMap(_.fragments).map(part => (part.top, part.height)))

  private def paragraph(top: Double, bottom: Double) = FloatBand(top, bottom, FloatFrom.Paragraph)

  "The composer" should "keep a paragraph's text below a picture at its top, and the text after" in {
    val layout =
      composed(Map("a" -> lines(3), "b" -> lines(2)), Map("a" -> Vector(paragraph(0, 50))))

    outline(layout) shouldBe "1[a b]"
    tops(layout) shouldBe Vector(Vector((50.0, 60.0), (110.0, 40.0)))
  }

  it should "split a paragraph above and below a picture that stands in it" in {
    val layout = composed(Map("a" -> lines(6)), Map("a" -> Vector(paragraph(40, 90))))

    outline(layout) shouldBe "1[a0-2 a2-]"
    tops(layout) shouldBe Vector(Vector((0.0, 40.0), (90.0, 80.0)))
  }

  it should "keep the text out of a band measured from the page's body" in {
    val layout = composed(
      Map("a" -> lines(8)),
      Map("a" -> Vector(FloatBand(100, 140, FloatFrom.Margin)))
    )

    outline(layout) shouldBe "1[a0-5 a5-]"
    tops(layout) shouldBe Vector(Vector((0.0, 100.0), (140.0, 60.0)))
  }

  it should "move the text that does not fit below a band on to the next page" in {
    val layout = composed(Map("a" -> lines(6)), Map("a" -> Vector(paragraph(40, 190))))

    outline(layout) shouldBe "1[a0-2] 2[a2-]"
    tops(layout) shouldBe Vector(Vector((0.0, 40.0)), Vector((0.0, 80.0)))
  }

  it should "take a block's bands along to the page it moves to" in {
    val layout = composed(
      Map("a" -> lines(9), "b" -> lines(3)),
      Map("b" -> Vector(paragraph(0, 40)))
    )

    outline(layout) shouldBe "1[a] 2[b]"
    tops(layout) shouldBe Vector(Vector((0.0, 180.0)), Vector((40.0, 60.0)))
  }

  it should "lay out as before where no picture floats" in {
    val specs = Map("a" -> lines(6), "b" -> lines(7))
    composed(specs, Map.empty) shouldBe compose(specs, section(Vector(text("a"), text("b"))))
  }

  // -----------------------------------------------------------------------------------------------
  // Pictures of a document
  // -----------------------------------------------------------------------------------------------

  private val profile = new DocumentProfile(
    additions = Vector(
      ProfileAddition(
        "pages",
        generator => Vector(SectionExtension(generator)),
        SectionJsonCodecs.json,
        SectionHtml.html
      )
    )
  )

  private val schema: Schema =
    ExtensionResolver
      .resolve(profile.extensions(NodeIdGenerator.sequential("g")))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), _.schema)

  private val px = 9525

  private def picture(floating: Floating): ImageNode =
    ImageNode(
      id("img"),
      MediaReference(MediaUrlPolicy.default.parse("media/a.png").toOption.get, None),
      width = Some(PositivePixels(100)),
      height = Some(PositivePixels(50)),
      format = FormatSet.of(floating)
    )

  private def documentWith(image: ImageNode): Document =
    val template = DefaultTemplate.nodes
    val nodes    = Vector(
      RootNode(id("root"), Vector(id("p"), id("q"))),
      ParagraphNode(id("p"), Vector(id("p.t"), id("img"))),
      TextNode(id("p.t"), "anchor"),
      image,
      ParagraphNode(id("q"), Vector(id("q.t"))),
      TextNode(id("q.t"), "after")
    ) ++ (HeadNode(id("head"), template.collect { case part: HeadPartNode => part.id }) +: template)
    Document
      .build(schema, id("root"), nodes, Some(id("head")))
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  private val geometry = small

  // A paragraph with a text box of 120 by 60 px that floats as given, and a floating picture in the
  // box's own text.
  private def documentWithBox(floating: Floating): Document =
    val template = DefaultTemplate.nodes
    val nodes    = Vector(
      RootNode(id("root"), Vector(id("p"), id("q"))),
      ParagraphNode(id("p"), Vector(id("p.t"), id("box"))),
      TextNode(id("p.t"), "anchor"),
      TextBoxNode(
        id("box"),
        Length.pixels(120),
        Length.pixels(60),
        Vector(id("in")),
        FormatSet.of(floating)
      ),
      ParagraphNode(id("in"), Vector(id("in.t"), id("img"))),
      TextNode(id("in.t"), "im Kasten"),
      picture(Floating(vertical = FloatAxis(FloatFrom.Margin, Length.emu(150 * px)))),
      ParagraphNode(id("q"), Vector(id("q.t"))),
      TextNode(id("q.t"), "after")
    ) ++ (HeadNode(id("head"), template.collect { case part: HeadPartNode => part.id }) +: template)
    Document
      .build(schema, id("root"), nodes, Some(id("head")))
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)

  "A floating text box" should "keep its stretch free as a picture does, and not anchor the pictures in it" in {
    val document = documentWithBox(
      Floating(
        horizontal = FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center)),
        vertical = FloatAxis(FloatFrom.Paragraph, Length.emu(20 * px)),
        wrap = FloatWrap.Square
      )
    )
    // The picture in the box floats in the box's story, never in the body's.
    Floats.in(document, id("p")).map(_.node) shouldBe Vector(id("box"))
    Floats.bands(document, id("p"), geometry) shouldBe Vector(paragraph(20, 80))

    val input    = LayoutInput.of(document, FormatContext.of(document))
    val fixed    = FixedMeasurer(Map.empty)
    val measurer = new BlockMeasurer with FloatMeasurer:
      def extent(block: NodeId, width: Double)          = fixed.extent(block, width)
      def breakPoints(block: NodeId, width: Double)     = fixed.breakPoints(block, width)
      def floatBands(block: NodeId, page: PageGeometry) = Floats.bands(document, block, page)
    val layout = PageComposer.compose(input, measurer)
    val page   = layout.pages.head.geometry

    // The anchor's line fits above the box; the next paragraph goes below it.
    tops(layout) shouldBe Vector(Vector((0.0, 20.0), (80.0, 20.0)))
    Floats.boxes(layout, document) shouldBe Vector(
      Vector(
        FloatBox(
          id("box"),
          page.start + (page.bodyWidth - 120) / 2,
          page.top + 20,
          120,
          60,
          0,
          false
        )
      )
    )
    // Without its floating it stands in its line.
    Floats.of(
      document.node(id("box")).get.asInstanceOf[TextBoxNode].copy(format = FormatSet.empty)
    ) shouldBe None
  }

  "A floating picture" should "keep the stretch it takes free, its wrap's distances included" in {
    val document = documentWith(
      picture(
        Floating(
          vertical = FloatAxis(FloatFrom.Paragraph, Length.emu(20 * px)),
          distances = FloatDistances(top = Length.emu(10 * px), bottom = Length.emu(5 * px))
        )
      )
    )

    Floats.bands(document, id("p"), geometry) shouldBe Vector(paragraph(10, 75))
    Floats.bands(document, id("q"), geometry) shouldBe empty
  }

  it should "leave the text alone in front of it or behind it" in {
    FloatWrap.values.filterNot(_.wraps).toVector shouldBe Vector(
      FloatWrap.InFront,
      FloatWrap.Behind
    )
    for wrap <- Vector(FloatWrap.InFront, FloatWrap.Behind) do
      Floats.bands(documentWith(picture(Floating(wrap = wrap))), id("p"), geometry) shouldBe empty
  }

  it should "be measured from the page or its body, aligned or at an offset" in {
    val atFoot = documentWith(
      picture(Floating(vertical = FloatAxis(FloatFrom.Page, align = Some(FloatAlign.End))))
    )
    // The page is 260 high, its body begins at 30: the picture's 50 px end at the page's foot.
    Floats.bands(atFoot, id("p"), geometry) shouldBe Vector(FloatBand(180, 230, FloatFrom.Margin))

    val centred = documentWith(
      picture(Floating(vertical = FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center))))
    )
    Floats.bands(centred, id("p"), geometry) shouldBe Vector(FloatBand(75, 125, FloatFrom.Margin))
  }

  it should "float only with its size, and not at all without a floating" in {
    val sized = picture(Floating())
    Floats.of(sized).map(_.floating) shouldBe Some(Floating())
    Floats.of(sized.copy(height = None)) shouldBe None
    Floats.of(sized.copy(format = FormatSet.empty)) shouldBe None
    Floats.any(documentWith(sized)) shouldBe true
    Floats.any(documentWith(sized.copy(format = FormatSet.empty))) shouldBe false
  }

  it should "stand where its paragraph began, as the composer placed the text around it" in {
    val document = documentWith(
      picture(
        Floating(
          horizontal = FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
          vertical = FloatAxis(FloatFrom.Paragraph, Length.emu(20 * px))
        )
      )
    )
    val input    = LayoutInput.of(document, FormatContext.of(document))
    val fixed    = FixedMeasurer(Map.empty)
    val measurer = new BlockMeasurer with FloatMeasurer:
      def extent(block: NodeId, width: Double)          = fixed.extent(block, width)
      def breakPoints(block: NodeId, width: Double)     = fixed.breakPoints(block, width)
      def floatBands(block: NodeId, page: PageGeometry) = Floats.bands(document, block, page)
    val layout = PageComposer.compose(input, measurer)
    val page   = layout.pages.head.geometry

    // The anchor's line fits above the picture; the next paragraph goes below it.
    tops(layout) shouldBe Vector(Vector((0.0, 20.0), (70.0, 20.0)))
    Floats.boxes(layout, document) shouldBe Vector(
      Vector(
        FloatBox(id("img"), page.start + page.bodyWidth - 100, page.top + 20, 100, 50, 0, false)
      )
    )
  }
