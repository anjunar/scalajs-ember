package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.image.*
import ember.editor.link.LinkNode
import ember.editor.richtext.*
import ember.editor.ribbon.Symbols
import ember.editor.table.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The 22 items over the document that a ribbon has and the toolbar has not (docs/RIBBON-PLAN.md,
  * 5.6; gate of RB2: each command tested, on both rows).
  */
final class RibbonItemsSpec extends AnyFunSuite:

  private val done: Either[EditorError, Unit] = Right(())

  private def sizes(fixture: RibbonFixture, block: String): Vector[Option[Double]] =
    fixture.runs(block).map(run => resolved(fixture, run).size.map(FontSettings.points))

  private def resolved(fixture: RibbonFixture, run: TextNode): ResolvedRunFormat =
    val document = fixture.session.document
    fixture.resolver.contextOf(document).run(document, run.id)

  private def bold(fixture: RibbonFixture, run: TextNode): Boolean =
    resolved(fixture, run).bold

  private def alignment(fixture: RibbonFixture, block: NodeId): Align =
    fixture.actions.alignmentOf(block)

  test("The items are there once, labelled in both languages, and none of them is the toolbar's"):
    for text <- Vector(ActionText.German, ActionText.English) do
      val fixture = new RibbonFixture(text, Vector("Hallo"))
      val items   = fixture.items
      val ids     = items.map(_.id)
      assert(items.size == 35)
      assert(ids.distinct == ids)
      assert(ids.intersect(fixture.actions.groups.flatMap(_.items).map(_.id)).isEmpty)
      items.foreach(item => assert(item.label != item.id, item.id))

  test("Nothing is enabled while the editor takes no command, and nothing then changes"):
    val fixture = RibbonFixture("Hallo Welt")
    fixture.select(("t0", 0), ("t0", 5))
    fixture.on = false
    val before = fixture.session.document
    fixture.actions.ribbonItems().foreach {
      case action: ToolbarAction =>
        assert(!action.state().enabled, action.id)
        if action.id != "format-painter" && action.id != "select-all" then
          assert(action.activate().isLeft, action.id)
      case dialog: ToolbarDialog => assert(!dialog.state().enabled, dialog.id)
      case number: ToolbarNumber =>
        assert(!number.state().enabled, number.id)
        assert(number.set(number.within(5)).isLeft, number.id)
      case grid: ToolbarGrid =>
        assert(!grid.state().enabled, grid.id)
        assert(grid.choose(2, 2).isLeft)
      case choice: ToolbarChoice[?]   => assert(!choice.state().enabled, choice.id)
      case gallery: ToolbarGallery[?] => assert(!gallery.state().enabled, gallery.id)
      case item                       => fail(item.id)
    }
    assert(fixture.session.document == before)

  // ---------------------------------------------------------------------------------------------
  // Text
  // ---------------------------------------------------------------------------------------------

  test("The format painter takes the formatting and puts it on the next selection, once"):
    val fixture = RibbonFixture("Hallo Welt", "Noch ein Satz")
    fixture.select(("t0", 0), ("t0", 5))
    assert(fixture.press("bold") == done)
    assert(fixture.state("format-painter").pressed.contains("false"))
    assert(fixture.press("format-painter") == done)
    assert(fixture.state("format-painter").pressed.contains("true"))
    fixture.select(("t1", 0), ("t1", 4))
    // Typing or a move of the caret does not paint; what the pointer selected does.
    assert(!fixture.runs("p1").exists(bold(fixture, _)))
    assert(fixture.actions.paint() == done)
    assert(fixture.runs("p1").filter(bold(fixture, _)).map(_.text) == Vector("Noch"))
    assert(fixture.state("format-painter").pressed.contains("false"))
    // Once: the next selection stays as it is.
    fixture.select(("t1", 0), ("t1", 4))
    assert(fixture.actions.paint() == done)
    assert(fixture.runs("p1").count(bold(fixture, _)) == 1)

  test("The format painter pressed again lets go"):
    val fixture = RibbonFixture("Hallo Welt", "Noch ein Satz")
    fixture.select(("t0", 0), ("t0", 5))
    fixture.press("bold"): Unit
    fixture.press("format-painter"): Unit
    assert(fixture.press("format-painter") == done)
    assert(fixture.state("format-painter").pressed.contains("false"))
    fixture.select(("t1", 0), ("t1", 4))
    fixture.actions.paint(): Unit
    assert(!fixture.runs("p1").exists(bold(fixture, _)))

  test("Larger and smaller go to the next of the usual sizes"):
    val fixture = RibbonFixture("Hallo Welt")
    fixture.select(("t0", 0), ("t0", 10))
    assert(sizes(fixture, "p0") == Vector(Some(11.0)))
    assert(fixture.press("grow-font") == done)
    assert(sizes(fixture, "p0") == Vector(Some(12.0)))
    assert(fixture.press("shrink-font") == done)
    assert(fixture.press("shrink-font") == done)
    assert(sizes(fixture, "p0") == Vector(Some(10.5)))

  test("Two sizes stay two, each a step larger, in one step of the history"):
    val fixture = RibbonFixture("Hallo Welt")
    fixture.select(("t0", 0), ("t0", 5))
    fixture.item[ToolbarValue[Double]]("font-size").set(20): Unit
    val run = fixture.runs("p0")
    assert(sizes(fixture, "p0") == Vector(Some(20.0), Some(11.0)))
    // From the middle of the first run to the middle of the second.
    fixture.select((run.head.id.value, 2), (run(1).id.value, 3))
    assert(fixture.press("grow-font") == done)
    assert(
      fixture.runs("p0").map(_.text).zip(sizes(fixture, "p0")) == Vector(
        "Ha"  -> Some(20.0),
        "llo" -> Some(22.0),
        " We" -> Some(12.0),
        "lt"  -> Some(11.0)
      )
    )
    // The same text is still selected.
    val range = fixture.session.selection.collect { case range: RangeSelection => range }.get
    assert(
      RangeFormatting.runsIn(fixture.session.document, range).map(_.text).mkString == "llo We"
    )
    fixture.undo()
    assert(sizes(fixture, "p0") == Vector(Some(20.0), Some(11.0)))

  test("Select all takes the whole text"):
    val fixture = RibbonFixture("Hallo", "Welt")
    fixture.caret("t0", 2)
    val before = fixture.session.document
    assert(fixture.press("select-all") == done)
    assert(
      fixture.session.selection.contains(
        RangeSelection(Point.textBefore(NodeId("t0"), 0), Point.textBefore(NodeId("t1"), 4))
      )
    )
    assert(fixture.session.document == before)

  test("A page break stands at the caret"):
    val fixture = RibbonFixture("Hallo Welt")
    fixture.caret("t0", 5)
    assert(fixture.press("page-break") == done)
    assert(fixture.nodes[BreakNode].map(_.kind) == Vector(BreakKind.Page))

  test("A symbol is typed in place of the selection"):
    val fixture = RibbonFixture("10 Euro")
    val symbols = fixture.item[ToolbarGallery[String]]("symbol")
    assert(symbols.entries().map(_.value) == Symbols.all)
    fixture.select(("t0", 3), ("t0", 7))
    assert(symbols.choose("€") == done)
    assert(fixture.textOf("p0") == "10 €")
    assert(symbols.state().current.isEmpty)

  test("The line stands between two paragraphs"):
    val fixture = RibbonFixture("Hallo", "Welt")
    fixture.caret("t0", 5)
    assert(fixture.press("rule") == done)
    assert(fixture.nodes[ThematicBreakNode].size == 1)
    fixture.undo()
    assert(fixture.nodes[ThematicBreakNode].isEmpty)

  // ---------------------------------------------------------------------------------------------
  // Links
  // ---------------------------------------------------------------------------------------------

  test("A link over the selection, its address changed, and the link taken away"):
    val fixture = RibbonFixture("Mehr auf der Seite")
    fixture.select(("t0", 0), ("t0", 4))
    assert(!fixture.state("remove-link").enabled)
    val form = fixture.form("link").toOption.get
    // A selection is linked as it stands: there is no text to ask for.
    assert(form.fields.map(_.key) == Vector("link-address", "link-title"))
    assert(fixture.submit("link", "link-address" -> "https://example.org/a") == done)
    val link = fixture.nodes[LinkNode]
    assert(link.map(_.target.url.value) == Vector("https://example.org/a"))
    assert(fixture.textOf("p0") == "Mehr auf der Seite")

    fixture.caret("t0", 2)
    assert(fixture.state("remove-link").enabled)
    assert(fixture.form("link").toOption.get.initial("link-address") == "https://example.org/a")
    assert(
      fixture.submit("link", "link-address" -> "https://example.org/b", "link-title" -> "Dort")
        == done
    )
    assert(
      fixture.nodes[LinkNode].map(link => (link.target.url.value, link.target.title)) ==
        Vector(("https://example.org/b", Some("Dort")))
    )
    assert(fixture.press("remove-link") == done)
    assert(fixture.nodes[LinkNode].isEmpty)
    assert(fixture.textOf("p0") == "Mehr auf der Seite")

  test("At a caret the dialog asks for the text to show and types it as a link, one step back"):
    val fixture = RibbonFixture("Siehe ")
    fixture.caret("t0", 6)
    val form = fixture.form("link").toOption.get
    assert(
      form.fields.map(_.key) == Vector("link-address", "link-text", "link-title")
    )
    assert(
      fixture.submit("link", "link-address" -> "https://example.org", "link-text" -> "hier") == done
    )
    val link = fixture.nodes[LinkNode].head
    assert(fixture.textOf("p0") == "Siehe hier")
    assert(
      link.children.flatMap(fixture.session.document.node).collect { case run: TextNode =>
        run.text
      }
        == Vector("hier")
    )
    // The caret stands behind the link: what is typed next is no part of it.
    fixture.session.dispatch(RichText.InsertText, " und dort").fold(e => fail(e.render), identity)
    assert(fixture.textOf("p0") == "Siehe hier und dort")
    assert(
      fixture
        .nodes[LinkNode]
        .head
        .children
        .flatMap(fixture.session.document.node)
        .collect { case run: TextNode => run.text } == Vector("hier")
    )
    fixture.undo()
    fixture.undo()
    assert(fixture.textOf("p0") == "Siehe ")
    assert(fixture.nodes[LinkNode].isEmpty)
    // Without a text the address itself is shown.
    assert(fixture.submit("link", "link-address" -> "https://example.org") == done)
    assert(fixture.textOf("p0") == "Siehe https://example.org")

  test("The link's dialog is called by what it does, and its one group of fields has no name"):
    val fixture = RibbonFixture("Mehr auf der Seite")
    fixture.select(("t0", 0), ("t0", 4))
    val form = fixture.form("link").toOption.get
    assert(form.title == "Link einfügen" && form.sections.map(_.label) == Vector(""))
    assert(fixture.submit("link", "link-address" -> "https://example.org/a") == done)
    fixture.caret("t0", 2)
    assert(fixture.form("link").toOption.get.title == "Link bearbeiten")

  test("An address is read as one types it: www and a mail address get their scheme"):
    val fixture = RibbonFixture("Siehe ")
    fixture.caret("t0", 6)
    assert(fixture.submit("link", "link-address" -> "www.example.org") == done)
    assert(fixture.nodes[LinkNode].map(_.target.url.value) == Vector("https://www.example.org"))
    // What was typed is what is shown.
    assert(fixture.textOf("p0") == "Siehe www.example.org")
    fixture.undo()
    assert(
      fixture.submit("link", "link-address" -> " anna@example.org ", "link-text" -> "Anna") == done
    )
    assert(fixture.nodes[LinkNode].map(_.target.url.value) == Vector("mailto:anna@example.org"))
    assert(fixture.textOf("p0") == "Siehe Anna")
    // What names its scheme, a path and a place in the page stay as they are.
    for same <- Vector(
        "https://example.org/a",
        "mailto:a@b.de",
        "seite.html#teil",
        "/docs/a@b.de",
        "#teil"
      )
    do assert(RibbonForms.address(same) == same)
    assert(RibbonForms.address("WWW.Example.org/Seite") == "https://WWW.Example.org/Seite")

  test("Without an address the dialogs say so, and nothing changes"):
    val fixture = RibbonFixture("Hallo")
    fixture.select(("t0", 0), ("t0", 5))
    val before = fixture.session.document
    val said   = Left("Geben Sie eine Adresse ein.")
    assert(fixture.submit("link", "link-address" -> "  ").left.map(_.message) == said)
    assert(fixture.submit("picture-url").left.map(_.message) == said)
    assert(fixture.session.document == before)

  test("An address the policy does not take is refused and changes nothing"):
    val fixture = RibbonFixture("Hallo")
    fixture.select(("t0", 0), ("t0", 5))
    val before = fixture.session.document
    assert(fixture.submit("link", "link-address" -> "javascript:alert(1)").isLeft)
    assert(fixture.submit("picture-url", "picture-address" -> "file:///C:/geheim.png").isLeft)
    assert(fixture.session.document == before)

  // ---------------------------------------------------------------------------------------------
  // The paragraph's numbers
  // ---------------------------------------------------------------------------------------------

  test("The indents are numbers in the language's unit"):
    val fixture = RibbonFixture("Hallo", "Welt")
    fixture.caret("t0", 1)
    val start = fixture.number("paragraph-indent-start")
    assert(start.state() == ValueState(true, Some(0.0)))
    assert(start.show(1.25) == "1,25 cm")
    assert(start.parse("2,5") == Some(2.5))
    assert(start.parse("2,5 cm") == Some(2.5))
    assert(start.parse("1 Zoll").isEmpty)
    assert(start.parse("800 cm").isEmpty)
    assert(start.set(1.25) == done)
    assert(start.state().current.contains(1.25))
    assert(start.next(start.state().current, up = true) == 1.5)
    assert(start.set(start.next(start.state().current, up = true)) == done)
    assert(fixture.actions.paragraph.indentStart.contains(Length.millimetres(15)))
    assert(fixture.number("paragraph-indent-end").set(2) == done)
    assert(fixture.actions.paragraph.indentEnd.contains(Length.millimetres(20)))
    // Over two paragraphs that differ the field is empty.
    fixture.select(("t0", 0), ("t1", 4))
    assert(start.state() == ValueState(true, None))

    val english = new RibbonFixture(ActionText.English, Vector("Hello"))
    english.caret("t0", 1)
    val inches = english.number("paragraph-indent-start")
    assert(inches.show(0.5) == "0.5 in")
    assert(inches.set(0.5) == done)
    assert(english.actions.paragraph.indentStart.contains(Length.ofUnits(0.5, Length.PerInch).get))

  test("The spacing is in points"):
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 1)
    for (id, read) <- Vector[(String, ParagraphSettings => Option[Length])](
        "paragraph-space-before" -> (_.spaceBefore),
        "paragraph-space-after"  -> (_.spaceAfter)
      )
    do
      val number = fixture.number(id)
      assert(number.set(6) == done)
      assert(number.state().current.contains(6.0))
      assert(number.show(6) == "6 pt")
      assert(number.next(Some(6), up = true) == 12)
      assert(number.next(Some(0), up = false) == 0)
      assert(read(fixture.actions.paragraph).contains(Length.points(6)))

  // ---------------------------------------------------------------------------------------------
  // Tables
  // ---------------------------------------------------------------------------------------------

  test("The grid inserts a table of its rows and columns in the Table Grid style"):
    val fixture = RibbonFixture("Hallo", "Welt")
    fixture.caret("t0", 5)
    val grid = fixture.item[ToolbarGrid]("table-grid")
    assert(grid.rows == 8 && grid.columns == 10)
    assert(grid.state().enabled)
    assert(grid.choose(2, 4) == done)
    assert(fixture.grid.cells.map(_.size) == Vector(4, 4))
    assert(
      fixture.grid.table.format.get(TableStyle).map(_.style).contains(DefaultTemplate.TableGrid)
    )
    // A table in a table is not offered: the caret now stands in one.
    assert(!grid.state().enabled)
    fixture.undo()
    assert(fixture.nodes[TableNode].isEmpty)

  test("The dialog inserts a table by its numbers and refuses what is none"):
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 5)
    val before = fixture.session.document
    val form   = fixture.form("insert-table-dialog").toOption.get
    // Word's dialog: five columns and two rows to start with, under Word's heading.
    assert(
      form.title == "Tabelle einfügen" && form.sections.map(_.label) == Vector("Tabellengröße")
    )
    assert(form.initial == Map("table-columns" -> "5", "table-rows" -> "2"))
    for bad <- Vector("0", "64", "zwei", "") do
      assert(fixture.submit("insert-table-dialog", "table-columns" -> bad).isLeft, bad)
    assert(fixture.session.document == before)
    assert(
      fixture.submit("insert-table-dialog", "table-columns" -> "3", "table-rows" -> "12") == done
    )
    assert(fixture.grid.cells.map(_.size) == Vector.fill(12)(3))

  private def withTable(): RibbonFixture =
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 5)
    fixture.item[ToolbarGrid]("table-grid").choose(3, 3): Unit
    fixture.caretIn(fixture.grid.cells(1)(1).id)
    fixture

  test("The header row goes on and off"):
    val fixture = withTable()
    assert(fixture.state("header-row") == CommandState(true, Some("false")))
    assert(fixture.press("header-row") == done)
    assert(fixture.grid.table.header)
    assert(fixture.state("header-row").pressed.contains("true"))
    assert(fixture.press("header-row") == done)
    assert(!fixture.grid.table.header)

  test("The column's alignment sets the paragraphs of the selected columns"):
    val fixture = withTable()
    val choice  = fixture.item[ToolbarChoice[Align]]("column-alignment")
    assert(choice.state() == ValueState(true, Some(Align.Start)))
    val kept = fixture.session.selection
    assert(choice.choose(Align.Center) == done)
    assert(fixture.session.selection == kept)
    assert(choice.state().current.contains(Align.Center))
    val aligned = fixture.grid.cells.map(
      _.map(cell =>
        Flow.blocks(fixture.session.document, cell.id).map(alignment(fixture, _)).toVector.distinct
      )
    )
    assert(
      aligned == Vector.fill(3)(
        Vector(Vector(Align.Start), Vector(Align.Center), Vector(Align.Start))
      )
    )
    fixture.undo()
    assert(choice.state().current.contains(Align.Start))
    // Outside a table there is no column.
    fixture.caret("t0", 1)
    assert(!choice.state().enabled)

  test("The table's properties: what was changed is set in one step, the rest stays"):
    val fixture = withTable()
    val form    = fixture.form("table-properties").toOption.get
    assert(form.sections.map(_.label) == Vector("Tabelle", "Zeile", "Spalte", "Zelle"))
    val before = fixture.session.document
    assert(form.submit(form.initial) == done)
    assert(fixture.session.document == before)

    assert(
      fixture.submit(
        "table-properties",
        "table-width"   -> "80 %",
        "table-place"   -> "center",
        "row-height"    -> "1,5",
        "row-rule"      -> "exactly",
        "row-break"     -> "false",
        "column-width"  -> "4",
        "cell-vertical" -> "center",
        "table-header"  -> "true"
      ) == done
    )
    val grid = fixture.grid
    assert(grid.table.format.get(TableWidth).map(_.width).contains(TableMeasure.Percent(80)))
    assert(grid.table.format.get(TableAlignment).map(_.align).contains(TableAlign.Center))
    assert(grid.table.header)
    val height = grid.rows(1).format.get(RowHeight).get
    assert(height.height == Length.millimetres(15) && height.rule == HeightRule.Exactly)
    assert(grid.rows(1).format.get(RowKeepTogether).exists(_.on))
    assert(grid.rows(0).format.get(RowHeight).isEmpty)
    val widths = grid.table.format.get(ColumnWidths).get.widths
    assert(widths.size == 3 && widths(1) == Length.millimetres(40))
    assert(
      grid.cells(1)(1).format.get(CellVerticalAlignment).map(_.align).contains(VerticalAlign.Center)
    )
    val again = fixture.form("table-properties").toOption.get.initial
    assert(again("table-width") == "80 %" && again("row-height") == "1,5 cm")
    assert(again("row-rule") == "exactly" && again("column-width") == "4 cm")
    fixture.undo()
    assert(fixture.session.document == before)
    assert(fixture.submit("table-properties", "table-width" -> "breit").isLeft)
    assert(fixture.submit("table-properties", "row-height" -> "-2").isLeft)
    assert(fixture.session.document == before)

  // ---------------------------------------------------------------------------------------------
  // Pictures
  // ---------------------------------------------------------------------------------------------

  private def withPicture(): RibbonFixture =
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 5)
    assert(
      fixture.submit(
        "picture-url",
        "picture-address" -> "https://example.org/a.png",
        "picture-alt"     -> "Ein Baum"
      ) == done
    )
    val image = fixture.nodes[ImageNode].head
    fixture.session.update { tx =>
      tx.setSelection(Some(NodeSelection(Set(image.id)))): Unit
    }: Unit
    fixture

  test("A picture from an address, its address and its alternative text changed"):
    val fixture = withPicture()
    val image   = fixture.nodes[ImageNode].head
    assert(image.src.value == "https://example.org/a.png" && image.alt == "Ein Baum")
    assert(fixture.actions.picture.map(_.id).contains(image.id))
    // With a picture selected the dialog is about that one.
    assert(
      fixture.form("picture-url").toOption.get.initial("picture-address")
        == "https://example.org/a.png"
    )
    assert(fixture.submit("picture-url", "picture-address" -> "https://example.org/b.png") == done)
    assert(fixture.nodes[ImageNode].map(_.src.value) == Vector("https://example.org/b.png"))
    assert(fixture.submit("alt-text", "picture-alt" -> "Eine Eiche\nim Feld ") == done)
    assert(fixture.nodes[ImageNode].map(_.alt) == Vector("Eine Eiche im Feld"))
    assert(fixture.nodes[ImageNode].map(_.id) == Vector(image.id))
    // The dialogs' names, without the ellipsis of the buttons; the text's field says what to write.
    val alt = fixture.form("alt-text").toOption.get
    assert(alt.title == "Alternativtext" && alt.sections.map(_.label) == Vector(""))
    assert(alt.fields.collect { case lines: FormField.Lines =>
      lines.value
    } == Vector("Eine Eiche im Feld"))
    assert(alt.fields.head.label.startsWith("Was das Bild zeigt"))
    assert(fixture.form("picture-url").toOption.get.title == "Bild aus Adresse")
    // Emptied, the picture only decorates.
    assert(fixture.submit("alt-text", "picture-alt" -> " ") == done)
    assert(fixture.nodes[ImageNode].map(_.alt) == Vector(""))

  test("A picture's sides follow each other"):
    val fixture = withPicture()
    val width   = fixture.number("picture-width")
    val height  = fixture.number("picture-height")
    assert(width.state() == ValueState(true, None))
    fixture.session.dispatch(
      ImageCommands.UpdateImage,
      image => image.copy(width = PositivePixels.parse(400), height = PositivePixels.parse(200))
    ): Unit
    assert(width.show(width.state().current.get) == "10,58 cm")
    assert(width.set(5.29) == done)
    assert(
      fixture.nodes[ImageNode].map(image => (image.width.map(_.value), image.height.map(_.value)))
        == Vector((Some(200), Some(100)))
    )
    assert(height.set(1) == done)
    assert(
      fixture.nodes[ImageNode].map(image => (image.width.map(_.value), image.height.map(_.value)))
        == Vector((Some(76), Some(38)))
    )

  test("Without a picture its items are off"):
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 1)
    assert(!fixture.number("picture-width").state().enabled)
    assert(!fixture.item[ToolbarDialog]("alt-text").state().enabled)
    assert(fixture.form("alt-text").isLeft)
    assert(fixture.form("table-properties").isLeft)
