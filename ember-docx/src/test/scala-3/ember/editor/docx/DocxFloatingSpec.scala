package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.image.ImageNode
import ember.editor.section.*
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** Floating pictures in DOCX (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9, D-WL223): `wp:anchor` read as
  * the picture's [[Floating]] where the schema has pages, written back as the file had it while it
  * says the same, changed in place, and turned between the line and floating; on JVM and Scala.js.
  */
final class DocxFloatingSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxPictureSpec.*
  import DocxRoundTripSpec.{part, replaced}

  behavior of "DOCX floating pictures"

  private val emu = 9525

  private val fixture = Floating(
    FloatAxis(FloatFrom.Column),
    FloatAxis(FloatFrom.Paragraph),
    FloatWrap.Square,
    FloatDistances(start = Length.emu(114300), end = Length.emu(114300))
  )

  private def floatingOf(image: ImageNode): Option[Floating] = image.format.get(Floating)

  private def anchors(xml: String): Int = "<wp:anchor ".r.findAllMatchIn(xml).length

  it should "read an anchored picture as floating, from its column and paragraph, with its wrap" in {
    val media = DocxMediaStore.inMemory()
    for imported <- read(pictures(), media)
    yield
      val images = imagesOf(imported.document)
      images.map(floatingOf) shouldBe Vector(None, Some(fixture))
      imported.losses should not contain DocxLoss(DocxLossKind.PreservedOnly, "wp:anchor")
  }

  it should "write a floating picture that says the same back as the file had it" in {
    val media = DocxMediaStore.inMemory()
    for
      first  <- read(pictures(), media)
      bytes  <- write(first.document, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      main should include(
        "<wp:anchor distT=\"0\" distB=\"0\" distL=\"114300\" distR=\"114300\" simplePos=\"0\" " +
          "relativeHeight=\"2\" behindDoc=\"0\" locked=\"0\" layoutInCell=\"1\" allowOverlap=\"1\">"
      )
      main should include("<wp:wrapSquare wrapText=\"bothSides\"/>")
      imagesOf(second.document).map(floatingOf) shouldBe Vector(None, Some(fixture))
  }

  it should "write a changed place, wrap and distance into the anchor the file had" in {
    val media   = DocxMediaStore.inMemory()
    val changed = Floating(
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
      FloatAxis(FloatFrom.Page, Length.emu(720000)),
      FloatWrap.TopAndBottom,
      FloatDistances(top = Length.emu(36000))
    )
    for
      first <- read(pictures(), media)
      document = replaced(first.document) {
        case image: ImageNode if floatingOf(image).isDefined =>
          image.copy(format = image.format + changed)
      }
      bytes  <- write(document, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      main should include(
        "<wp:positionH relativeFrom=\"margin\"><wp:align>right</wp:align></wp:positionH>"
      )
      main should include(
        "<wp:positionV relativeFrom=\"page\"><wp:posOffset>720000</wp:posOffset></wp:positionV>"
      )
      main should include("<wp:wrapTopAndBottom/>")
      main should not include "wp:wrapSquare"
      // The attributes stand where they stood; what Ember does not map stays.
      main should include(
        "<wp:anchor distT=\"36000\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" " +
          "relativeHeight=\"2\" behindDoc=\"0\""
      )
      imagesOf(second.document).map(floatingOf) shouldBe Vector(None, Some(changed))
  }

  it should "let a picture of the line float, and put a floating one in the line" in {
    val media  = DocxMediaStore.inMemory()
    val behind = Floating(wrap = FloatWrap.Behind)
    for
      first <- read(pictures(), media)
      document = replaced(first.document) {
        case image: ImageNode if floatingOf(image).isDefined =>
          image.copy(format = image.format - Floating.propertyId)
        case image: ImageNode if image.title.contains("Bello") =>
          image.copy(format = image.format + behind)
      }
      bytes  <- write(document, media)
      main   <- part(bytes, "/word/document.xml")
      second <- read(bytes, DocxMediaStore.inMemory())
    yield
      imagesOf(second.document).map(floatingOf) shouldBe Vector(Some(behind), None)
      // The shape's anchor stays; the two pictures changed places.
      anchors(main) shouldBe 2
      main should include(
        "<wp:anchor distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" simplePos=\"0\" " +
          "relativeHeight=\"251658240\" behindDoc=\"1\" locked=\"0\" layoutInCell=\"1\" " +
          "allowOverlap=\"1\"><wp:simplePos x=\"0\" y=\"0\"/>" +
          "<wp:positionH relativeFrom=\"column\"><wp:posOffset>0</wp:posOffset></wp:positionH>" +
          "<wp:positionV relativeFrom=\"paragraph\"><wp:posOffset>0</wp:posOffset></wp:positionV>" +
          "<wp:extent cx=\"952500\" cy=\"476250\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/>" +
          "<wp:wrapNone/><wp:docPr id=\"1\" name=\"Bild 1\" descr=\"Ein Hund\" title=\"Bello\"/>"
      )
      main should include(
        "<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
          "<wp:extent cx=\"952500\" cy=\"476250\"/><wp:effectExtent l=\"0\" t=\"0\" r=\"0\" b=\"0\"/>" +
          "<wp:docPr id=\"2\" name=\"Bild 2\"/><wp:cNvGraphicFramePr/><a:graphic>"
      )
  }

  it should "read a simple position, an alignment and Word's other frames as the nearest" in {
    val drawing = (frame: String) =>
      XmlTree
        .parse(
          s"""<w:drawing xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing">$frame</w:drawing>""",
          DocxLimits.default
        )
        .fold(e => fail(e.toString), identity)
    val simple = drawing(
      """<wp:anchor simplePos="1" behindDoc="1" distT="-5"><wp:simplePos x="9525" y="19050"/>""" +
        """<wp:positionH relativeFrom="column"><wp:posOffset>0</wp:posOffset></wp:positionH>""" +
        """<wp:positionV relativeFrom="paragraph"><wp:posOffset>0</wp:posOffset></wp:positionV>""" +
        """<wp:wrapNone/></wp:anchor>"""
    )
    Drawings.floating(simple) shouldBe Some(
      Floating(
        FloatAxis(FloatFrom.Page, Length.emu(emu)),
        FloatAxis(FloatFrom.Page, Length.emu(2 * emu)),
        FloatWrap.Behind
      )
    )
    val others = drawing(
      """<wp:anchor><wp:positionH relativeFrom="leftMargin"><wp:align>outside</wp:align></wp:positionH>""" +
        """<wp:positionV relativeFrom="line"><wp:posOffset>x</wp:posOffset></wp:positionV>""" +
        """<wp:wrapThrough wrapText="bothSides"/></wp:anchor>"""
    )
    Drawings.floating(others) shouldBe Some(
      Floating(
        FloatAxis(FloatFrom.Page, align = Some(FloatAlign.End)),
        FloatAxis(FloatFrom.Line),
        FloatWrap.Through
      )
    )
    Drawings.floating(drawing("""<wp:inline/>""")) shouldBe None
  }

  it should "keep a floating picture in the line where the schema has no pages, and say so" in {
    val profile = new DocumentProfile(additions = Vector(DocxFormat.addition()))
    val schema  = ExtensionResolver
      .resolve(profile.extensions(NodeIdGenerator.sequential("n")))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), _.schema)
    val media = DocxMediaStore.inMemory()
    for
      imported <- DocxImport
        .read(pictures(), schema, media, NodeIdGenerator.sequential("n"))
        .map(_.fold(error => fail(error.kind), identity))
      bytes <- write(imported.document, media)
      main  <- part(bytes, "/word/document.xml")
    yield
      imagesOf(imported.document).map(floatingOf) shouldBe Vector(None, None)
      imported.losses should contain(DocxLoss(DocxLossKind.PreservedOnly, "wp:anchor"))
      main should include("<wp:wrapSquare wrapText=\"bothSides\"/>")
      anchors(main) shouldBe 2
  }
