package ember.editor.actions

import ember.editor.core.*
import ember.editor.image.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The 13 items over the editor around the document (docs/RIBBON-PLAN.md, 5.6; D-RB19), against a
  * shell that keeps what was asked of it.
  */
final class ShellActionsSpec extends AnyFunSuite:

  private val done: Either[EditorError, Unit] = Right(())

  test("What a shell does not have makes no item"):
    val fixture = RibbonFixture("Hallo")
    val all     = new ShellActions(fixture.parts).items.map(_.id)
    assert(
      all == Vector(
        "cut",
        "copy",
        "paste",
        "paste-plain",
        "picture-file",
        "replace-picture",
        "view-mode",
        "show-ruler",
        "zoom-100",
        "zoom-page-width",
        "zoom-one-page",
        "zoom",
        "print"
      )
    )
    fixture.shell.reads = false
    assert(
      all.diff(new ShellActions(fixture.parts).items.map(_.id)) == Vector("paste", "paste-plain")
    )
    fixture.shell.withClipboard = false
    fixture.shell.canShowPages = false
    fixture.shell.ruler = None
    fixture.shell.prints = false
    assert(
      new ShellActions(fixture.parts).items.map(_.id) == Vector("picture-file", "replace-picture")
    )

  test("The clipboard's buttons ask the shell; copying works in a document that is only read"):
    val fixture = RibbonFixture("Hallo Welt")
    fixture.caret("t0", 2)
    assert(!fixture.state("cut").enabled && !fixture.state("copy").enabled)
    assert(fixture.state("paste").enabled)
    fixture.select(("t0", 0), ("t0", 5))
    for id <- Vector("cut", "copy", "paste", "paste-plain") do assert(fixture.press(id) == done, id)
    assert(fixture.shell.asked == Vector("cut", "copy", "paste", "paste-plain"))
    fixture.on = false
    assert(!fixture.state("cut").enabled && !fixture.state("paste").enabled)
    assert(fixture.state("copy").enabled)

  private def picture(width: Int, height: Int): PickedPicture =
    new PickedPicture(
      "baum.png",
      "image/png",
      "data:image/png;base64,AAAA",
      Some(width),
      Some(height)
    )

  test("A picture file goes into the text where the profile takes its address"):
    val fixture = RibbonFixture("Hallo")
    fixture.caret("t0", 5)
    fixture.shell.picture = Some(picture(1208, 400))
    assert(fixture.press("picture-file") == done)
    val image = fixture.nodes[ImageNode].head
    assert(image.src.value.startsWith("data:image/png"))
    // Wider than the text of a page: as wide as that, in its proportions.
    assert(image.width.map(_.value).contains(604) && image.height.map(_.value).contains(200))
    assert(fixture.shell.reported.isEmpty)

  test("A file is not offered where the document could not take it"):
    val fixture = new RibbonFixture(ActionText.German, Vector("Hallo"), MediaUrlPolicy.default)
    val offered = new ShellActions(fixture.parts).items.map(_.id)
    assert(!offered.contains("picture-file") && !offered.contains("replace-picture"))

  test("Where the profile refuses the store's address the user is told, and nothing changes"):
    val store: PictureStore = (_, answer) => answer(Right("http://example.org/baum.png"))
    val fixture = new RibbonFixture(ActionText.German, Vector("Hallo"), pictures = Some(store))
    fixture.caret("t0", 5)
    fixture.shell.picture = Some(picture(100, 100))
    val before = fixture.session.document
    assert(fixture.press("picture-file") == done)
    assert(fixture.session.document == before)
    assert(
      fixture.shell.reported.map(_.message)
        == Vector("baum.png: Dieses Dokument nimmt Bilder nur von Adressen.")
    )

  test("A store gives the file an address, and may say no"):
    var allowed             = true
    val store: PictureStore = (picture, answer) =>
      answer(
        if allowed then Right(s"https://example.org/${picture.name}")
        else Left(ToolbarFailure("Zu groß"))
      )
    val fixture = new RibbonFixture(ActionText.German, Vector("Hallo"), pictures = Some(store))
    fixture.caret("t0", 5)
    fixture.shell.picture = Some(picture(100, 50))
    assert(!fixture.state("replace-picture").enabled)
    assert(fixture.press("picture-file") == done)
    val image = fixture.nodes[ImageNode].head
    assert(image.src.value == "https://example.org/baum.png")
    fixture.session.update { tx =>
      tx.setSelection(Some(NodeSelection(Set(image.id)))): Unit
    }: Unit
    // Another file keeps the width the picture has and takes its own proportions.
    fixture.shell.picture =
      Some(new PickedPicture("haus.png", "image/png", "data:,", Some(200), Some(200)))
    assert(fixture.state("replace-picture").enabled)
    assert(fixture.press("replace-picture") == done)
    val replaced = fixture.nodes[ImageNode].head
    assert(replaced.id == image.id && replaced.src.value == "https://example.org/haus.png")
    assert(replaced.width.map(_.value).contains(100) && replaced.height.map(_.value).contains(100))
    allowed = false
    assert(fixture.press("replace-picture") == done)
    assert(fixture.shell.reported.map(_.message) == Vector("Zu groß"))

  test("The view, the ruler and the zoom are the shell's"):
    val fixture = RibbonFixture("Hallo")
    val view    = fixture.item[ToolbarChoice[Boolean]]("view-mode")
    val zoom    = fixture.number("zoom")
    assert(view.options.map(_.value) == Vector(true, false))
    assert(view.state() == ValueState(true, Some(true)))
    assert(zoom.state() == ValueState(true, Some(100.0)))
    assert(zoom.show(100) == "100 %")
    assert(zoom.parse("80 %").contains(80.0) && zoom.parse("80").contains(80.0))
    assert(zoom.next(Some(100), up = true) == 110 && zoom.within(1000) == 500)
    assert(zoom.set(80) == done)
    assert(fixture.shell.zoom == 0.8)
    assert(fixture.press("zoom-100") == done)
    assert(fixture.shell.zoom == 1)
    assert(fixture.press("zoom-page-width") == done && fixture.press("zoom-one-page") == done)
    assert(fixture.shell.asked == Vector("PageWidth", "OnePage"))
    assert(fixture.state("show-ruler").pressed.contains("true"))
    assert(fixture.press("show-ruler") == done)
    assert(fixture.shell.ruler.contains(false))
    assert(fixture.state("show-ruler").pressed.contains("false"))
    // The continuous view has no zoom and no ruler.
    assert(view.choose(false) == done)
    assert(!fixture.shell.pages)
    assert(zoom.state() == ValueState(false, None))
    assert(!fixture.state("show-ruler").enabled && !fixture.state("zoom-100").enabled)

  test("Printing asks the shell, also in a document that is only read"):
    val fixture = RibbonFixture("Hallo")
    fixture.on = false
    assert(fixture.state("print").enabled)
    assert(fixture.press("print") == done)
    assert(fixture.shell.asked == Vector("print"))
