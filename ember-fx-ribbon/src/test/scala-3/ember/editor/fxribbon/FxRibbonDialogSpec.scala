package ember.editor.fxribbon

import ember.editor.core.*
import ember.editor.fxtestkit.FxTestRuntime
import javafx.scene.control.{Label, TextArea}
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

/** The five dialogs of the ribbon's items on JavaFX (docs/RIBBON-PLAN.md, 10.7 and the gate of
  * RB5): opened by their controls, they show what the document has, say what is wrong with what was
  * typed, and change the document in one step. The browser's tests do the same things
  * (`ribbon.spec.mjs`).
  */
final class FxRibbonDialogSpec extends AnyFunSuite:

  private def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  private val pixel = FxRibbonFixture.Picture

  private def show(f: FxRibbonFixture, tab: String): Unit =
    fx(f.ribbon.select(tab))
    f.settle()

  private def undo(f: FxRibbonFixture): Unit =
    f.focusDocument()
    f.key(KeyCode.Z, control = true)

  test("The link dialog links a text of its own, reads an address, and edits the caret's link"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(14)
      f.focusDocument()
      show(f, "insert")
      f.click(f.command("link"))
      assert(fx(f.dialog.title) == "Link einfügen")
      // One group of fields needs no name beside the title.
      val labels = fx(
        f.all(f.dialog.native.getDialogPane.getContent).collect { case label: Label =>
          label.getText
        }
      )
      assert(labels.take(3) == Vector("Adresse", "Anzuzeigender Text", "QuickInfo"), labels)
      assert(f.dialogFocusOn("link-address"))
      // Without an address it says what is missing, and stays.
      f.applyDialog()
      assert(fx(f.dialog.error) == "Geben Sie eine Adresse ein.")
      // What a browser would run is no address.
      f.fill("link-address", "javascript:alert(1)")
      f.applyDialog()
      assert(fx(f.dialog.error).contains("javascript:alert(1)") && f.links.isEmpty)
      f.fill("link-address", "www.example.org")
      f.fill("link-text", "Beispiel")
      f.fill("link-title", "Ein Beispiel")
      f.keyInDialog(KeyCode.ENTER)
      assert(!f.dialogOpen)
      assert(f.links == Vector("https://www.example.org|Ein Beispiel|Beispiel"))
      assert(f.text.startsWith("Ein Satz hier.Beispiel") && f.documentFocused)
      // In the link the dialog edits it: its address is there, and there is no text to type.
      f.key(KeyCode.LEFT)
      f.click(f.command("link"))
      assert(fx(f.dialog.title) == "Link bearbeiten")
      assert(
        fx(f.dialog.values) == Map(
          "link-address" -> "https://www.example.org",
          "link-title"   -> "Ein Beispiel"
        )
      )
      f.fill("link-address", "name@example.org")
      f.applyDialog()
      assert(f.links == Vector("mailto:name@example.org|Ein Beispiel|Beispiel"))
      // Escape leaves the link as it is and gives the focus back.
      f.click(f.command("link"))
      f.fill("link-address", "https://example.org/anders")
      f.keyInDialog(KeyCode.ESCAPE)
      assert(!f.dialogOpen && f.documentFocused)
      assert(f.links == Vector("mailto:name@example.org|Ein Beispiel|Beispiel"))
      // The arrow beside the button takes the link away.
      f.click(f.menu("link"))
      f.click(f.command("remove-link"))
      assert(f.links.isEmpty)
      // A selected text is linked as it is.
      f.caret(0, 3)
      f.click(f.command("link"))
      assert(fx(f.dialog.control("link-text")).isEmpty)
      f.fill("link-address", "https://example.org/ein")
      f.applyDialog()
      assert(!f.dialogOpen && f.links == Vector("https://example.org/ein||Ein"))
      // And it was one step.
      undo(f)
      assert(f.links.isEmpty)
    }

  test("A picture comes by its address with its alternative text; the selected one shows its own"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(14)
      f.focusDocument()
      show(f, "insert")
      def ask(): Unit =
        f.click(f.menu("picture"))
        f.click(f.command("picture-url"))
        assert(fx(f.dialog.title) == "Bild aus Adresse")
      ask()
      assert(f.dialogFocusOn("picture-address"))
      f.applyDialog()
      assert(fx(f.dialog.error) == "Geben Sie eine Adresse ein.")
      // The profile takes pictures over https, as data and from a file here, and nothing else.
      f.fill("picture-address", "ftp://example.org/bild.png")
      f.applyDialog()
      assert(fx(f.dialog.error).contains("ftp://example.org/bild.png"))
      assert(f.pictureTexts.size == 1)
      f.fill("picture-address", pixel)
      f.fill("picture-alt", "Ein Punkt")
      f.applyDialog()
      assert(!f.dialogOpen && f.documentFocused)
      assert(f.pictureTexts == Vector(s"Ein Punkt|$pixel", s"Ein Bild|$pixel"))
      // With a picture selected the dialog is about that one.
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      f.settle()
      ask()
      assert(
        fx(f.dialog.values) == Map("picture-address" -> pixel, "picture-alt" -> "Ein Punkt")
      )
      f.fill("picture-alt", "Ein grauer Punkt")
      f.applyDialog()
      assert(f.pictureTexts == Vector(s"Ein grauer Punkt|$pixel", s"Ein Bild|$pixel"))
    }

  test("The alternative text is a text of several lines under the line that says what to write"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.focusDocument()
      fx(f.session.update(_.select(NodeSelection(Set(f.picture.id))): Unit))
      f.settle()
      show(f, "picture")
      f.click(f.command("alt-text"))
      assert(fx(f.dialog.title) == "Alternativtext")
      val area = fx(f.dialog.control("picture-alt").get).asInstanceOf[TextArea]
      assert(fx(area.getText) == "Ein Bild" && f.dialogFocusOn("picture-alt"))
      // The label is a sentence: it stands over the text and is as wide, and the dialog stays a
      // dialog.
      val pane  = fx(f.dialog.native.getDialogPane)
      val label = fx(
        f.all(pane.getContent)
          .collectFirst { case label: Label if label.getLabelFor eq area => label }
          .get
      )
      val (over, under) =
        fx((label.localToScene(label.getLayoutBounds), area.localToScene(area.getLayoutBounds)))
      assert(over.getMaxY <= under.getMinY + 0.5, s"$over $under")
      assert(math.abs(over.getMinX - under.getMinX) < 2 && over.getWidth <= under.getWidth + 1)
      assert(fx(pane.getWidth) < 560, fx(pane.getWidth))
      // The lines are one text to a screen reader.
      f.fill("picture-alt", "Ein grauer Punkt\nauf weißem Grund")
      f.applyDialog()
      assert(!f.dialogOpen)
      assert(f.pictureTexts == Vector(s"Ein grauer Punkt auf weißem Grund|$pixel"))
      // The picture is still the selection, and its tab the selected one.
      assert(fx(f.session.selection).contains(NodeSelection(Set(f.picture.id))))
      assert(f.selectedTab == "picture")
      // A picture that only decorates has none.
      f.click(f.command("alt-text"))
      f.fill("picture-alt", "")
      f.applyDialog()
      assert(f.pictureTexts == Vector(s"|$pixel"))
    }

  test("Insert Table asks for the size, and says what a size may be"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.caret(14)
      f.focusDocument()
      show(f, "insert")
      f.click(f.menu("table-grid"))
      f.click(f.command("insert-table-dialog"))
      assert(fx(f.dialog.title) == "Tabelle einfügen")
      val labels = fx(
        f.all(f.dialog.native.getDialogPane.getContent).collect { case label: Label =>
          label.getText
        }
      )
      assert(labels.take(3) == Vector("Tabellengröße", "Spaltenanzahl", "Zeilenanzahl"), labels)
      assert(fx(f.dialog.values) == Map("table-columns" -> "5", "table-rows" -> "2"))
      assert(f.dialogFocusOn("table-columns"))
      f.fill("table-columns", "64")
      f.applyDialog()
      assert(fx(f.dialog.error).contains("63"))
      f.fill("table-columns", "3")
      f.fill("table-rows", "vier")
      f.applyDialog()
      assert(fx(f.dialog.error).contains("500") && f.shapes == Vector("2x2"))
      f.fill("table-rows", "4")
      f.keyInDialog(KeyCode.ENTER)
      assert(!f.dialogOpen && f.documentFocused)
      assert(f.shapes == Vector("4x3", "2x2"))
    }

  test("Table Properties shows what the table has and changes what was changed, in one step"):
    FxRibbonFixture(new FxRibbonFixture()) { f =>
      f.focusDocument()
      f.caretInTable()
      f.settle()
      f.click(f.tab("table"))
      def ask(): Unit =
        f.click(f.command("table-properties"))
        assert(fx(f.dialog.title) == "Tabelleneigenschaften")
      ask()
      val sections = fx(
        f.all(f.dialog.native.getDialogPane.getContent).collect {
          case label: Label if label.getStyleClass.contains("ember-form-section") => label.getText
        }
      )
      assert(sections == Vector("Tabelle", "Zeile", "Spalte", "Zelle"))
      val before = fx(f.dialog.values)
      assert(
        before == Map(
          "table-width"   -> "",
          "table-place"   -> "start",
          "table-indent"  -> "0 cm",
          "table-header"  -> "false",
          "row-height"    -> "",
          "row-rule"      -> "at-least",
          "row-break"     -> "true",
          "column-width"  -> "",
          "cell-vertical" -> "top"
        )
      )
      // Nothing changed, nothing done: no step for undo.
      val document = fx(f.session.document)
      f.applyDialog()
      assert(!f.dialogOpen && (fx(f.session.document) eq document))
      ask()
      f.fill("row-height", "hoch")
      f.applyDialog()
      assert(fx(f.dialog.error) == "Höhe: keine gültige Maßangabe")
      assert(fx(f.session.document) eq document)
      val changed = Map(
        "table-width"   -> "50 %",
        "table-place"   -> "center",
        "table-header"  -> "true",
        "row-height"    -> "1 cm",
        "row-rule"      -> "exactly",
        "row-break"     -> "false",
        "column-width"  -> "3 cm",
        "cell-vertical" -> "center"
      )
      changed.foreach(f.fill(_, _))
      f.applyDialog()
      assert(!f.dialogOpen && f.documentFocused)
      ask()
      assert(fx(f.dialog.values) == before ++ changed)
      f.keyInDialog(KeyCode.ESCAPE)
      assert(!f.dialogOpen)
      // All of it was one step.
      val after = fx(f.session.document)
      undo(f)
      ask()
      assert(fx(f.dialog.values) == before)
      f.cancelDialog()
      assert(fx(f.session.document) ne after)
    }
