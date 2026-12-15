package ember.editor.json

import ember.editor.core.*
import org.scalatest.Inside.inside
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** `format` and `marks` on the wire (docs/WORD-LEVEL-PLAN.md, C-WL8): property codecs, the "off" of
  * a mark, what the unknown-node policy does with a mark or a property without a codec, and the
  * envelope's check that a codec wrote what its node carries.
  */
final class FormatJsonSpec extends AnyFlatSpec with Matchers:

  /** A property of the test. */
  private final case class Indent(twips: Int) extends FormatProperty:
    def propertyId: PropertyId = Indent.id

  private object Indent:
    val id: PropertyId = PropertyId("test.indent/1")

  private val indent: PropertyJsonCodec[Indent] = new PropertyJsonCodec[Indent]:
    val propertyId: PropertyId                            = Indent.id
    def project(property: FormatProperty): Option[Indent] = property match
      case value: Indent => Some(value)
      case _             => None
    def encode(property: Indent): Vector[(String, JsonValue)] =
      Vector("twips" -> JsonValue.num(property.twips))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Indent] =
      payload.int("twips", at).map(Indent(_))

  /** A block that carries formatting, and an atom that carries marks. */
  private final case class Box(id: NodeId, children: Vector[NodeId], format: FormatSet)
      extends ElementNode
      with FormattedNode:
    def withFormat(format: FormatSet): Box = copy(format = format)

  private object Box extends ElementNodeType[Box]:
    val typeId: NodeTypeId                     = NodeTypeId("test.box/1")
    def project(node: EditorNode): Option[Box] = node match
      case box: Box => Some(box)
      case _        => None
    def rekey(node: Box, id: NodeId): Box                      = node.copy(id = id)
    def withChildren(node: Box, children: Vector[NodeId]): Box = node.copy(children = children)

  private final case class Pin(id: NodeId, marks: MarkSet) extends AtomNode with MarkedNode:
    def withMarks(marks: MarkSet): Pin = copy(marks = marks)

  private object Pin extends NodeType[Pin]:
    val typeId: NodeTypeId                     = NodeTypeId("test.pin/1")
    def project(node: EditorNode): Option[Pin] = node match
      case pin: Pin => Some(pin)
      case _        => None
    def rekey(node: Pin, id: NodeId): Pin = node.copy(id = id)

  private val box: NodeJsonCodec[Box] = new NodeJsonCodec[Box]:
    val nodeType: NodeType[Box]                   = Box
    override def codecVersion: Int                = 2
    override def writtenVersion(node: Box): Int   = if node.format.isEmpty then 1 else 2
    def encode(node: Box, context: EncodeContext) = FormatJson.format(node.format, context)
    def decode(id: NodeId, payload: JsonValue.Obj, context: DecodeContext) =
      FormatJson.readFormat(payload, context).map(Box(id, Vector.empty, _))

  private val pin: NodeJsonCodec[Pin] = new NodeJsonCodec[Pin]:
    val nodeType: NodeType[Pin]                   = Pin
    def encode(node: Pin, context: EncodeContext) = FormatJson.marks(node.marks, context)
    def decode(id: NodeId, payload: JsonValue.Obj, context: DecodeContext) =
      FormatJson.readMarks(payload, context).map(Pin(id, _))

  /** Codecs that forget what their nodes carry. */
  private val sloppyBox: NodeJsonCodec[Box] = new NodeJsonCodec[Box]:
    val nodeType: NodeType[Box]                                            = Box
    def encode(node: Box, context: EncodeContext)                          = Right(Vector.empty)
    def decode(id: NodeId, payload: JsonValue.Obj, context: DecodeContext) =
      Right(Box(id, Vector.empty, FormatSet.empty))

  private val sloppyPin: NodeJsonCodec[Pin] = new NodeJsonCodec[Pin]:
    val nodeType: NodeType[Pin]                                            = Pin
    def encode(node: Pin, context: EncodeContext)                          = Right(Vector.empty)
    def decode(id: NodeId, payload: JsonValue.Obj, context: DecodeContext) =
      Right(Pin(id, MarkSet.empty))

  private val root   = NodeId("root")
  private val schema = Schema.unsafe(RootNode, TextNode, Box, Pin)

  private val support =
    (CoreJsonSupport.all ++ JsonSupport.of(box, pin))
      .withMarks(MarkSupport.of(TestCodecs.highlight, TestCodecs.marker))
      .withProperties(PropertySupport.of(indent))

  private def document(format: FormatSet, text: MarkSet, pinned: MarkSet): Document =
    Document.unsafe(
      schema,
      root,
      Vector(
        RootNode(root, Vector(NodeId("b"))),
        Box(NodeId("b"), Vector(NodeId("t"), NodeId("p")), format),
        TextNode(NodeId("t"), "x", text),
        Pin(NodeId("p"), pinned)
      )
    )

  private def encode(document: Document, with_ : JsonSupport = support): String =
    DocumentJson.encodeToString(document, with_).fold(errors => fail(errors.toString), identity)

  private def decode(text: String, policy: UnknownNodePolicy = UnknownNodePolicy.Strict) =
    DocumentJson.decodeString(text, schema, support, DecodeConfig(unknownNodes = policy))

  private val plain = document(FormatSet.empty, MarkSet.empty, MarkSet.empty)

  "A node without formatting or marks" should "be written without the two fields, in its old version" in {
    encode(plain) shouldBe
      """{"format":"ember-document","formatVersion":1,"schemaVersion":1,"root":"root","nodes":[""" +
      """{"id":"root","type":"ember.core.root/1","codecVersion":1,"children":["b"]},""" +
      """{"id":"b","type":"test.box/1","codecVersion":1,"children":["t","p"]},""" +
      """{"id":"t","type":"ember.core.text/1","codecVersion":1,"text":"x"},""" +
      """{"id":"p","type":"test.pin/1","codecVersion":1}]}"""
  }

  "Formatting and marks" should "be written by their codecs and survive a roundtrip" in {
    val rich = document(
      FormatSet.of(Indent(720)),
      MarkSet.of(Marker, MarkOff(Highlight.markId)),
      MarkSet.of(Highlight("red"))
    )
    val text = encode(rich)
    text should include(
      """{"id":"b","type":"test.box/1","codecVersion":2,"format":[{"property":"test.indent/1","twips":720}],"children":["t","p"]}"""
    )
    text should include(
      """{"mark":"ember.core.mark-off/1","target":"""" + Highlight.markId.value + """"}"""
    )
    text should include("""{"id":"p","type":"test.pin/1","codecVersion":1,"marks":[""")
    inside(decode(text)) { case Right(result) =>
      result.document shouldBe rich
      result.diagnostics shouldBe empty
    }
  }

  "An off" should "not name another off" in {
    val text = encode(document(FormatSet.empty, MarkSet.of(MarkOff(Marker.markId)), MarkSet.empty))
      .replace(
        s""""target":"${Marker.markId.value}"""",
        s""""target":"${MarkOff.idOf(Marker.markId).value}""""
      )
    inside(decode(text)) { case Left(Vector(error: DecodeError.InvalidValue)) =>
      error.path.render should endWith("target")
    }
  }

  private val strange =
    """{"format":"ember-document","formatVersion":1,"schemaVersion":1,"root":"root","nodes":[""" +
      """{"id":"root","type":"ember.core.root/1","codecVersion":1,"children":["b"]},""" +
      """{"id":"b","type":"test.box/1","codecVersion":2,"format":[{"property":"later.spacing/2","before":12}],"children":["t","p"]},""" +
      """{"id":"t","type":"ember.core.text/1","codecVersion":1,"text":"x","marks":[{"mark":"later.font/1","name":"Inter"}]},""" +
      """{"id":"p","type":"test.pin/1","codecVersion":1}]}"""

  "A property and a mark without a codec" should "be refused under the strict policy" in {
    inside(decode(strange)) { case Left(errors) =>
      errors.collect { case error: DecodeError.UnknownProperty => error.propertyId } shouldBe
        Vector("later.spacing/2")
      errors.collect { case error: DecodeError.UnknownMark => error.markId } shouldBe
        Vector("later.font/1")
    }
  }

  they should "be kept as they came under the preserve policy, and written back unchanged" in {
    inside(decode(strange, UnknownNodePolicy.Preserve)) { case Right(result) =>
      result.document.node(NodeId("b")) shouldBe Some(
        Box(
          NodeId("b"),
          Vector(NodeId("t"), NodeId("p")),
          FormatSet.of(
            UnsupportedProperty(
              PropertyId("later.spacing/2"),
              JsonValue.Obj(Vector("before" -> JsonValue.num(12)))
            )
          )
        )
      )
      result.diagnostics.map(_.message) shouldBe Vector(
        "The property `later.spacing/2` is unknown and was kept as an UnsupportedProperty.",
        "The mark `later.font/1` is unknown and was kept as an UnsupportedMark."
      )
      encode(result.document) shouldBe strange
    }
  }

  "A property without a codec" should "be refused when it is written" in {
    val stranger = new FormatProperty:
      def propertyId: PropertyId = PropertyId("test.stranger/1")
    inside(
      DocumentJson.encode(document(FormatSet.of(stranger), MarkSet.empty, MarkSet.empty), support)
    ) { case Left(Vector(error: EncodeError.NoPropertyCodec)) =>
      error.propertyId shouldBe PropertyId("test.stranger/1")
    }
  }

  "A codec that forgets what its node carries" should "be caught by the envelope" in {
    val sloppy = (CoreJsonSupport.all ++ JsonSupport.of(sloppyBox, sloppyPin))
      .withMarks(MarkSupport.of(TestCodecs.highlight))
      .withProperties(PropertySupport.of(indent))
    inside(
      DocumentJson.encode(
        document(FormatSet.of(Indent(1)), MarkSet.empty, MarkSet.of(Highlight("red"))),
        sloppy
      )
    ) { case Left(errors) =>
      errors.map(_.getClass.getSimpleName) shouldBe Vector("FormatNotWritten", "MarksNotWritten")
    }
    DocumentJson.encode(plain, sloppy).isRight shouldBe true
  }

  "A reader whose codec is older" should "refuse a node written in the newer version" in {
    val older = (CoreJsonSupport.all ++ JsonSupport.of(sloppyBox, pin))
      .withProperties(PropertySupport.of(indent))
    val text = encode(document(FormatSet.of(Indent(1)), MarkSet.empty, MarkSet.empty))
    inside(DocumentJson.decodeString(text, schema, older)) {
      case Left(Vector(error: DecodeError.UnsupportedCodecVersion)) =>
        (error.found, error.supported) shouldBe (2, 1)
    }
    DocumentJson.decodeString(encode(plain), schema, older).isRight shouldBe true
  }
