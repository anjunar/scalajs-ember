package ember.editor.section

import ember.editor.core.*
import ember.editor.history.HistoryCommands
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import SectionTestKit.*

/** Text boxes (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9; D-WL226): the node, a story of its own that
  * floats in its anchor's paragraph, the command that makes one, and its JSON.
  */
final class TextBoxSpec extends AnyFlatSpec with Matchers:

  private def box(session: EditorSession): TextBoxNode =
    session.document.nodes
      .collectFirst { case found: TextBoxNode => found }
      .getOrElse(fail("no box"))

  "Insert Text Box" should "put a floating box with an empty paragraph at the caret and the caret into it" in {
    val (session, _) = open()
    caret(session, "p1-t", 6)
    exec(session, SectionCommands.InsertTextBox, TextBoxInsert()) shouldBe CommandResult.Handled
    val document = session.document
    val made     = box(session)
    made.width shouldBe Length.pixels(192)
    made.height shouldBe Length.pixels(96)
    made.floating.map(_.wrap) shouldBe Some(FloatWrap.Square)
    // Between "Zweite" and " Seite", in p1.
    document.parentOf(made.id) shouldBe Some(NodeId("p1"))
    document.childrenOf(NodeId("p1")).flatMap(document.node).map {
      case text: TextNode => text.text
      case _: TextBoxNode => "[box]"
      case other          => other.toString
    } shouldBe Vector("Zweite", "[box]", " Seite")
    Flow.storyOfPoint(
      document,
      session.selection.collect { case r: RangeSelection => r.focus }.get
    ) shouldBe
      made.id
    exec(session, RichText.InsertText, "Im Kasten") shouldBe CommandResult.Handled
    textOf(session.document, made.id) shouldBe "Im Kasten"
    // The text around it reads past the box as past a picture.
    blocks(session) shouldBe "Erste Seite · ZweiteIm Kasten Seite · Dritte Seite"
    Flow.stories(session.document) should contain(made.id)
  }

  it should "take one undo step to go" in {
    val (session, _) = open()
    caret(session, "p0-t", 0)
    exec(session, SectionCommands.InsertTextBox, TextBoxInsert(floating = None))
    exec(session, HistoryCommands.Undo)
    session.document.nodes.collect { case found: TextBoxNode => found } shouldBe empty
    blocks(session) shouldBe "Erste Seite · Zweite Seite · Dritte Seite"
  }

  it should "pass in a text box and in a header" in {
    val (session, _) = open()
    caret(session, "p0-t", 0)
    exec(session, SectionCommands.InsertTextBox, TextBoxInsert())
    // In the box: no box in a box.
    exec(session, SectionCommands.InsertTextBox, TextBoxInsert()) shouldBe CommandResult.Pass
    exec(session, SectionCommands.EditHeaderFooter, HeaderFooterTarget(HeaderFooterRole.Header))
    exec(session, SectionCommands.InsertTextBox, TextBoxInsert()) shouldBe CommandResult.Handled
    session.document.nodes.collect { case found: TextBoxNode => found } should have length 2
  }

  "A text box" should "hold blocks, stand in a block's text, and in the body, a header or a footer" in {
    val (session, _) = open()
    val schema       = session.document.schema
    val inText       = build(
      schema,
      Vector("p0"),
      Vector(
        ParagraphNode(NodeId("p0"), Vector(NodeId("t0"), NodeId("box"))),
        TextNode(NodeId("t0"), "Text"),
        TextBoxNode(NodeId("box"), Length.pixels(100), Length.pixels(50), Vector(NodeId("in"))),
        ParagraphNode(NodeId("in"), Vector(NodeId("in-t"))),
        TextNode(NodeId("in-t"), "Kasten")
      )
    )
    inText.isRight shouldBe true
    val atTop = build(
      schema,
      Vector("box"),
      Vector(
        TextBoxNode(NodeId("box"), Length.pixels(100), Length.pixels(50), Vector(NodeId("in"))),
        ParagraphNode(NodeId("in"), Vector(NodeId("in-t"))),
        TextNode(NodeId("in-t"), "Kasten")
      )
    )
    atTop.left.toOption.get.map(_.render).mkString should include("anchored in a block's text")
    val inline = build(
      schema,
      Vector("p0"),
      Vector(
        ParagraphNode(NodeId("p0"), Vector(NodeId("box"))),
        TextBoxNode(NodeId("box"), Length.pixels(100), Length.pixels(50), Vector(NodeId("t"))),
        TextNode(NodeId("t"), "Kasten")
      )
    )
    inline.left.toOption.get.map(_.render).mkString should include("holds blocks")
    val nested = build(
      schema,
      Vector("p0"),
      Vector(
        ParagraphNode(NodeId("p0"), Vector(NodeId("box"))),
        TextBoxNode(NodeId("box"), Length.pixels(100), Length.pixels(50), Vector(NodeId("in"))),
        ParagraphNode(NodeId("in"), Vector(NodeId("inner"))),
        TextBoxNode(NodeId("inner"), Length.pixels(50), Length.pixels(20), Vector(NodeId("q"))),
        ParagraphNode(NodeId("q"), Vector(NodeId("q-t"))),
        TextNode(NodeId("q-t"), "innen")
      )
    )
    nested.left.toOption.get.map(_.render).mkString should include("the body, a header or a footer")
    an[EditorContractViolation] should be thrownBy TextBoxNode(
      NodeId("x"),
      Length.zero,
      Length.pixels(5)
    )
  }

  "The JSON of a document with a text box" should "come back as it went" in {
    val (session, _) = open()
    caret(session, "p2-t", 0)
    exec(
      session,
      SectionCommands.InsertTextBox,
      TextBoxInsert(
        Length.pixels(300),
        Length.pixels(120),
        Some(Floating(FloatAxis(FloatFrom.Margin, Length.pixels(40)), wrap = FloatWrap.InFront))
      )
    )
    exec(session, RichText.InsertText, "Kasten")
    val document = session.document
    val json     = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    json should include("\"width\":2857500")
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }
