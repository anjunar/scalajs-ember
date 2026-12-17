package ember.editor.fxdocumentcontrol

import ember.editor.actions.*
import ember.editor.core.*
import ember.editor.fxinput.FxEditorInput
import ember.editor.toolbar.ToolbarFailure
import javafx.scene.image.Image
import javafx.stage.FileChooser

import java.nio.file.Files

/** The [[FxDocumentEditor]] as the items around the document see it (docs/RIBBON-PLAN.md, 5.6;
  * D-RB19).
  */
private[fxdocumentcontrol] final class FxShell(
    editor: FxDocumentEditor,
    reported: String => Unit,
    pointed: (() => Unit) => Subscription
) extends EditorShell:

  private val text = RibbonText.over(editor.options.text)

  private def input: Either[EditorError, FxEditorInput] =
    Option(editor.editor).map(_.input).toRight(ToolbarFailure(text("not-available")))

  def clipboard: Option[ShellClipboard] = Some(buttons)

  private object buttons extends ShellClipboard:
    def canPaste: Boolean                       = true
    def cut(): Either[EditorError, Unit]        = input.flatMap(_.cut())
    def copy(): Either[EditorError, Unit]       = input.flatMap(_.copy())
    def paste(): Either[EditorError, Unit]      = input.flatMap(_.paste())
    def pastePlain(): Either[EditorError, Unit] = input.flatMap(_.pastePlainText())

  def canShowPages: Boolean           = editor.canShowPages
  def showsPages: Boolean             = editor.showsPages
  def showPages(on: Boolean): Boolean = editor.showPages(on)
  def zoom: Double                    = editor.zoom
  def setZoom(value: Double): Unit    = editor.setZoom(value)
  def rulerShown: Option[Boolean]     = editor.rulerShown
  def showRuler(on: Boolean): Unit    = editor.showRuler(on)

  /** A page as wide as the view with a little of the desk beside it; with a whole page as high as
    * the view as well.
    */
  def zoomToFit(fit: ZoomFit): Unit =
    for
      component <- Option(editor.editor)
      page      <- Option(component.view.content.lookup(".ember-fx-page"))
    do
      val seen   = component.view.scrollPane.getViewportBounds
      val box    = page.getLayoutBounds
      val desk   = 2 * FxShell.Desk
      val across = (seen.getWidth - desk) / box.getWidth
      val fitted = fit match
        case ZoomFit.PageWidth => across
        case ZoomFit.OnePage   => math.min(across, (seen.getHeight - desk) / box.getHeight)
      setZoom(math.max(0.1, (fitted * 100).floor / 100))

  /** Asks for a printer and prints the pages, where the page module prints. */
  def print: Option[() => Unit] =
    Option.when(editor.options.pagesInUse.exists(_.prints))(() => editor.printPages())

  def choosePicture: Option[PictureChooser] = Some(chooser)

  private object chooser extends PictureChooser:

    val scheme: String = "file"

    def choose(use: PickedPicture => Unit): Unit =
      val dialog = new FileChooser()
      dialog.setTitle(text("picture-file"))
      dialog.getExtensionFilters.add(
        new FileChooser.ExtensionFilter(
          text("pictures"),
          "*.png",
          "*.jpg",
          "*.jpeg",
          "*.gif",
          "*.bmp"
        )
      )
      Option(dialog.showOpenDialog(Option(editor.node.getScene).map(_.getWindow).orNull))
        .foreach(file => use(FxShell.picked(file)))

  def onPointerSelection(listener: () => Unit): Subscription = pointed(listener)

  def focusDocument(): Unit = editor.focus()

  def report(error: EditorError): Unit = reported(error.message)

private[fxdocumentcontrol] object FxShell:

  // What is left of the desk on each side of a page that fits.
  private val Desk = 16.0

  /** A picture file with its address and, where JavaFX reads it, its size. */
  def picked(file: java.io.File): PickedPicture =
    val source          = file.toURI.toString
    val image           = new Image(source)
    def size(d: Double) = Option.when(!image.isError && d > 0)(math.round(d).toInt)
    new PickedPicture(
      file.getName,
      Option(Files.probeContentType(file.toPath)).getOrElse("image/*"),
      source,
      size(image.getWidth),
      size(image.getHeight)
    )
