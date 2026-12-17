package ember.editor.section

import ember.editor.core.*
import ember.editor.format.{ParagraphStyle, StyleId}
import ember.editor.history.HistoryCommands
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import SectionTestKit.*

/** Headers and footers of sections (docs/WORD-LEVEL-PLAN.md, 5.2.3 and 5.7.6, WL6): the stories
  * under the section nodes, which one a page shows, the commands that make, link and remove them,
  * and their JSON.
  */
final class HeaderFooterSpec extends AnyFlatSpec with Matchers:

  private val header  = HeaderFooterRole.Header
  private val footer  = HeaderFooterRole.Footer
  private val default = HeaderFooterVariant.Default
  private val first   = HeaderFooterVariant.First
  private val even    = HeaderFooterVariant.Even

  // Three sections: p0 | break b1 | p1 | break b2 | p2.
  private def threeSections(): EditorSession =
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p2-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    sections(session).length shouldBe 3
    session

  private def edit(session: EditorSession, target: HeaderFooterTarget): Unit =
    exec(session, SectionCommands.EditHeaderFooter, target) shouldBe CommandResult.Handled

  private def typeText(session: EditorSession, text: String): Unit =
    exec(session, RichText.InsertText, text) shouldBe CommandResult.Handled

  private def shown(session: EditorSession, section: Int, variant: HeaderFooterVariant) =
    HeaderFooters
      .storyOf(session.document, HeaderFooterTarget(header, variant, section))
      .map(story => textOf(session.document, story.id))

  "Editing a header where there is none" should "make it in the first section, with the caret in it" in {
    val session = threeSections()

    edit(session, HeaderFooterTarget(header, default, 2))
    typeText(session, "Kopf")

    val document = session.document
    val story    = HeaderFooters.storyOf(document, HeaderFooterTarget(header, default, 2)).get
    document.parentOf(story.id) shouldBe Some(FirstSectionNode.fixedId)
    textOf(document, story.id) shouldBe "Kopf"
    (0 to 2).map(shown(session, _, default)) shouldBe Vector.fill(3)(Some("Kopf"))
    Flow.storyOfPoint(
      document,
      session.selection.collect { case range: RangeSelection => range.focus }.get
    ) shouldBe story.id
    val paragraph = document.childrenOf(story.id).flatMap(document.node).head
    paragraph.asInstanceOf[ParagraphNode].format.get(ParagraphStyle) shouldBe
      Some(ParagraphStyle(StyleId("Header")))
  }

  it should "be one undo step with what was typed after it apart" in {
    val (session, _) = open()
    edit(session, HeaderFooterTarget(footer, default, 0))
    typeText(session, "Fuß")

    exec(session, HistoryCommands.Undo)
    HeaderFooters
      .storyOf(session.document, HeaderFooterTarget(footer, default, 0))
      .map(story => textOf(session.document, story.id)) shouldBe Some("")

    exec(session, HistoryCommands.Undo)
    HeaderFooters.storyOf(session.document, HeaderFooterTarget(footer, default, 0)) shouldBe None
  }

  "A section" should "show the nearest earlier section's story until it has its own" in {
    val session = threeSections()
    edit(session, HeaderFooterTarget(header, default, 0))
    typeText(session, "Eins")

    exec(
      session,
      SectionCommands.LinkHeaderFooter,
      HeaderFooterLink(HeaderFooterTarget(header, default, 1), linked = false)
    ) shouldBe CommandResult.Handled
    HeaderFooters.linked(session.document, HeaderFooterTarget(header, default, 1)) shouldBe false
    edit(session, HeaderFooterTarget(header, default, 1))
    typeText(session, "Zwei ")

    (0 to 2).map(shown(session, _, default)) shouldBe
      Vector(Some("Eins"), Some("Zwei Eins"), Some("Zwei Eins"))
    HeaderFooters.linked(session.document, HeaderFooterTarget(header, default, 2)) shouldBe true

    exec(
      session,
      SectionCommands.LinkHeaderFooter,
      HeaderFooterLink(HeaderFooterTarget(header, default, 1), linked = true)
    ) shouldBe CommandResult.Handled
    (0 to 2).map(shown(session, _, default)) shouldBe Vector.fill(3)(Some("Eins"))
    Flow.storyOfPoint(
      session.document,
      session.selection.collect { case range: RangeSelection => range.focus }.get
    ) shouldBe session.document.rootId
  }

  it should "get an empty story of its own when it unlinks from nothing" in {
    val session = threeSections()

    exec(
      session,
      SectionCommands.LinkHeaderFooter,
      HeaderFooterLink(HeaderFooterTarget(footer, first, 2), linked = false)
    )

    val own =
      HeaderFooters.ownOf(session.document, Sections.of(session.document)(2), footer, first)
    own.map(story => textOf(session.document, story.id)) shouldBe Some("")
    HeaderFooters.storyOf(session.document, HeaderFooterTarget(footer, first, 1)) shouldBe None
  }

  "Removing a header" should "take away the story the target's pages show" in {
    val session = threeSections()
    edit(session, HeaderFooterTarget(header, default, 1))
    typeText(session, "Kopf")

    exec(
      session,
      SectionCommands.RemoveHeaderFooter,
      HeaderFooterTarget(header, default, 2)
    ) shouldBe
      CommandResult.Handled

    (0 to 2).map(shown(session, _, default)) shouldBe Vector.fill(3)(None)
    exec(
      session,
      SectionCommands.RemoveHeaderFooter,
      HeaderFooterTarget(header, default, 2)
    ) shouldBe
      CommandResult.Pass
  }

  "Deleting a section break" should "delete its headers with it, and undo bring them back" in {
    val session = threeSections()
    exec(
      session,
      SectionCommands.LinkHeaderFooter,
      HeaderFooterLink(HeaderFooterTarget(header, default, 1), linked = false)
    )
    edit(session, HeaderFooterTarget(header, default, 1))
    typeText(session, "Zwei")
    val marker = Sections.of(session.document)(1).node.get
    val story  = HeaderFooters.own(session.document, marker).head.id

    exec(session, SectionCommands.RemoveSectionBreak, marker)
    session.document.contains(story) shouldBe false

    exec(session, HistoryCommands.Undo)
    session.document.contains(story) shouldBe true
    textOf(session.document, story) shouldBe "Zwei"
  }

  "Backspace at the start of a header" should "not take a section break away" in {
    val session = threeSections()
    exec(
      session,
      SectionCommands.LinkHeaderFooter,
      HeaderFooterLink(HeaderFooterTarget(header, default, 1), linked = false)
    )
    edit(session, HeaderFooterTarget(header, default, 1))

    exec(session, RichText.DeleteBackward)

    sections(session).length shouldBe 3
  }

  "The variant of a page" should "follow the title page, odd and even pages and the number" in {
    HeaderFooters.variantOf(titlePage = true, oddEven = true, first = true, number = 2) shouldBe
      first
    HeaderFooters.variantOf(titlePage = false, oddEven = true, first = true, number = 2) shouldBe
      even
    HeaderFooters.variantOf(titlePage = true, oddEven = true, first = false, number = 3) shouldBe
      default
    HeaderFooters.variantOf(titlePage = false, oddEven = false, first = false, number = 2) shouldBe
      default
  }

  "Different odd and even pages" should "be the document's, said by the first section" in {
    val session = threeSections()
    HeaderFooters.oddEven(session.document) shouldBe false

    exec(session, SectionCommands.SetOddEvenPages, true) shouldBe CommandResult.Handled
    HeaderFooters.oddEven(session.document) shouldBe true
    FirstSectionNode.of(session.document).get.setup.get(OddEvenPages) shouldBe
      Some(OddEvenPages(true))

    exec(session, SectionCommands.SetOddEvenPages, false)
    HeaderFooters.oddEven(session.document) shouldBe false
  }

  "Hyphenation" should "be the document's, said by the first section, and come back by undo" in {
    val session = threeSections()
    Hyphenation.of(session.document) shouldBe Hyphenation.off
    val on = Hyphenation(limit = 3)

    exec(session, SectionCommands.SetHyphenation, on) shouldBe CommandResult.Handled
    Hyphenation.of(session.document) shouldBe on
    FirstSectionNode.of(session.document).get.setup.get(Hyphenation) shouldBe Some(on)
    range(session, ("p0-t", 0), ("p2-t", 1))
    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(set = FormatSet.of(Hyphenation.off, TitlePage(true)))
    ) shouldBe CommandResult.Handled
    Hyphenation.of(session.document) shouldBe on

    exec(session, SectionCommands.SetHyphenation, Hyphenation.off)
    Hyphenation.of(session.document) shouldBe Hyphenation.off
    FirstSectionNode.of(session.document).get.setup.contains(Hyphenation.propertyId) shouldBe false
    exec(session, HistoryCommands.Undo)
    Hyphenation.of(session.document) shouldBe on
    an[EditorContractViolation] should be thrownBy Hyphenation(limit = -1)
    an[EditorContractViolation] should be thrownBy Hyphenation(zone = Some(Length.emu(-1)))
  }

  it should "be left out of a change of the page setup" in {
    val session = threeSections()
    range(session, ("p0-t", 0), ("p2-t", 1))
    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(set = FormatSet.of(OddEvenPages(true), TitlePage(true)))
    ) shouldBe CommandResult.Handled

    HeaderFooters.oddEven(session.document) shouldBe false
    Sections.of(session.document).map(_.setup.titlePage) shouldBe Vector(true, true, true)
  }

  "A section node" should "refuse odd and even pages, a story twice and anything but stories" in {
    val (session, _) = open()
    val document     = session.document
    val schema       = document.schema
    val marker       = SectionNode(NodeId("m"), FormatSet.of(OddEvenPages(true)))
    val twice        = SectionNode(NodeId("m"), FormatSet.empty, Vector(NodeId("h1"), NodeId("h2")))
    def story(id: String) = Vector(
      HeaderFooterNode(NodeId(id), header, default, Vector(NodeId(s"$id-p"))),
      ParagraphNode(NodeId(s"$id-p"), Vector(NodeId(s"$id-t"))),
      TextNode(NodeId(s"$id-t"), "")
    )
    def violations(nodes: Vector[EditorNode]) =
      build(schema, Vector("p0", "m"), paragraph("p0", "Text") ++ nodes).left.toOption
        .getOrElse(Vector.empty)
        .map(_.render)

    violations(Vector(marker)).mkString should include("odd and even pages")
    violations(Vector(SectionNode(NodeId("m"), FormatSet.of(Hyphenation())))).mkString should
      include("Hyphenation is the document's")
    violations(twice +: (story("h1") ++ story("h2"))).mkString should include(
      "one header for its default pages"
    )
    val stray = SectionNode(NodeId("m"), FormatSet.empty, Vector(NodeId("x")))
    violations(stray +: paragraph("x", "lose")).mkString should include(
      "headers and footers and nothing else"
    )
  }

  "A header" should "hold blocks and stand under a section" in {
    val (session, _) = open()
    val schema       = session.document.schema
    val runInStory   = Vector(
      SectionNode(NodeId("m"), FormatSet.empty, Vector(NodeId("h"))),
      HeaderFooterNode(NodeId("h"), header, default, Vector(NodeId("t"))),
      TextNode(NodeId("t"), "lose")
    )
    build(schema, Vector("p0", "m"), paragraph("p0", "Text") ++ runInStory).left.toOption
      .getOrElse(Vector.empty)
      .map(_.render)
      .mkString should include("holds blocks")
  }

  "The JSON of a document with headers and footers" should "come back as it went" in {
    val session = threeSections()
    edit(session, HeaderFooterTarget(header, default, 0))
    typeText(session, "Kopf")
    exec(
      session,
      SectionCommands.LinkHeaderFooter,
      HeaderFooterLink(HeaderFooterTarget(footer, even, 2), linked = false)
    )
    exec(session, SectionCommands.SetOddEvenPages, true)
    val document = session.document

    val json = DocumentJson
      .encodeToString(document, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), identity)
    json should include("\"role\":\"header\"")
    json should include("\"variant\":\"even\"")
    val back = DocumentJson
      .decodeString(json, document.schema, profile.json)
      .fold(errors => fail(errors.map(_.message).mkString("; ")), _.document)
    back.inDocumentOrder.toVector shouldBe document.inDocumentOrder.toVector
    back.inHeadOrder.toVector shouldBe document.inHeadOrder.toVector
    DocumentJson.encodeToString(back, profile.json) shouldBe Right(json)
  }
