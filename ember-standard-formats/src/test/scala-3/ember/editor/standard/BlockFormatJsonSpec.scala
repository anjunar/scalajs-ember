package ember.editor.standard

import ember.editor.core.*
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.Inside.inside
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The rich-text codecs with what 3.0 added to their nodes (docs/WORD-LEVEL-PLAN.md, C-WL6 and
  * C-WL8): formatting on paragraph, heading, quote and thematic break, marks on a break, page and
  * column breaks. Each is written in version 2 only where the node carries it.
  */
final class BlockFormatJsonSpec extends AnyFlatSpec with Matchers:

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

  private val schema = ExtensionResolver
    .resolve(Vector(RichText(NodeIdGenerator.sequential("x"))))
    .map(_.schema)
    .getOrElse(fail("not resolvable"))

  private val support =
    StandardJsonSupport.richText.withProperties(PropertySupport.of(centredCodec))
  private val centred = FormatSet.of(Centred(true))
  private val root    = NodeId("root")

  private def id(value: String) = NodeId(value)

  private def written(document: Document): String =
    DocumentJson.encodeToString(document, support).fold(errors => fail(errors.toString), identity)

  /** The entry of a node up to its first closing brace: the envelope fields and what comes before
    * the first nested object ends.
    */
  private def entryOf(text: String, node: String): String =
    val start = text.indexOf(s"""{"id":"$node"""")
    text.substring(start, text.indexOf('}', start) + 1)

  private def roundTrip(document: Document): Unit =
    inside(DocumentJson.decodeString(written(document), schema, support)) { case Right(result) =>
      result.document shouldBe document
    }

  private val blocks = Vector(
    ParagraphNode(id("p"), Vector(id("tp")), centred),
    HeadingNode(id("h"), Vector(id("th")), HeadingLevel.H2, centred),
    QuoteNode(id("q"), Vector(id("qp")), centred),
    ParagraphNode(id("qp"), Vector(id("tq")))
  )

  private val formatted = Document.unsafe(
    schema,
    root,
    Vector(
      RootNode(root, Vector(id("p"), id("h"), id("q"), id("r"))),
      blocks(0),
      TextNode(id("tp"), "p"),
      blocks(1),
      TextNode(id("th"), "h"),
      blocks(2),
      blocks(3),
      TextNode(id("tq"), "q"),
      ThematicBreakNode(id("r"), centred)
    )
  )

  "A formatted block" should "be written in version 2 with its format, and survive" in {
    val text = written(formatted)
    entryOf(text, "p") shouldBe
      """{"id":"p","type":"ember.rich-text.paragraph/1","codecVersion":2,"format":[{"property":"test.centred/1","on":true}"""
    entryOf(text, "h") shouldBe
      """{"id":"h","type":"ember.rich-text.heading/1","codecVersion":2,"level":2,"format":[{"property":"test.centred/1","on":true}"""
    entryOf(text, "r") shouldBe
      """{"id":"r","type":"ember.rich-text.thematic-break/1","codecVersion":2,"format":[{"property":"test.centred/1","on":true}"""
    entryOf(text, "qp") shouldBe
      """{"id":"qp","type":"ember.rich-text.paragraph/1","codecVersion":1,"children":["tq"]}"""
    roundTrip(formatted)
  }

  private def withBreak(created: BreakNode): Document =
    Document.unsafe(
      schema,
      root,
      Vector(
        RootNode(root, Vector(id("p"))),
        ParagraphNode(id("p"), Vector(id("a"), created.id, id("b"))),
        TextNode(id("a"), "a"),
        created,
        TextNode(id("b"), "b")
      )
    )

  "A break" should "be written in version 1 as in 2.x when it is soft or hard and carries no marks" in {
    entryOf(written(withBreak(BreakNode.hard(id("br")))), "br") shouldBe
      """{"id":"br","type":"ember.rich-text.break/1","codecVersion":1,"kind":"hard"}"""
  }

  it should "be written in version 2 when it is a page or column break, or carries marks" in {
    entryOf(written(withBreak(BreakNode(id("br"), BreakKind.Page))), "br") shouldBe
      """{"id":"br","type":"ember.rich-text.break/1","codecVersion":2,"kind":"page"}"""
    entryOf(written(withBreak(BreakNode(id("br"), BreakKind.Column))), "br") shouldBe
      """{"id":"br","type":"ember.rich-text.break/1","codecVersion":2,"kind":"column"}"""
    val marked = withBreak(BreakNode(id("br"), BreakKind.Hard, MarkSet.of(StandardMarks.Strong)))
    entryOf(written(marked), "br") should startWith(
      """{"id":"br","type":"ember.rich-text.break/1","codecVersion":2,"kind":"hard","marks":["""
    )
    roundTrip(marked)
    roundTrip(withBreak(BreakNode(id("br"), BreakKind.Column)))
  }

  "A run switched off from a mark" should "survive" in {
    roundTrip(
      Document.unsafe(
        schema,
        root,
        Vector(
          RootNode(root, Vector(id("p"))),
          ParagraphNode(id("p"), Vector(id("t"))),
          TextNode(
            id("t"),
            "t",
            MarkSet.of(MarkOff.of(StandardMarks.Strong), StandardMarks.Emphasis)
          )
        )
      )
    )
  }
