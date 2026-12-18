package ember.editor.document

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.image.{ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import DocumentFixture.*

/** Pictures turned and cropped (docs/WORD-LEVEL-PLAN.md, WL11): the two properties, their JSON and
  * how the HTML draws them. Run on both platforms, the same strings on each.
  */
final class DocumentPictureSpec extends AnyFlatSpec with Matchers:

  private val source = MediaReference(MediaUrlPolicy.default.unsafe("https://example.org/a.png"))

  private def picture(format: FormatProperty*): ImageNode =
    ImageNode(
      id("img"),
      source,
      alt = "A",
      width = PositivePixels.parse(200),
      height = PositivePixels.parse(100),
      format = FormatSet.of(format*)
    )

  private def withPicture(image: ImageNode): Document =
    document(Vector("p"), Vector(ParagraphNode(id("p"), Vector(image.id)), image))

  "A rotation" should "be more than none and less than a turn" in {
    PictureRotation.ofDegrees(90).map(_.angle) shouldBe Some(5400000)
    PictureRotation.ofDegrees(-90).map(_.angle) shouldBe Some(16200000)
    PictureRotation.ofDegrees(360) shouldBe None
    PictureRotation.ofDegrees(0) shouldBe None
    PictureRotation.ofDegrees(Double.NaN) shouldBe None
    an[EditorContractViolation] should be thrownBy PictureRotation(0)
    an[EditorContractViolation] should be thrownBy PictureRotation(PictureRotation.Turn)
    PictureRotation(2700000).degrees shouldBe 45.0
  }

  "A crop" should "leave something of the picture and cut something" in {
    PictureCrop.ofShares(0.1, 0.2, 0, 0) shouldBe Some(PictureCrop(10000, 20000, 0, 0))
    PictureCrop.ofShares(0, 0, 0, 0) shouldBe None
    PictureCrop.ofShares(0.6, 0, 0.4, 0) shouldBe None
    PictureCrop.ofShares(-0.1, 0, 0, 0) shouldBe Some(PictureCrop(-10000, 0, 0, 0))
    an[EditorContractViolation] should be thrownBy PictureCrop(0, 0, 0, 0)
    an[EditorContractViolation] should be thrownBy PictureCrop(50000, 0, 50000, 0)
    PictureCrop(25000, 0, 25000, 10000).shownAcross shouldBe 0.5
    PictureCrop(25000, 0, 25000, 10000).shownDown shouldBe 0.9
  }

  "The Word profile" should "keep a turn and a crop on a picture and refuse them on a paragraph" in {
    val image = picture(PictureRotation(5400000), PictureCrop(10000, 0, 0, 20000))
    withPicture(image).node(image.id) shouldBe Some(image)
    val refused = Document.build(
      schema,
      root,
      Vector(
        RootNode(root, Vector(id("p"))),
        ParagraphNode(id("p"), Vector.empty, FormatSet.of(PictureRotation(5400000)))
      ) ++ (HeadNode(head, Vector.empty) +: Vector.empty),
      Some(head)
    )
    refused.left.toOption.get.map(_.render).mkString should include("Only a picture is turned.")
  }

  "The JSON" should "write a turn and a crop and read them back" in {
    val image    = picture(PictureRotation(5400000), PictureCrop(10000, 0, -5000, 20000))
    val document = withPicture(image)
    val written  = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    written should include(
      """{"property":"ember.document.picture-crop/1","left":10000,"right":-5000,"bottom":20000}"""
    )
    written should include("""{"property":"ember.document.picture-rotation/1","angle":5400000}""")
    val back = DocumentJson
      .decodeString(written, schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.node(image.id) shouldBe Some(image)
  }

  it should "refuse a crop that leaves nothing" in {
    val document = withPicture(picture(PictureCrop(10000, 0, 0, 0)))
    val written  = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    val broken = written.replace("\"left\":10000", "\"left\":60000,\"right\":50000")
    DocumentJson.decodeString(broken, schema, profile.json).isLeft shouldBe true
  }

  "The HTML" should "draw a picture neither turned nor cropped as before" in {
    Pictures.presentation(picture()) shouldBe Vector.empty
  }

  it should "turn a picture about its centre and keep the lines clear of it" in {
    val rendered = Pictures.presentation(picture(PictureRotation(5400000))).map(_.render)
    rendered shouldBe Vector(
      "transform-origin: 0 0",
      "transform: translate(50%, 50%) rotate(90deg) translate(-50%, -50%)",
      "margin-top: 50px",
      "margin-bottom: 50px"
    )
  }

  it should "stretch what the crop leaves over the box and cut the rest" in {
    val rendered = Pictures.presentation(picture(PictureCrop(25000, 0, 25000, 10000))).map(_.render)
    rendered shouldBe Vector(
      "transform-origin: 0 0",
      "transform: translate(-50%, 0%) scale(2, 1.1111)",
      "clip-path: inset(0% 25% 10% 25%)"
    )
  }

  it should "write the look into the exported picture" in {
    val image = picture(PictureRotation(2700000))
    val html  = HtmlExport
      .render(withPicture(image), profile.html)
      .getOrElse(fail("a node without a shape"))
    html should include("rotate(45deg)")
    html should include("transform-origin: 0 0")
  }
