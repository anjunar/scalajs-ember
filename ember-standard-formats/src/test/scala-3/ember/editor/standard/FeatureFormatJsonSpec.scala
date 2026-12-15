package ember.editor.standard

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.image.*
import ember.editor.json.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.Inside.inside
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The feature codecs with the formatting 3.0 gave their nodes (docs/WORD-LEVEL-PLAN.md, C-WL7):
  * list and item, table, row and cell, code block, and picture, which also carries marks. Each is
  * written in version 2 only where the node carries something new, so a 2.x document keeps its
  * bytes.
  */
final class FeatureFormatJsonSpec extends AnyFlatSpec with Matchers:

  private final case class Centred(on: Boolean) extends FormatProperty:
    def propertyId: PropertyId = Centred.id

  private object Centred:
    val id: PropertyId = PropertyId("test.centred/1")

  private val centredCodec: PropertyJsonCodec[Centred] = new PropertyJsonCodec[Centred]:
    val propertyId: PropertyId                             = Centred.id
    def project(property: FormatProperty): Option[Centred] = property match
      case value: Centred => Some(value)
      case _              => None
    def encode(property: Centred): Vector[(String, JsonValue)] =
      Vector("on" -> JsonValue.Bool(property.on))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Centred] =
      payload.get("on") match
        case Some(JsonValue.Bool(on)) => Right(Centred(on))
        case _                        => Left(DecodeError.MissingField("on", at))

  private val media = MediaUrlPolicy.default

  private val schema = ExtensionResolver
    .resolve(
      Vector(
        RichText(NodeIdGenerator.sequential("x")),
        ListExtension(NodeIdGenerator.sequential("l")),
        TableExtension(NodeIdGenerator.sequential("t")),
        CodeExtension(NodeIdGenerator.sequential("c")),
        ImageExtension(NodeIdGenerator.sequential("i"), media)
      )
    )
    .map(_.schema)
    .getOrElse(fail("not resolvable"))

  private val support =
    (StandardJsonSupport.everything(media = media) ++ TableFormats.json)
      .withProperties(PropertySupport.of(centredCodec))

  private val centred = FormatSet.of(Centred(true))
  private val root    = NodeId("root")

  private def id(value: String) = NodeId(value)

  private def written(document: Document): String =
    DocumentJson.encodeToString(document, support).fold(errors => fail(errors.toString), identity)

  /** The entry of a node up to its first closing brace, as in [[BlockFormatJsonSpec]]. */
  private def entryOf(text: String, node: String): String =
    val start = text.indexOf(s"""{"id":"$node"""")
    text.substring(start, text.indexOf('}', start) + 1)

  private def roundTrip(document: Document): Unit =
    inside(DocumentJson.decodeString(written(document), schema, support)) { case Right(result) =>
      result.document shouldBe document
    }

  private val centredJson = """"format":[{"property":"test.centred/1","on":true}"""

  /** A document of one of each feature node, every one carrying `format`; the picture `marks`. */
  private def features(format: FormatSet, marks: MarkSet): Document = Document.unsafe(
    schema,
    root,
    Vector(
      RootNode(root, Vector(id("ul"), id("tb"), id("cb"), id("p"))),
      ListNode(id("ul"), Vector(id("li")), ListKind.Unordered, format = format),
      ListItemNode(id("li"), Vector(id("lp")), format),
      ParagraphNode(id("lp"), Vector(id("lt"))),
      TextNode(id("lt"), "item"),
      TableNode(id("tb"), Vector(id("tr")), header = false, format = format),
      TableRowNode(id("tr"), Vector(id("tc")), format),
      TableCellNode(id("tc"), Vector(id("cp")), format = format),
      ParagraphNode(id("cp"), Vector(id("ct"))),
      TextNode(id("ct"), "cell"),
      CodeBlockNode(id("cb"), Vector(id("code")), CodeInfo.of("scala"), format),
      TextNode(id("code"), "val x = 1"),
      ParagraphNode(id("p"), Vector(id("img"))),
      ImageNode(
        id("img"),
        MediaReference(media.unsafe("/b.png")),
        "Bild",
        format = format,
        marks = marks
      )
    )
  )

  "A list, a table, a code block and a picture" should "be written as in 2.x without formatting" in {
    val text = written(features(FormatSet.empty, MarkSet.empty))
    entryOf(text, "ul") shouldBe
      """{"id":"ul","type":"ember.list.list/1","codecVersion":1,"kind":"unordered","tight":true,"children":["li"]}"""
    entryOf(text, "li") shouldBe
      """{"id":"li","type":"ember.list.item/1","codecVersion":1,"children":["lp"]}"""
    entryOf(text, "tb") shouldBe
      """{"id":"tb","type":"ember.table.table/1","codecVersion":1,"header":false,"alignments":[],"children":["tr"]}"""
    entryOf(text, "tr") shouldBe
      """{"id":"tr","type":"ember.table.row/1","codecVersion":1,"children":["tc"]}"""
    entryOf(text, "tc") shouldBe
      """{"id":"tc","type":"ember.table.cell/1","codecVersion":1,"children":["cp"]}"""
    entryOf(text, "cb") shouldBe
      """{"id":"cb","type":"ember.code.block/1","codecVersion":1,"language":"scala","children":["code"]}"""
    entryOf(text, "img") shouldBe
      """{"id":"img","type":"ember.image.image/1","codecVersion":1,"src":"/b.png","alt":"Bild"}"""
  }

  they should "be written in version 2 with their format, and survive" in {
    val document = features(centred, MarkSet.empty)
    val text     = written(document)
    entryOf(text, "ul") shouldBe
      s"""{"id":"ul","type":"ember.list.list/1","codecVersion":2,"kind":"unordered","tight":true,$centredJson"""
    entryOf(
      text,
      "li"
    ) shouldBe s"""{"id":"li","type":"ember.list.item/1","codecVersion":2,$centredJson"""
    entryOf(text, "tb") shouldBe
      s"""{"id":"tb","type":"ember.table.table/1","codecVersion":2,"header":false,"alignments":[],$centredJson"""
    entryOf(
      text,
      "tr"
    ) shouldBe s"""{"id":"tr","type":"ember.table.row/1","codecVersion":2,$centredJson"""
    entryOf(
      text,
      "tc"
    ) shouldBe s"""{"id":"tc","type":"ember.table.cell/1","codecVersion":2,$centredJson"""
    entryOf(text, "cb") shouldBe
      s"""{"id":"cb","type":"ember.code.block/1","codecVersion":2,"language":"scala",$centredJson"""
    entryOf(text, "img") shouldBe
      s"""{"id":"img","type":"ember.image.image/1","codecVersion":2,"src":"/b.png","alt":"Bild",$centredJson"""
    roundTrip(document)
  }

  "A picture" should "be written in version 2 with its marks alone, and survive" in {
    val document = features(FormatSet.empty, MarkSet.of(StandardMarks.Strong))
    entryOf(written(document), "img") should startWith(
      """{"id":"img","type":"ember.image.image/1","codecVersion":2,"src":"/b.png","alt":"Bild","marks":["""
    )
    roundTrip(document)
  }

  "A reader of 2.x" should "read every version 1 entry 3.0 writes" in {
    // The 2.x codecs read version 1 only. What 3.0 writes for an unformatted document is that.
    written(features(FormatSet.empty, MarkSet.empty)) should not include "\"codecVersion\":2"
  }
