package ember.editor.pageactions

import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.format.DefaultTemplate
import ember.editor.history.{History, HistoryCommands}
import ember.editor.image.{ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.richtext.*
import ember.editor.section.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The Layout group and the Page Setup dialog (docs/WORD-LEVEL-PLAN.md, 5.12, WL5.5c). */
final class PageActionsSpec extends AnyFunSuite:

  private val addition = ProfileAddition(
    "pages",
    generator => Vector(SectionExtension(generator)),
    SectionJsonCodecs.json,
    SectionHtml.html
  )

  private final class Fixture(text: ActionText = ActionText.German):
    private val root      = NodeId("root")
    private val head      = NodeId("head")
    private val generator = NodeIdGenerator.sequential("g")
    val history           = new History()
    private val resolved  = ExtensionResolver
      .resolve(new DocumentProfile(additions = Vector(addition)).extensions(generator) :+ history)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    private val blocks = Vector("p0", "p1", "p2")
    private val nodes  = blocks.zipWithIndex.flatMap((name, index) =>
      Vector(
        ParagraphNode(
          NodeId(name),
          Vector(NodeId(s"$name-t")) ++ Option.when(index == 2)(NodeId("img"))
        ),
        TextNode(NodeId(s"$name-t"), s"Absatz $index")
      )
    ) :+ ImageNode(
      NodeId("img"),
      MediaReference(MediaUrlPolicy.default.parse("media/a.png").toOption.get, None),
      "Bild",
      None,
      PositivePixels.parse(120),
      PositivePixels.parse(80)
    )
    private val template = DefaultTemplate.nodes
    private val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, blocks.map(NodeId(_))) +: nodes) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session: EditorSession = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val actions = new PageActions(session, text)
    val group   = actions.group

    def caret(run: String, offset: Int): Unit =
      session.update(
        _.select(RangeSelection.caret(Point.textBefore(NodeId(run), offset))): Unit
      ): Unit

    def range(from: String, to: String): Unit =
      session.update(
        _.select(
          RangeSelection(Point.textBefore(NodeId(from), 0), Point.textBefore(NodeId(to), 1))
        ): Unit
      ): Unit

    def item[A <: ToolbarItem](id: String): A =
      group.items.find(_.id == id).get.asInstanceOf[A]

    def choice[A](id: String): ToolbarChoice[A] = item[ToolbarChoice[A]](id)

    def setups: Vector[PageSetup] = Sections.of(session.document).map(_.setup)

    def breakAt(run: String, kind: PageBreak = PageBreak.NextPage): Unit =
      caret(run, 0)
      assert(actions.insertBreak(kind) == Right(()))

    def undo(): Unit = session.dispatch(HistoryCommands.Undo, ()): Unit

  test("The group is Word's Layout group, labelled in German or English"):
    val f = Fixture()
    assert(f.group.label == "Layout")
    assert(
      f.group.items.map(_.id) ==
        Vector(
          "margins",
          "orientation",
          "page-size",
          "columns",
          "breaks",
          "line-numbers",
          "suppress-line-numbers",
          "hyphenation",
          "page-setup",
          "text-box",
          "position",
          "wrap-text"
        )
    )
    assert(
      f.group.items.map(_.label).take(4) == Vector(
        "Seitenränder",
        "Ausrichtung",
        "Format",
        "Spalten"
      )
    )
    val english = Fixture(ActionText.English)
    assert(
      english.group.items.map(_.label).take(4) == Vector(
        "Margins",
        "Orientation",
        "Size",
        "Columns"
      )
    )
    val own = Fixture(ActionText.German ++ Map("margins" -> "Ränder"))
    assert(own.group.items.head.label == "Ränder")

  test("The lists show the sections' setup and change the selected sections only"):
    val f = Fixture()
    f.caret("p0-t", 0)
    assert(f.choice[String]("margins").state().current == Some("normal"))
    assert(f.choice[Boolean]("orientation").state().current == Some(false))
    assert(f.choice[String]("page-size").state().current == Some("a4"))
    assert(f.choice[Int]("columns").state().current == Some(1))
    assert(f.choice[PageBreak]("breaks").state() == ValueState(true, None))

    f.breakAt("p1-t")
    f.caret("p0-t", 0)
    assert(f.choice[Boolean]("orientation").choose(true) == Right(()))
    assert(f.choice[String]("margins").choose("narrow") == Right(()))
    assert(f.choice[String]("page-size").choose("letter") == Right(()))
    assert(f.choice[Int]("columns").choose(2) == Right(()))

    val Vector(first, second) = f.setups
    assert(first.size == PageSize.Letter.turned)
    assert(first.margins == PageMargins.Narrow)
    assert(first.columns.count == 2)
    assert(second == PageSetup.default)
    assert(f.choice[String]("page-size").state().current == Some("letter"))
    assert(f.choice[Boolean]("orientation").state().current == Some(true))

    // Over both sections the lists show nothing where they differ.
    f.range("p0-t", "p2-t")
    assert(f.choice[Boolean]("orientation").state().current == None)
    assert(f.choice[String]("margins").state().current == None)
    assert(f.choice[Boolean]("orientation").choose(false) == Right(()))
    assert(f.setups.map(_.size) == Vector(PageSize.Letter, PageSize.A4))

  test("The Line Numbers list numbers the selected sections, the action leaves paragraphs out"):
    val f = Fixture()
    f.breakAt("p1-t")
    f.caret("p0-t", 0)
    val lines = f.choice[String]("line-numbers")
    assert(
      lines.options.map(_.label) == Vector(
        "Keine",
        "Fortlaufend",
        "Jede Seite neu beginnen",
        "Jeden Abschnitt neu beginnen"
      )
    )
    assert(lines.state().current == Some("none"))

    assert(lines.choose("section") == Right(()))
    assert(
      LineNumbering.of(f.session.document) ==
        Vector(LineNumbering(restart = LineNumberRestart.EachSection), LineNumbering.off)
    )
    assert(lines.state().current == Some("section"))
    f.undo()
    assert(LineNumbering.of(f.session.document) == Vector(LineNumbering.off, LineNumbering.off))

    // A section that numbers keeps its step when the restart changes.
    f.session.dispatch(
      SectionCommands.ChangePageSetup,
      PageSetupChange(FormatSet.of(LineNumbering(countBy = 5)))
    ): Unit
    assert(lines.state().current == Some("page"))
    assert(lines.choose("continuous") == Right(()))
    assert(
      LineNumbering.of(f.session.document).head ==
        LineNumbering(countBy = 5, restart = LineNumberRestart.Continuous)
    )
    f.range("p0-t", "p2-t")
    assert(lines.state().current == None)
    assert(lines.choose("none") == Right(()))
    assert(LineNumbering.of(f.session.document) == Vector(LineNumbering.off, LineNumbering.off))

    val suppress = f.item[ToolbarAction]("suppress-line-numbers")
    f.caret("p0-t", 0)
    assert(suppress.label == "Für aktuellen Absatz unterdrücken")
    assert(suppress.state() == CommandState(true, Some("false")))
    assert(suppress.activate() == Right(()))
    assert(suppress.state() == CommandState(true, Some("true")))
    def own(block: String) = f.session.document.node(NodeId(block)).collect {
      case paragraph: ParagraphNode => paragraph.format.get(SuppressLineNumbers)
    }
    assert(own("p0") == Some(Some(SuppressLineNumbers(true))))
    assert(own("p1") == Some(None))
    assert(suppress.activate() == Right(()))
    assert(own("p0") == Some(None))

  test("The Hyphenation list turns the document's hyphenation on and off, as one step"):
    val f           = Fixture()
    val hyphenation = f.choice[Boolean]("hyphenation")
    f.caret("p1-t", 0)
    assert(hyphenation.options.map(_.label) == Vector("Keine", "Automatisch"))
    assert(hyphenation.state().current == Some(false))
    assert(hyphenation.choose(true) == Right(()))
    assert(Hyphenation.of(f.session.document) == Hyphenation())
    assert(hyphenation.state().current == Some(true))
    f.undo()
    assert(Hyphenation.of(f.session.document) == Hyphenation.off)
    assert(hyphenation.choose(false) == Right(()))
    assert(Hyphenation.of(f.session.document) == Hyphenation.off)

  test("Wrap Text floats the selected picture or puts it in its line, as one step (WL9)"):
    val f        = Fixture()
    val wrap     = f.choice[String]("wrap-text")
    def floating = f.session.document.node(NodeId("img")).collect { case image: ImageNode =>
      image.format.get(Floating)
    }
    f.caret("p0-t", 0)
    assert(!wrap.state().enabled)
    assert(wrap.choose("square").isLeft)
    f.session.update(_.select(NodeSelection(Set(NodeId("img")))): Unit): Unit
    assert(wrap.options.map(_.label).take(2) == Vector("Mit Text in Zeile", "Quadrat"))
    assert(wrap.state() == ValueState(true, Some("inline")))
    assert(wrap.choose("top-and-bottom") == Right(()))
    assert(floating == Some(Some(Floating(wrap = FloatWrap.TopAndBottom))))
    assert(wrap.state().current == Some("top-and-bottom"))
    assert(wrap.choose("behind") == Right(()))
    assert(floating == Some(Some(Floating(wrap = FloatWrap.Behind))))
    f.undo()
    assert(floating == Some(Some(Floating(wrap = FloatWrap.TopAndBottom))))
    assert(wrap.choose("inline") == Right(()))
    assert(floating == Some(None))
    assert(wrap.choose("inline") == Right(()))

  test("Position aligns the selected picture in the margins, floating square from its line (WL9)"):
    val f        = Fixture()
    val position = f.choice[String]("position")
    def floating = f.session.document.node(NodeId("img")).collect { case image: ImageNode =>
      image.format.get(Floating)
    }
    f.session.update(_.select(NodeSelection(Set(NodeId("img")))): Unit): Unit
    assert(position.options.length == 9)
    assert(position.options.map(_.label).head == "Oben links")
    assert(position.state() == ValueState(true, None))
    assert(position.choose("bottom-end") == Right(()))
    val placed = Floating(
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
      FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
      FloatWrap.Square
    )
    assert(floating == Some(Some(placed)))
    assert(position.state().current == Some("bottom-end"))
    assert(f.choice[String]("wrap-text").choose("in-front") == Right(()))
    assert(position.choose("top-center") == Right(()))
    assert(
      floating == Some(
        Some(
          placed.copy(
            horizontal = FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center)),
            vertical = FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Start)),
            wrap = FloatWrap.InFront
          )
        )
      )
    )

  test("Text Box puts a text box at the caret and the caret into it, as one step (WL9)"):
    val f     = Fixture()
    val box   = f.item[ToolbarAction]("text-box")
    def boxes = f.session.document.nodes.toVector.collect { case found: TextBoxNode => found }
    def story = f.session.selection.collect { case range: RangeSelection =>
      Flow.storyOfPoint(f.session.document, range.focus)
    }
    assert(box.label == "Textfeld")
    assert(Fixture(ActionText.English).item[ToolbarAction]("text-box").label == "Text Box")
    f.session.update(_.select(NodeSelection(Set(NodeId("img")))): Unit): Unit
    assert(!box.state().enabled)
    f.caret("p1-t", 3)
    assert(box.state().enabled)
    assert(box.activate() == Right(()))
    assert(boxes.length == 1)
    assert(boxes.head.floating == Some(Floating(wrap = FloatWrap.Square)))
    assert(f.session.document.parentOf(boxes.head.id) == Some(NodeId("p1")))
    assert(story == Some(boxes.head.id))
    // No box in a box.
    assert(!box.state().enabled)
    f.undo()
    assert(boxes.isEmpty)

  test("Each choice is one step of the history"):
    val f = Fixture()
    f.caret("p0-t", 0)
    f.choice[String]("margins").choose("wide"): Unit
    assert(f.setups.head.margins == PageMargins.Wide)
    f.undo()
    assert(f.setups.head.margins == PageMargins.Normal)
    f.session.dispatch(HistoryCommands.Redo, ()): Unit
    assert(f.setups.head.margins == PageMargins.Wide)

  test("The breaks insert a page or column break or a section break"):
    val f = Fixture()
    f.breakAt("p1-t", PageBreak.Page)
    assert(f.session.document.nodes.exists {
      case node: BreakNode => node.kind == BreakKind.Page
      case _               => false
    })
    f.breakAt("p2-t", PageBreak.Continuous)
    assert(
      Sections.of(f.session.document).map(_.start) == Vector(
        SectionStart.NextPage,
        SectionStart.Continuous
      )
    )

  test("The dialog shows the shared values and empty fields where the sections differ"):
    val f = Fixture()
    f.breakAt("p1-t")
    f.caret("p0-t", 0)
    f.choice[String]("margins").choose("wide"): Unit
    val one = f.actions.form.initial
    assert(one("margin-top") == "2,54 cm")
    assert(one("margin-start") == "5,08 cm")
    assert(one("page-size") == "a4")
    assert(one("page-width") == "21 cm")
    assert(one("orientation") == "portrait")
    assert(one("title-page") == "false")
    assert(one("vertical-alignment") == "Top")
    assert(one("apply-to") == "selected")

    f.range("p0-t", "p2-t")
    val both = f.actions.form.initial
    assert(both("margin-top") == "")
    assert(both("margin-bottom") == "")
    assert(both("page-width") == "21 cm")

  test("The dialog changes what the user changed in each selected section and keeps the rest"):
    val f = Fixture()
    f.breakAt("p1-t")
    f.caret("p0-t", 0)
    f.choice[String]("margins").choose("wide"): Unit
    f.range("p0-t", "p2-t")
    val form   = f.actions.form
    val values = form.initial ++ Map("margin-top" -> "4 cm", "orientation" -> "landscape")
    assert(form.submit(values) == Right(()))
    val Vector(first, second) = f.setups
    assert(first.margins == PageMargins.Wide.copy(top = Length.millimetres(40)))
    assert(second.margins == PageMargins.Normal.copy(top = Length.millimetres(40)))
    assert(first.size == PageSize.A4.turned && second.size == PageSize.A4.turned)
    f.undo()
    assert(f.setups.map(_.margins) == Vector(PageMargins.Wide, PageMargins.Normal))

  test("The dialog takes typed paper lengths, refuses what is not a length and margins too wide"):
    val f = Fixture(ActionText.English)
    f.caret("p0-t", 0)
    val form = f.actions.form
    assert(form.initial("page-width").endsWith(" in"))
    assert(
      form.submit(form.initial ++ Map("page-width" -> "20 cm", "page-height" -> "25cm")) == Right(
        ()
      )
    )
    assert(f.setups.head.size == PageSize(Length.millimetres(200), Length.millimetres(250)))
    assert(f.actions.form.initial("page-size") == "custom")
    assert(form.submit(form.initial ++ Map("margin-top" -> "viel")).isLeft)
    val tooWide = f.actions.form
    assert(
      tooWide.submit(tooWide.initial ++ Map("margin-start" -> "10 cm", "margin-end" -> "9.5 cm")) ==
        Left(ToolbarFailure("The margins leave no room for the text."))
    )
    assert(f.setups.head.size == PageSize(Length.millimetres(200), Length.millimetres(250)))

  test("The dialog for the whole document applies every value it shows"):
    val f = Fixture()
    f.breakAt("p1-t")
    f.caret("p2-t", 0)
    f.choice[String]("margins").choose("narrow"): Unit
    f.caret("p0-t", 0)
    val form = f.actions.form
    assert(
      form.submit(form.initial ++ Map("apply-to" -> "whole", "title-page" -> "true")) == Right(())
    )
    assert(f.setups.map(_.margins) == Vector(PageMargins.Normal, PageMargins.Normal))
    assert(f.setups.map(_.titlePage) == Vector(true, true))

  test("A dialog left alone changes nothing and adds no step to the history"):
    val f = Fixture()
    f.caret("p0-t", 0)
    val before = f.session.document
    val form   = f.actions.form
    assert(form.submit(form.initial) == Right(()))
    assert(f.session.document eq before)
    assert(!f.history.canUndo)

  test("The ruler stands over the page of the caret's section, its body or first column (WL5)"):
    val f = Fixture()
    f.caret("p0-t", 0)
    val a4    = PageSetup.default
    val plain = PageActions.pageOf(f.session).get
    assert(plain.width == a4.size.width)
    assert(plain.bodyStart == a4.margins.start + a4.margins.gutter)
    assert(plain.bodyEnd == a4.size.width - a4.margins.end)
    f.breakAt("p1-t")
    f.caret("p2-t", 0)
    assert(f.choice[Boolean]("orientation").choose(true) == Right(()))
    assert(f.choice[Int]("columns").choose(2) == Right(()))
    val turned          = PageActions.pageOf(f.session).get
    val setup           = f.setups(1)
    val (offset, width) = setup.columnBoxes.head
    assert(turned.width == setup.size.width)
    assert(turned.bodyStart == setup.margins.start + offset)
    assert(turned.bodyEnd == setup.margins.start + offset + width)
    // The first section keeps its page.
    f.caret("p0-t", 0)
    assert(PageActions.pageOf(f.session).contains(plain))
    val ruler = PageActions.ruler(
      f.session,
      new ember.editor.actions.DocumentActions(
        f.session,
        ember.editor.format.FormatMarkResolver(),
        ActionText.German,
        Some(f.history),
        () => true
      ),
      ActionText.German,
      () => true
    )
    assert(ruler.flatMap(_.state).map(_.page).contains(plain))
