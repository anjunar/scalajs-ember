package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.history.History
import ember.editor.list.{ListExtension, ListNumberings, NumberingExtension}
import ember.editor.richtext.*
import ember.editor.table.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

final class DocumentActionsSpec extends AnyFunSuite:

  private final class Fixture(paragraphs: String*):
    val generator: NodeIdGenerator   = NodeIdGenerator.sequential("n")
    val resolver: FormatMarkResolver = FormatMarkResolver(ListNumberings, TablePlaces)
    val history: History             = new History()
    val resolved: ResolvedExtensions =
      ExtensionResolver.resolve(
        FormatExtension.richText(generator, UnicodeTextBoundaries, resolver) ++ Vector(
          ListExtension(generator),
          NumberingExtension(generator),
          TableExtension(generator),
          TableFormatExtension(),
          history
        )
      ) match
        case Right(value) => value
        case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))
    private val root           = NodeId("root")
    private val head           = NodeId("head")
    val session: EditorSession =
      EditorSession.create(
        Document.unsafe(
          resolved.schema,
          root,
          (RootNode(root, paragraphs.indices.map(index => NodeId(s"p$index")).toVector) +:
            paragraphs.zipWithIndex.toVector.flatMap { (content, index) =>
              Vector(
                ParagraphNode(NodeId(s"p$index"), Vector(NodeId(s"t$index"))),
                TextNode(NodeId(s"t$index"), content)
              )
            }) ++
            (DefaultTemplate.headOf(head) +: DefaultTemplate.nodes),
          Some(head)
        ),
        resolved,
        resolved.sessionConfig()
      ) match
        case Right(value) => value
        case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))
    var on: Boolean = true
    val actions = new DocumentActions(session, resolver, ActionText.German, Some(history), () => on)

    def select(from: (String, Int), to: (String, Int)): Unit =
      session.update(
        _.select(
          RangeSelection(
            Point.textBefore(NodeId(from._1), from._2),
            Point.textBefore(NodeId(to._1), to._2)
          )
        ): Unit
      ): Unit

    def selectBlock(block: String): Unit =
      val all = runs(block)
      select((all.head.id.value, 0), (all.last.id.value, all.last.text.length))

    def item[A <: ToolbarItem](id: String): A =
      actions.groups.flatMap(_.items).find(_.id == id).get.asInstanceOf[A]

    def runs(block: String): Vector[TextNode] =
      Flow
        .runs(session.document, NodeId(block))
        .flatMap(session.document.node)
        .collect { case run: TextNode => run }
        .toVector

  test("The groups follow Word's Home tab and take their labels from the text"):
    val fixture = Fixture("Hello world")
    assert(
      fixture.actions.groups
        .map(_.label) == Vector("Verlauf", "Formatvorlagen", "Schriftart", "Absatz", "Tabelle")
    )
    val ids = fixture.actions.groups.flatMap(_.items).map(_.id)
    assert(
      Seq(
        "undo",
        "style",
        "font-family",
        "font-size",
        "bold",
        "text-color",
        "highlight",
        "font-dialog",
        "alignment",
        "line-spacing",
        "bullets",
        "numbering",
        "multilevel",
        "number-headings",
        "restart-numbering",
        "continue-numbering",
        "indent-increase",
        "paragraph-dialog"
      ).forall(ids.contains)
    )
    assert(fixture.item[ToolbarAction]("bold").label == "Fett")

  test("Bold reads true, false or mixed from the selection and toggles it"):
    val fixture = Fixture("Hello world")
    fixture.select(("t0", 0), ("t0", 5))
    val bold = fixture.item[ToolbarAction]("bold")
    assert(bold.state().pressed.contains("false"))
    assert(bold.activate().isRight)
    assert(bold.state().pressed.contains("true"))
    fixture.selectBlock("p0")
    assert(fixture.item[ToolbarAction]("bold").state().pressed.contains("mixed"))
    assert(fixture.history.canUndo)

  test("The size box shows the resolved size, sets a new one and refuses what is not a size"):
    val fixture = Fixture("Hello world")
    fixture.select(("t0", 0), ("t0", 11))
    val size = fixture.item[ToolbarValue[Double]]("font-size")
    assert(size.state().current.contains(11.0))
    assert(size.parse("14,5").contains(14.5))
    assert(size.parse("big").isEmpty)
    assert(size.set(14.5).isRight)
    assert(fixture.item[ToolbarValue[Double]]("font-size").state().current.contains(14.5))
    assert(fixture.runs("p0").forall(_.marks.contains(FontSize.markId)))

  test("The font box sets a family; mixed families show no value"):
    val fixture = Fixture("Hello world")
    fixture.select(("t0", 0), ("t0", 5))
    val family = fixture.item[ToolbarValue[String]]("font-family")
    assert(family.set("Georgia").isRight)
    assert(fixture.item[ToolbarValue[String]]("font-family").state().current.contains("Georgia"))
    fixture.selectBlock("p0")
    assert(fixture.item[ToolbarValue[String]]("font-family").state().current.isEmpty)
    assert(fixture.item[ToolbarValue[String]]("font-family").suggestions().contains("Georgia"))

  test("The style gallery offers the template's gallery styles and applies one to the paragraph"):
    val fixture = Fixture("Title", "Body")
    fixture.select(("t0", 0), ("t0", 0))
    val gallery = fixture.item[ToolbarGallery[StyleId]]("style")
    val entries = gallery.entries()
    assert(entries.nonEmpty)
    val heading = entries.find(_.value == DefaultTemplate.heading(1)).get
    assert(heading.preview.size.exists(_ > 14.0 * 96 / 72))
    assert(gallery.choose(DefaultTemplate.heading(1)).isRight)
    assert(
      fixture
        .item[ToolbarGallery[StyleId]]("style")
        .state()
        .current
        .contains(DefaultTemplate.heading(1))
    )

  test("Alignment and line spacing are choices over the selected paragraphs"):
    val fixture = Fixture("One", "Two")
    fixture.select(("t0", 0), ("t1", 3))
    val align = fixture.item[ToolbarChoice[Align]]("alignment")
    assert(align.choose(Align.Center).isRight)
    assert(fixture.item[ToolbarChoice[Align]]("alignment").state().current.contains(Align.Center))
    val spacing = fixture.item[ToolbarChoice[Int]]("line-spacing")
    assert(spacing.options.map(_.label).take(3) == Vector("1.0", "1.15", "1.5"))
    assert(spacing.choose(360).isRight)
    assert(fixture.actions.paragraph.lineSpacing.contains(Some(LineRule.Multiple(360))))

  test("Indent moves by half an inch and never before the margin"):
    val fixture = Fixture("One")
    fixture.select(("t0", 0), ("t0", 0))
    val more = fixture.item[ToolbarAction]("indent-increase")
    assert(more.activate().isRight)
    assert(more.activate().isRight)
    assert(fixture.actions.paragraph.indentStart.contains(Length.emu(Length.PerInch)))
    val less = fixture.item[ToolbarAction]("indent-decrease")
    assert(less.activate().isRight)
    assert(less.activate().isRight)
    assert(less.activate().isRight)
    assert(fixture.actions.paragraph.indentStart.contains(Length.zero))

  test("The font dialog reads the selection and sets only what changed, in one undo step"):
    val fixture = Fixture("Hello world")
    fixture.select(("t0", 0), ("t0", 11))
    val before = fixture.actions.font
    assert(before.bold.contains(false))
    assert(before.size.contains(11.0))
    val after = before.copy(
      bold = Some(true),
      size = Some(16),
      underline = Some(Some(UnderlineKind.Double)),
      color = Some(Color.rgb(0xc00000)),
      script = Some(Some(Script.Superscript))
    )
    assert(fixture.actions.applyFont(before, after).isRight)
    val now = fixture.actions.font
    assert(now.bold.contains(true))
    assert(now.size.contains(16.0))
    assert(now.underline.contains(Some(UnderlineKind.Double)))
    assert(now.color.contains(Color.rgb(0xc00000)))
    assert(now.script.contains(Some(Script.Superscript)))
    assert(now.italic.contains(false))
    assert(fixture.history.undo().isRight)
    assert(fixture.actions.font == before)

  test("The paragraph dialog sets indents, spacing and the line rule"):
    val fixture = Fixture("One", "Two")
    fixture.select(("t0", 0), ("t1", 3))
    val before = fixture.actions.paragraph
    val after  = before.copy(
      indentStart = Some(Length.points(36)),
      firstLine = Some(Length.points(-18)),
      spaceAfter = Some(Length.points(12)),
      lineSpacing = Some(Some(LineRule.Exactly(Length.points(18))))
    )
    assert(fixture.actions.applyParagraph(before, after).isRight)
    val now = fixture.actions.paragraph
    assert(now.indentStart.contains(Length.points(36)))
    assert(now.firstLine.contains(Length.points(-18)))
    assert(now.spaceAfter.contains(Length.points(12)))
    assert(now.lineSpacing.contains(Some(LineRule.Exactly(Length.points(18)))))

  test("Nothing runs while the editor takes no commands"):
    val fixture = Fixture("Hello")
    fixture.select(("t0", 0), ("t0", 5))
    fixture.on = false
    val bold = fixture.item[ToolbarAction]("bold")
    assert(!bold.state().enabled)
    assert(bold.activate().isLeft)
    assert(
      fixture.actions
        .applyFont(fixture.actions.font, fixture.actions.font.copy(bold = Some(true)))
        .isLeft
    )

  test("Colours and sizes parse as a person types them"):
    assert(DocumentActions.parseColor("Automatisch")("#C00000").contains(Some(0xc00000)))
    assert(DocumentActions.parseColor("Automatisch")("automatisch").contains(None))
    assert(DocumentActions.parseColor("Automatisch")("red").isEmpty)
    assert(DocumentActions.parsePoints("12 pt").contains(12.0))
    assert(DocumentActions.showPoints(10.5) == "10.5")
    assert(DocumentActions.showSpacing(276) == "1.15")

  test("The font dialog is a form of the selection; Apply sets what the user changed"):
    val fixture = Fixture("Hello world")
    fixture.select(("t0", 0), ("t0", 5))
    val dialog = fixture.item[ToolbarDialog]("font-dialog")
    val form   = dialog.form().toOption.get
    assert(form.title == "Schriftart")
    assert(form.initial("style") == "regular")
    assert(form.initial("size") == "11")
    assert(form.initial("color") == "auto")
    assert(form.initial("strike") == "false")
    val values = form.initial ++ Map(
      "style"      -> "bold-italic",
      "size"       -> "13,5",
      "underline"  -> "Double",
      "small-caps" -> "true"
    )
    assert(form.submit(values).isRight)
    val now = fixture.actions.font
    assert(now.bold.contains(true) && now.italic.contains(true))
    assert(now.size.contains(13.5))
    assert(now.underline.contains(Some(UnderlineKind.Double)))
    assert(now.smallCaps.contains(true))
    assert(now.strike.contains(false))
    assert(
      form.submit(form.initial ++ Map("size" -> "huge")).left.map(_.message) == Left(
        "Kein Schriftgrad: huge"
      )
    )

  test("A mixed selection leaves its mixed fields alone"):
    val fixture = Fixture("Hello world")
    fixture.select(("t0", 0), ("t0", 5))
    assert(fixture.item[ToolbarAction]("bold").activate().isRight)
    fixture.selectBlock("p0")
    val form = fixture.item[ToolbarDialog]("font-dialog").form().toOption.get
    assert(form.initial("style") == "")
    assert(form.submit(form.initial ++ Map("color" -> "#c00000")).isRight)
    assert(fixture.item[ToolbarAction]("bold").state().pressed.contains("mixed"))
    assert(fixture.actions.font.color.contains(Color.rgb(0xc00000)))

  test("The paragraph dialog reads and writes indents in centimetres and spacing in points"):
    val fixture = Fixture("One")
    fixture.select(("t0", 0), ("t0", 0))
    val form = fixture.item[ToolbarDialog]("paragraph-dialog").form().toOption.get
    assert(form.initial("indent-start") == "0 cm")
    assert(form.initial("special") == "none")
    val values = form.initial ++ Map(
      "indent-start" -> "1,27",
      "special"      -> "hanging",
      "by"           -> "0,635 cm",
      "space-after"  -> "6 pt",
      "line-rule"    -> "multiple",
      "line-at"      -> "1,15",
      "alignment"    -> "Justify"
    )
    assert(form.submit(values).isRight)
    val now = fixture.actions.paragraph
    assert(now.indentStart.contains(Length.emu(Length.PerInch / 2)))
    assert(now.firstLine.contains(Length.emu(-Length.PerInch / 4)))
    assert(now.spaceAfter.contains(Length.points(6)))
    assert(now.lineSpacing.contains(Some(LineRule.Multiple(276))))
    assert(now.alignment.contains(Align.Justify))
    val again = fixture.item[ToolbarDialog]("paragraph-dialog").form().toOption.get
    assert(again.initial("indent-start") == "1,27 cm")
    assert(again.initial("special") == "hanging")
    assert(again.initial("by") == "0,64 cm")
    assert(again.initial("line-at") == "1,15")
    assert(form.submit(form.initial ++ Map("indent-start" -> "wide")).isLeft)

  test("Measures read every unit and either separator"):
    val measures = Measures(ActionText.English)
    assert(measures.unit == "in")
    assert(measures.parse("0.5", "in").contains(Length.emu(Length.PerInch / 2)))
    assert(measures.parse("12,7 mm", "in").contains(Length.emu(Length.PerInch / 2)))
    assert(measures.parse("36pt", "in").contains(Length.points(36)))
    assert(measures.parse("1\"", "cm").contains(Length.emu(Length.PerInch)))
    assert(measures.show(Length.points(36), "in") == "0.5 in")
    assert(measures.parse("abc", "in").isEmpty)

  test("Numbering lists the selection, reads pressed from it, and restarts (WL3)"):
    val fixture = Fixture("one", "two", "three")
    fixture.select(("t0", 0), ("t1", 3))
    val numbering = fixture.item[ToolbarAction]("numbering")
    assert(numbering.state().pressed.contains("false"))
    assert(!fixture.item[ToolbarAction]("restart-numbering").state().enabled)
    assert(numbering.activate() == Right(()))
    assert(fixture.item[ToolbarAction]("numbering").state().pressed.contains("true"))
    assert(fixture.item[ToolbarAction]("bullets").state().pressed.contains("false"))
    assert(fixture.item[ToolbarAction]("restart-numbering").state().enabled)
    assert(fixture.item[ToolbarAction]("bullets").activate() == Right(()))
    assert(fixture.item[ToolbarAction]("bullets").state().pressed.contains("true"))
    assert(fixture.item[ToolbarAction]("numbering").label == "Nummerierung")

  test("Number headings numbers the heading styles and takes the numbers away again (WL3)"):
    val fixture  = Fixture("Title")
    val headings = fixture.item[ToolbarAction]("number-headings")
    assert(headings.state().pressed.contains("false"))
    assert(headings.activate() == Right(()))
    assert(fixture.item[ToolbarAction]("number-headings").state().pressed.contains("true"))
    assert(fixture.item[ToolbarAction]("number-headings").activate() == Right(()))
    assert(fixture.item[ToolbarAction]("number-headings").state().pressed.contains("false"))

  test("The table group inserts a table in Table Grid, merges, splits and sets its style (WL3)"):
    val fixture = Fixture("Before")
    fixture.select(("t0", 6), ("t0", 6))
    val insert = fixture.item[ToolbarAction]("insert-table")
    assert(insert.state().enabled)
    assert(!fixture.item[ToolbarAction]("insert-row-below").state().enabled)
    assert(insert.activate() == Right(()))
    val document = fixture.session.document
    val table    = document.inDocumentOrder.collectFirst { case found: TableNode => found }.get
    val grid     = Tables.grid(document, table.id).get
    assert((grid.rowCount, grid.columns) == (3, 3))
    assert(table.format.get(TableStyle).map(_.style).contains(DefaultTemplate.TableGrid))
    assert(!fixture.item[ToolbarAction]("insert-table").state().enabled)
    assert(fixture.item[ToolbarAction]("insert-row-below").state().enabled)
    assert(!fixture.item[ToolbarAction]("merge-cells").state().enabled)
    assert(!fixture.item[ToolbarAction]("split-cell").state().enabled)
    val styles = fixture.item[ToolbarChoice[StyleId]]("table-style")
    assert(styles.state().current.contains(DefaultTemplate.TableGrid))
    assert(styles.options.map(_.value).contains(DefaultTemplate.GridTable4))
    assert(styles.choose(DefaultTemplate.GridTable4) == Right(()))
    assert(
      fixture
        .item[ToolbarChoice[StyleId]]("table-style")
        .state()
        .current
        .contains(DefaultTemplate.GridTable4)
    )
    // A rectangle of cells merges into one, which splits again.
    val cells = grid.cells.map(_.map(_.id))
    fixture.session.update(_.select(TableSelection(table.id, cells(0)(0), cells(1)(1))): Unit)
    assert(fixture.item[ToolbarAction]("merge-cells").activate() == Right(()))
    assert(fixture.item[ToolbarAction]("split-cell").state().enabled)
    assert(fixture.item[ToolbarAction]("split-cell").activate() == Right(()))
    assert(!fixture.item[ToolbarAction]("split-cell").state().enabled)
    assert(fixture.item[ToolbarAction]("insert-row-below").activate() == Right(()))
    assert(Tables.grid(fixture.session.document, table.id).get.rowCount == 4)
    assert(fixture.item[ToolbarAction]("delete-table").activate() == Right(()))
    assert(fixture.session.document.inDocumentOrder.forall(!_.isInstanceOf[TableNode]))
    assert(fixture.item[ToolbarAction]("merge-cells").label == "Zellen verbinden")

  test(
    "The status counts the words of the body, follows edits and labels page, words and zoom (WL5)"
  ):
    val f      = Fixture("Ein  kurzer Satz.", "Noch zwei Wörter", "")
    val status = new DocumentStatus(f.session, f.actions, ActionText.German)
    assert(status.words == 6)
    f.select(("t0", 3), ("t0", 3))
    f.session.dispatch(RichText.InsertText, "e"): Unit
    assert(status.words == 6)
    f.session.dispatch(RichText.InsertText, " drei"): Unit
    assert(status.words == 7)
    assert(status.pageLabel(2, 12) == "Seite 3 von 12")
    assert(status.wordsLabel(1) == "1 Wort")
    assert(status.wordsLabel(7) == "7 Wörter")
    assert(status.zoomLabel(1.25) == "125 %")
    assert(DocumentStatus.count(Vector("zwei Hälf", "ten eines Wortes ")) == 4)

  test("The zoom buttons go by Word's steps and stop at the ends"):
    assert(DocumentStatus.nextZoom(1.0, up = true) == 1.25)
    assert(DocumentStatus.nextZoom(1.0, up = false) == 0.9)
    assert(DocumentStatus.nextZoom(1.33, up = true) == 1.5)
    assert(DocumentStatus.nextZoom(1.33, up = false) == 1.25)
    assert(DocumentStatus.nextZoom(2.0, up = true) == 2.5)
    assert(DocumentStatus.nextZoom(5.0, up = true) == 5.0)
    assert(DocumentStatus.nextZoom(0.1, up = false) == 0.1)

  // An A4 page with margins of 2.5 cm, as the ruler measures it.
  private val a4 = RulerPage(Length.emu(7560000), Length.emu(900000), Length.emu(6660000))

  private def emus(lengths: (Length, Length, Length)): (Int, Int, Int) =
    (lengths._1.toEmu, lengths._2.toEmu, lengths._3.toEmu)

  test("The ruler's markers move the indents as Word's do, and stay on the page (WL5)"):
    val plain = RulerState(a4, Length.zero, Length.zero, Length.zero, Vector.empty)
    assert(emus(plain.dragged(RulerMarker.FirstLine, Length.emu(1350000))) == (0, 0, 450000))
    // The hanging marker moves the start and leaves the first line where it was.
    assert(emus(plain.dragged(RulerMarker.Hanging, Length.emu(1260000))) == (360000, 0, -360000))
    assert(emus(plain.dragged(RulerMarker.Start, Length.emu(1260000))) == (360000, 0, 0))
    assert(emus(plain.dragged(RulerMarker.End, Length.emu(5940000))) == (0, 720000, 0))
    // The text keeps half a centimetre, and a marker stays on the page.
    assert(emus(plain.dragged(RulerMarker.End, Length.zero)) == (0, 5580000, 0))
    assert(emus(plain.dragged(RulerMarker.FirstLine, Length.emu(9000000))) == (0, 0, 5580000))
    assert(emus(plain.dragged(RulerMarker.FirstLine, Length.emu(-500))) == (0, 0, -900000))
    val hanging = plain.copy(indentStart = Length.emu(360000), firstLine = Length.emu(-360000))
    assert(hanging.at(RulerMarker.FirstLine) == Length.emu(900000))
    assert(hanging.at(RulerMarker.Hanging) == Length.emu(1260000))
    // The start marker moves both, as far as the end allows.
    assert(emus(hanging.dragged(RulerMarker.Start, Length.emu(1620000))) == (720000, 0, -360000))
    assert(emus(hanging.dragged(RulerMarker.Start, Length.emu(7000000))) == (5580000, 0, -360000))
    assert(
      RulerState.snap(Length.emu(1000000), Length.emu(900000), Length.emu(90000)).toEmu == 990000
    )
    assert(
      RulerState.snap(Length.emu(860000), Length.emu(900000), Length.emu(90000)).toEmu == 900000
    )
    assert(plain.defaultStops.size == 12)
    assert(plain.defaultStops.head == Length.emu(457200))
    val tabbed = plain.copy(tabs = Vector(RulerTab(Length.emu(1000000), TabAlign.Start)))
    assert(tabbed.defaultStops.head == Length.emu(1371600))
    assert(tabbed.at(tabbed.tabs.head) == Length.emu(1900000))

  test("The ruler sets the indents and tab stops of the selected paragraphs, a step each (WL5)"):
    val fixture = Fixture("Erster Absatz", "Zweiter Absatz", "Dritter Absatz")
    import fixture.*
    val ruler = new ParagraphRuler(session, actions, ActionText.German, () => on, () => Some(a4))
    assert(ruler.step == Length.emu(90000))
    assert(ruler.show(Length.emu(720000)) == "2 cm")
    val english = new ParagraphRuler(session, actions, ActionText.English, () => on, () => Some(a4))
    assert(english.step == Length.emu(Length.PerInch / 8))
    assert(
      new ParagraphRuler(session, actions, ActionText.German, () => on, () => None).state.isEmpty
    )
    select(("t0", 2), ("t1", 2))
    assert(ruler.drag(RulerMarker.FirstLine, Length.emu(1350000)).isRight)
    assert(actions.paragraph.firstLine.contains(Length.emu(450000)))
    assert(ruler.drag(RulerMarker.End, Length.emu(5940000)).isRight)
    assert(actions.paragraph.indentEnd.contains(Length.emu(720000)))
    // A drop where the marker stands changes nothing and makes no step.
    val steps = history.state.undo.size
    assert(ruler.drag(RulerMarker.End, Length.emu(5940000)).isRight)
    assert(history.state.undo.size == steps)

    def stops(block: Int): Vector[String] =
      actions.blocks
        .lift(block)
        .toVector
        .flatMap(_.tabStops.map(s => s"${s.align}@${s.position.toEmu}"))
    assert(ruler.addTab(Length.emu(2700000)).isRight)
    assert(stops(0) == Vector("Start@1800000"))
    assert(stops(1) == Vector("Start@1800000"))
    assert(ruler.state.get.tabs == Vector(RulerTab(Length.emu(1800000), TabAlign.Start)))
    assert(ruler.state.get.defaultStops.head == Length.emu(1828800))
    // Outside the body a click adds nothing.
    assert(ruler.addTab(Length.emu(500000)).isRight)
    assert(ruler.addTab(Length.emu(7000000)).isRight)
    assert(stops(0) == Vector("Start@1800000"))
    val tab = ruler.state.get.tabs.head
    assert(ruler.moveTab(tab, Length.emu(3060000)).isRight)
    assert(stops(0) == Vector("Start@2160000"))
    assert(ruler.addTab(Length.emu(1800000), TabAlign.End).isRight)
    assert(stops(1) == Vector("End@900000", "Start@2160000"))
    assert(ruler.removeTab(ruler.state.get.tabs.head).isRight)
    assert(stops(0) == Vector("Start@2160000"))
    // Dragged off the body, a stop is taken away.
    assert(ruler.moveTab(ruler.state.get.tabs.head, Length.emu(200000)).isRight)
    assert(stops(0).isEmpty)
    assert(stops(1).isEmpty)

    // Each change was one step: undoing them all brings the paragraphs back.
    (0 until 7).foreach(_ => session.dispatch(ember.editor.history.HistoryCommands.Undo, ()))
    assert(actions.paragraph.firstLine.contains(Length.zero))
    assert(actions.paragraph.indentEnd.contains(Length.zero))
    assert(stops(0).isEmpty)
    on = false
    assert(ruler.drag(RulerMarker.FirstLine, Length.emu(1350000)).isLeft)
