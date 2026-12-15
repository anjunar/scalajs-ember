package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.json.*
import ember.editor.standard.StandardJsonSupport
import org.scalatest.Inside.inside
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The head in the JSON envelope (docs/WORD-LEVEL-PLAN.md, 6.2): the optional key `head`, and
  * formatVersion 2 exactly when a head is there.
  */
final class HeadJsonSpec extends AnyFlatSpec with Matchers:

  private val stories  = new StorySession()
  private val schema   = stories.schema
  private val support  = StandardJsonSupport.richText ++ StoryExtension.json
  private val document = stories.document

  private val bodyOnly: Document =
    val under = document.subtreeOf(StorySession.head).toSet
    Document.unsafe(schema, StorySession.root, StorySession.sampleNodes.filterNot(n => under(n.id)))

  private def encode(document: Document): String =
    DocumentJson.encodeToString(document, support) match
      case Right(text)  => text
      case Left(errors) => fail(errors.map(_.render).mkString("; "))

  private def decode(
      text: String,
      config: DecodeConfig = DecodeConfig()
  ): Either[Vector[DecodeError], Document] =
    DocumentJson.decodeString(text, schema, support, config).map(_.document)

  private def idsIn(text: String): Vector[String] =
    """\{"id":"([^"]+)"""".r.findAllMatchIn(text).map(_.group(1)).toVector

  "A document with a head" should "name the head, say version 2 and list the head after the body" in {
    val text = encode(document)
    text should startWith(
      """{"format":"ember-document","formatVersion":2,"schemaVersion":1,"root":"root","head":"head","nodes":["""
    )
    idsIn(text) shouldBe (document.inDocumentOrder ++ document.inHeadOrder).map(_.id.value).toVector
    text should include(
      """{"id":"head","type":"ember.core.head/1","codecVersion":1,"children":["sheet","header"]}"""
    )
    text should include(
      """{"id":"e1","type":"ember.test.entry/1","codecVersion":1,"name":"Normal","value":"11pt"}"""
    )
  }

  it should "come back as it was, and be written the same again" in {
    val text = encode(document)
    decode(text) shouldBe Right(document)
    decode(text).map(encode) shouldBe Right(text)
  }

  "A document without a head" should "be written as 2.x wrote it" in {
    val text = encode(bodyOnly)
    text should startWith(
      """{"format":"ember-document","formatVersion":1,"schemaVersion":1,"root":"root","nodes":["""
    )
    text should not include "\"head\""
    // The same body, node for node, as in the document that has a head.
    idsIn(text) shouldBe idsIn(encode(document)).take(bodyOnly.size)
    decode(text) shouldBe Right(bodyOnly)
  }

  "An envelope" should "be refused when it says version 1 and names a head" in {
    val text = encode(document).replace("\"formatVersion\":2", "\"formatVersion\":1")
    inside(decode(text)) { case Left(Vector(error: DecodeError.InvalidValue)) =>
      error.path.render shouldBe "<root>.head"
    }
  }

  it should "be refused when it says version 2 and names no head" in {
    val text = encode(bodyOnly).replace("\"formatVersion\":1", "\"formatVersion\":2")
    decode(text) shouldBe Left(Vector(DecodeError.UnsupportedFormatVersion(2, 1)))
  }

  it should "be refused when it says a version this reader does not know" in {
    val text = encode(document).replace("\"formatVersion\":2", "\"formatVersion\":3")
    decode(text) shouldBe Left(Vector(DecodeError.UnsupportedFormatVersion(3, 2)))
  }

  it should "be refused when the head it names is not a head" in {
    val text = encode(document).replace("\"head\":\"head\"", "\"head\":\"sheet\"")
    inside(decode(text)) { case Left(Vector(DecodeError.InvalidDocument(violations))) =>
      violations should contain(Violation.NotAHead(NodeId("sheet")))
    }
  }

  it should "be refused when the head it names is not there" in {
    val text = encode(document).replace("\"head\":\"head\"", "\"head\":\"nowhere\"")
    inside(decode(text)) { case Left(Vector(DecodeError.InvalidDocument(violations))) =>
      violations should contain(Violation.MissingHead(NodeId("nowhere")))
    }
  }

  // ---------------------------------------------------------------------------------------
  // Unknown node types under the head
  // ---------------------------------------------------------------------------------------

  private val preserve = DecodeConfig(unknownNodes = UnknownNodePolicy.Preserve)

  "An unknown block in a story under the head" should "be kept under the preserve policy" in {
    val text = encode(document)
      .replace(
        """{"id":"header","type":"ember.test.header/1","codecVersion":1,"children":["hp"]}""",
        """{"id":"header","type":"ember.test.header/1","codecVersion":1,"children":["hp","w"]}"""
      )
      .stripSuffix("]}") +
      """,{"id":"w","type":"example.widget/3","codecVersion":2,"text":"Ersatz","children":[]}]}"""
    inside(decode(text, preserve)) { case Right(decoded) =>
      decoded.node(NodeId("w")).exists(_.isInstanceOf[UnsupportedNode]) shouldBe true
      decoded.parentOf(NodeId("w")) shouldBe Some(NodeId("header"))
      encode(decoded) shouldBe text
    }
    inside(decode(text)) { case Left(Vector(error: DecodeError.UnknownNodeType)) =>
      error.typeId shouldBe "example.widget/3"
    }
  }

  /** F-WL1-9: an `UnsupportedNode` is no head part, and the core lets nothing else stand directly
    * under the head. The decoder keeps an unknown node there in a head-part form of its own, so
    * that a head part of a later version survives this reader.
    */
  "An unknown node directly under the head" should "be kept as an unsupported head part under the preserve policy" in {
    val text = encode(document)
      .replace(
        """{"id":"head","type":"ember.core.head/1","codecVersion":1,"children":["sheet","header"]}""",
        """{"id":"head","type":"ember.core.head/1","codecVersion":1,"children":["sheet","header","w"]}"""
      )
      .stripSuffix("]}") +
      """,{"id":"w","type":"example.numbering/1","codecVersion":3,"levels":[1,2],"children":[]}]}"""
    inside(DocumentJson.decodeString(text, schema, support, preserve)) { case Right(result) =>
      inside(result.document.node(NodeId("w"))) { case Some(part: UnsupportedHeadPart) =>
        part.typeId shouldBe NodeTypeId("example.numbering/1")
        part.codecVersion shouldBe 3
      }
      result.document.parentOf(NodeId("w")) shouldBe Some(NodeId("head"))
      result.diagnostics.map(_.message) shouldBe Vector(
        "The node type `example.numbering/1` is unknown and was kept as an UnsupportedHeadPart. " +
          "It cannot be edited."
      )
      encode(result.document) shouldBe text
    }
    inside(decode(text)) { case Left(Vector(error: DecodeError.UnknownNodeType)) =>
      error.typeId shouldBe "example.numbering/1"
    }
  }

  "An unknown node that the head's children do not name" should "stay an unsupported node" in {
    val text = encode(document)
      .replace(
        """{"id":"header","type":"ember.test.header/1","codecVersion":1,"children":["hp"]}""",
        """{"id":"header","type":"ember.test.header/1","codecVersion":1,"children":["hp","w"]}"""
      )
      .stripSuffix("]}") +
      """,{"id":"w","type":"example.numbering/1","codecVersion":1,"children":[]}]}"""
    inside(decode(text, preserve)) { case Right(decoded) =>
      decoded.node(NodeId("w")).exists(_.isInstanceOf[UnsupportedNode]) shouldBe true
    }
  }
