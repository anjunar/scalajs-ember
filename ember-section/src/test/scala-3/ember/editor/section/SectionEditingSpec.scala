package ember.editor.section

import ember.editor.core.*
import ember.editor.history.HistoryCommands
import ember.editor.richtext.*
import ember.editor.table.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import SectionTestKit.*

/** Sections and their breaks (docs/WORD-LEVEL-PLAN.md, 5.2.3, WL5): reading the sections of a body,
  * inserting and removing breaks, and the page setup of one section or all.
  */
final class SectionEditingSpec extends AnyFlatSpec with Matchers:

  "A body without breaks" should "be one section with Word's German page setup" in {
    val (session, _) = open()

    sections(session) shouldBe Vector("nextPage A4 portrait 3")
    val setup = Sections.of(session.document).head.setup
    setup shouldBe PageSetup.default
    setup.margins shouldBe PageMargins.Normal
    setup.bodyWidth shouldBe Length.millimetres(160)
    setup.bodyHeight shouldBe Length.millimetres(252)
    Sections.of(session.document).head.node shouldBe None
  }

  "Inserting a section break" should "split the block at the caret and put the break between" in {
    val (session, _) = open()
    caret(session, "p0-t", 5)

    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage) shouldBe
      CommandResult.Handled

    blocks(session) shouldBe "Erste · [nextPage] ·  Seite · Zweite Seite · Dritte Seite"
    sections(session) shouldBe Vector("nextPage A4 portrait 1", "nextPage A4 portrait 3")
    caretText(session) should endWith("@0")
  }

  it should "say the kind it was given" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)

    exec(session, SectionCommands.InsertSectionBreak, SectionStart.Continuous)

    blocks(session) shouldBe "Erste Seite · [continuous] · Zweite Seite · Dritte Seite"
    Sections.of(session.document).map(_.start) shouldBe
      Vector(SectionStart.NextPage, SectionStart.Continuous)
  }

  it should "be one undo step" in {
    val (session, _) = open()
    caret(session, "p0-t", 5)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.OddPage)

    exec(session, HistoryCommands.Undo)

    blocks(session) shouldBe "Erste Seite · Zweite Seite · Dritte Seite"
  }

  it should "do nothing inside a table, as Word allows breaks only at the body's level" in {
    val cell = Vector(
      TableNode(NodeId("t"), Vector(NodeId("r")), header = false),
      TableRowNode(NodeId("r"), Vector(NodeId("c"))),
      TableCellNode(NodeId("c"), Vector(NodeId("cp")))
    ) ++ paragraph("cp", "Zelle")
    val (session, _) = open(Vector("p0", "t"), paragraph("p0", "Vorher") ++ cell)
    caret(session, "cp-t", 2)

    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage) shouldBe
      CommandResult.Pass

    blocks(session) shouldBe "Vorher · Zelle"
  }

  "Backspace at the start of a section" should "take the break away and leave the text" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    // The caret stands at the start of the second half, behind the break.
    exec(session, RichText.DeleteBackward)

    blocks(session) shouldBe "Erste Seite · Zweite Seite · Dritte Seite"
    sections(session) shouldBe Vector("nextPage A4 portrait 3")
  }

  "Delete at the end of the block before a break" should "take the break away" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p0-t", 11)

    exec(session, RichText.DeleteForward)

    sections(session) should have length 1
    blocks(session) shouldBe "Erste Seite · Zweite Seite · Dritte Seite"
  }

  "Backspace inside text" should "delete a character as before" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p1-t", 3)

    exec(session, RichText.DeleteBackward)

    blocks(session) should include("Zwite Seite")
    sections(session) should have length 2
  }

  "Removing a break" should "merge its section into the one before, which keeps its setup" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageSize.A4.turned))
    )
    val marker = Sections.of(session.document)(1).node.get

    exec(session, SectionCommands.RemoveSectionBreak, marker)

    sections(session) shouldBe Vector("nextPage A4 portrait 3")
  }

  "Changing the page setup" should "change the section of the caret and the ones after it inherit" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageSize.A4.turned))
    )
    caret(session, "p2-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.Continuous)

    sections(session) shouldBe Vector(
      "nextPage A4 portrait 1",
      "nextPage A4 landscape 1",
      "continuous A4 landscape 1"
    )
  }

  it should "put the first section's setup in the head" in {
    val (session, _) = open()
    caret(session, "p0-t", 0)

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageSize.Letter, PageMargins.Narrow))
    )

    val first = FirstSectionNode.of(session.document).get
    session.document.parentOf(first.id) shouldBe Some(head)
    Sections.of(session.document).head.node shouldBe Some(FirstSectionNode.fixedId)
    sections(session) shouldBe Vector("nextPage Letter portrait 3")
    Sections.of(session.document).head.setup.margins shouldBe PageMargins.Narrow
  }

  it should "take a property back to the section before's" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageSize.A4.turned))
    )

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(clear = Set(PageSize.propertyId))
    )

    sections(session) shouldBe Vector("nextPage A4 portrait 1", "nextPage A4 portrait 2")
  }

  it should "keep a following section as it was when the one before changes (F-WL5S-1)" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p0-t", 0)

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageSize.A4.turned, PageMargins.Wide))
    )

    sections(session) shouldBe Vector("nextPage A4 landscape 1", "nextPage A4 portrait 2")
    Sections.of(session.document).map(_.setup.margins) shouldBe Vector(
      PageMargins.Wide,
      PageMargins.Normal
    )

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(clear = Set(PageSize.propertyId))
    )

    sections(session) shouldBe Vector("nextPage A4 portrait 1", "nextPage A4 portrait 2")
  }

  it should "set a property from each section's own setup" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    exec(session, SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(PageMargins.Wide)))

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(
        scope = SectionScope.Whole,
        each = setup => FormatSet.of(setup.margins.copy(top = Length.millimetres(40)))
      )
    )

    Sections.of(session.document).map(_.setup.margins) shouldBe Vector(
      PageMargins.Normal.copy(top = Length.millimetres(40)),
      PageMargins.Wide.copy(top = Length.millimetres(40))
    )
  }

  it should "change every section with the whole document as its scope" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageMargins.Wide), scope = SectionScope.Whole)
    )

    Sections.of(session.document).map(_.setup.margins) shouldBe Vector(
      PageMargins.Wide,
      PageMargins.Wide
    )
  }

  it should "change every section a selection touches" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p2-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    range(session, ("p1-t", 2), ("p2-t", 2))

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(PageSize.A4.turned))
    )

    sections(session).map(_.split(' ')(2)) shouldBe Vector("portrait", "landscape", "landscape")
  }

  it should "never give the first section a break" in {
    val (session, _) = open()
    caret(session, "p0-t", 0)

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(SectionBreak(SectionStart.OddPage), PageSize.A5))
    )

    FirstSectionNode.of(session.document).get.setup.contains(SectionBreak.propertyId) shouldBe false
    Sections.of(session.document).head.setup.size shouldBe PageSize.A5
  }

  "Setting how a section starts" should "change its break and leave the first section alone" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p1-t", 0)

    exec(session, SectionCommands.SetSectionStart, SectionStart.EvenPage)

    Sections.of(session.document).map(_.start) shouldBe Vector(
      SectionStart.NextPage,
      SectionStart.EvenPage
    )
  }

  "A section break" should "stand only among the body's blocks" in {
    val schema = session().document.schema
    val nested = Vector(
      TableNode(NodeId("t"), Vector(NodeId("r")), header = false),
      TableRowNode(NodeId("r"), Vector(NodeId("c"))),
      TableCellNode(NodeId("c"), Vector(NodeId("cp"), NodeId("s"))),
      SectionNode.of(NodeId("s"), SectionStart.NextPage)
    ) ++ paragraph("cp", "Zelle")

    build(schema, Vector("t"), nested).isLeft shouldBe true
    build(
      schema,
      Vector("p0", "s", "p1"),
      two :+ SectionNode.of(NodeId("s"), SectionStart.NextPage)
    ).isRight shouldBe true
  }

  it should "carry page properties only" in {
    val schema  = session().document.schema
    val foreign = SectionNode(NodeId("s"), FormatSet.of(ember.editor.format.KeepWithNext(true)))

    build(schema, Vector("p0", "s", "p1"), two :+ foreign).isLeft shouldBe true
  }

  "The first section's node" should "have its fixed id and no break" in {
    val schema = session().document.schema

    build(
      schema,
      Vector("p0"),
      paragraph("p0", "x"),
      Vector(FirstSectionNode(NodeId("other")))
    ).isLeft shouldBe true
    build(
      schema,
      Vector("p0"),
      paragraph("p0", "x"),
      Vector(
        FirstSectionNode(FirstSectionNode.fixedId, FormatSet.of(SectionBreak(SectionStart.OddPage)))
      )
    ).isLeft shouldBe true
    build(
      schema,
      Vector("p0"),
      paragraph("p0", "x"),
      Vector(FirstSectionNode(FirstSectionNode.fixedId, FormatSet.of(PageSize.A5)))
    ).isRight shouldBe true
  }

  "The columns of a page" should "share the body's width less the spaces between them" in {
    val setup = PageSetup.default.over(FormatSet.of(SectionColumns(2)))

    setup.columnBoxes shouldBe Vector(
      (Length.zero, Length.emu(2655000)),
      (Length.emu(3105000), Length.emu(2655000))
    )
    PageSetup(columns =
      SectionColumns(
        2,
        widths = Vector(Length.millimetres(100), Length.millimetres(50)),
        spaces = Vector(Length.millimetres(10))
      )
    ).columnBoxes shouldBe Vector(
      (Length.zero, Length.millimetres(100)),
      (Length.millimetres(110), Length.millimetres(50))
    )
  }

  "The label of a break" should "be Word's, in German and English" in {
    SectionLabels.label(SectionStart.NextPage, "de-DE") shouldBe "Abschnittsumbruch (Nächste Seite)"
    SectionLabels.label(SectionStart.Continuous, "en") shouldBe "Section Break (Continuous)"
    SectionLabels.key(SectionStart.OddPage) shouldBe "section.break.oddPage"
  }

  it should "be there in the other languages too, and in English for the rest" in {
    SectionLabels.label(SectionStart.NextPage, "fr-FR") shouldBe "Saut de section (page suivante)"
    SectionLabels.label(SectionStart.NextPage, "fi") shouldBe "Section Break (Next Page)"
  }

  "The label of a header" should "name the section where the document has several" in {
    def label(
        role: HeaderFooterRole,
        variant: HeaderFooterVariant,
        sections: Int,
        language: String
    ) = SectionLabels.label(role, variant, 2, sections, language)
    import HeaderFooterRole.{Footer, Header}
    import HeaderFooterVariant.{Default, Even, First}

    label(Header, Default, 1, "en") shouldBe "Header"
    label(Header, First, 3, "en") shouldBe "First Page Header -Section 2-"
    label(Footer, Even, 3, "de-DE") shouldBe "Gerade Fußzeile -Abschnitt 2-"
    label(Footer, First, 3, "es") shouldBe "Pie de primera página -Sección 2-"
  }

  "The section index" should "over random edits equal the sections read from scratch (WL5.6)" in {
    val starts  = Vector(SectionStart.NextPage, SectionStart.Continuous, SectionStart.OddPage)
    val changes = Vector(
      FormatSet.of(PageSize.A4.turned),
      FormatSet.of(PageMargins.Wide),
      FormatSet.of(SectionColumns(2))
    )
    for seed <- 1 to 30 do
      val random       = scala.util.Random(seed)
      val (session, _) = open()
      for round <- 1 to 30 do
        val runs = session.document.inDocumentOrder.collect { case run: TextNode => run }.toVector
        if runs.nonEmpty then
          val run = runs(random.nextInt(runs.size))
          session.update(
            _.select(
              RangeSelection.caret(Point.textBefore(run.id, random.nextInt(run.text.length + 1)))
            ): Unit
          ): Unit
        random.nextInt(9) match
          case 0 =>
            session.dispatch(
              SectionCommands.InsertSectionBreak,
              starts(random.nextInt(starts.size))
            ): Unit
          case 1 =>
            session.dispatch(
              SectionCommands.ChangePageSetup,
              PageSetupChange(changes(random.nextInt(changes.size)))
            ): Unit
          case 2 =>
            Sections.of(session.document).drop(1).headOption.flatMap(_.node).foreach { marker =>
              session.dispatch(SectionCommands.RemoveSectionBreak, marker): Unit
            }
          case 3 => session.dispatch(RichText.InsertParagraph): Unit
          case 4 => session.dispatch(RichText.DeleteBackward): Unit
          case 5 => session.dispatch(RichText.DeleteForward): Unit
          case 6 =>
            session.dispatch(
              SectionCommands.SetSectionStart,
              starts(random.nextInt(starts.size))
            ): Unit
          case _ => session.dispatch(RichText.InsertText, "x"): Unit
        withClue(s"seed $seed, round $round: ") {
          val kept = session.state.fields(SectionIndex)
          assert(kept.document.exists(_ eq session.document))
          assert(kept.sections == Sections.read(session.document))
          assert(Sections.of(session.document) == kept.sections)
        }
  }

  it should "keep the sections it had through a keystroke" in {
    val (session, _) = open()
    caret(session, "p1-t", 2)
    val before = session.state.fields(SectionIndex).sections
    exec(session, RichText.InsertText, "x")
    assert(session.state.fields(SectionIndex).sections eq before)
    assert(Sections.of(session.document) eq before)
  }

  "Line numbers" should "number the section of the caret, the section after it keeping none (WL9)" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    caret(session, "p0-t", 0)
    val numbered = LineNumbering(restart = LineNumberRestart.Continuous)

    exec(session, SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(numbered)))

    LineNumbering.of(session.document) shouldBe Vector(numbered, LineNumbering.off)
    exec(session, HistoryCommands.Undo)
    LineNumbering.of(session.document) shouldBe Vector(LineNumbering.off, LineNumbering.off)
  }

  it should "be inherited by a section that a break makes later" in {
    val (session, _) = open()
    caret(session, "p0-t", 0)
    exec(session, SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(LineNumbering())))
    caret(session, "p2-t", 0)

    exec(session, SectionCommands.InsertSectionBreak, SectionStart.Continuous)

    LineNumbering.of(session.document) shouldBe Vector(LineNumbering(), LineNumbering())
  }

  it should "be taken back to the section before's" in {
    val (session, _) = open()
    caret(session, "p1-t", 0)
    exec(session, SectionCommands.InsertSectionBreak, SectionStart.NextPage)
    exec(session, SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(LineNumbering())))

    exec(
      session,
      SectionCommands.ChangePageSetup,
      PageSetupChange(clear = Set(LineNumbering.propertyId))
    )

    LineNumbering.of(session.document) shouldBe Vector(LineNumbering.off, LineNumbering.off)
  }

  private def session(): EditorSession = open()._1

  private val two: Vector[EditorNode] = paragraph("p0", "Eins") ++ paragraph("p1", "Zwei")
