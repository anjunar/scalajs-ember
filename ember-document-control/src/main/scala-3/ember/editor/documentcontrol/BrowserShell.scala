package ember.editor.documentcontrol

import ember.editor.actions.*
import ember.editor.clipboard.{BrowserAsyncClipboard, BrowserClipboardController}
import ember.editor.core.*
import ember.editor.input.WriteIntent
import ember.editor.toolbar.ToolbarFailure
import org.scalajs.dom

import scala.concurrent.ExecutionContext
import scala.scalajs.js

/** The browser's [[DocumentEditor]] as the items around the document see it (docs/RIBBON-PLAN.md,
  * 5.6; D-RB19).
  */
private[documentcontrol] final class BrowserShell(
    editor: DocumentEditor,
    surface: dom.Element,
    controller: () => BrowserClipboardController,
    bars: Vector[dom.Element]
) extends EditorShell:

  private given ExecutionContext = ExecutionContext.parasitic

  private val text = RibbonText.over(editor.options.text)

  private def window: dom.Window =
    surface.ownerDocument.asInstanceOf[dom.HTMLDocument].defaultView

  private val asynchronous = new BrowserAsyncClipboard(window)

  def focusDocument(): Unit =
    if !editor.session.isDisposed then
      editor.focus()
      editor.selection.write(editor.session.selection, WriteIntent.Explicit): Unit

  def report(error: EditorError): Unit = editor.announce(error.message)

  // ---------------------------------------------------------------------------------------------
  // The clipboard (13.6)
  // ---------------------------------------------------------------------------------------------

  private object buttons extends ShellClipboard:

    val canPaste: Boolean = asynchronous.canRead

    def cut(): Either[EditorError, Unit]  = write(cut = true)
    def copy(): Either[EditorError, Unit] = write(cut = false)

    // The browser's own command, which writes every format, acts where the focus is.
    private def write(cut: Boolean): Either[EditorError, Unit] =
      if !editor.selection.scope.focusWithin then focusDocument()
      controller().copy(cut) match
        case Left(_) if asynchronous.canWrite =>
          controller().copyAsync(asynchronous, cut).foreach(_.left.foreach(report))
          Right(())
        case answer => answer

    def paste(): Either[EditorError, Unit]      = read("paste", plain = false)
    def pastePlain(): Either[EditorError, Unit] = read("paste", plain = true)

    // The browser may ask the user first, so the text comes later, to the selection there is then.
    private def read(id: String, plain: Boolean): Either[EditorError, Unit] =
      asynchronous.read(plain).foreach {
        case Right(data) => controller().paste(data).left.foreach(report)
        case Left(_)     =>
          val keys = ShortcutHints
            .chord(id)
            .fold("")(ShortcutHints.show(_, text, editor.keyboardIsMac))
          report(ToolbarFailure(text("paste-refused", keys)))
      }
      Right(())

  def clipboard: Option[ShellClipboard] = Some(buttons)

  // ---------------------------------------------------------------------------------------------
  // The view
  // ---------------------------------------------------------------------------------------------

  def canShowPages: Boolean           = editor.canShowPages
  def showsPages: Boolean             = editor.showsPages
  def showPages(on: Boolean): Boolean = editor.showPages(on)
  def zoom: Double                    = editor.zoom
  def setZoom(value: Double): Unit    = editor.setZoom(value)
  def rulerShown: Option[Boolean]     = editor.rulerShown
  def showRuler(on: Boolean): Unit    = editor.showRuler(on)

  /** The page the caret is on, or the first, as wide as the surface with a little of the desk
    * beside it; with a whole page as high as what is seen of the surface as well.
    */
  def zoomToFit(fit: ZoomFit): Unit =
    Option(surface.querySelector(".ember-page")).foreach { page =>
      val box    = page.getBoundingClientRect()
      val desk   = 2 * BrowserShell.Desk
      val across = (surface.clientWidth - desk) / (box.width / zoom)
      val fitted = fit match
        case ZoomFit.PageWidth => across
        case ZoomFit.OnePage   => math.min(across, (seen - desk) / (box.height / zoom))
      setZoom(math.max(0.1, (fitted * 100).floor / 100))
    }

  // How much of the document is seen at once: the height of what scrolls it, less the editor's own
  // bars where they share it.
  private def seen: Double =
    val scrolling = Iterator
      .iterate(surface)(_.asInstanceOf[js.Dynamic].parentElement.asInstanceOf[dom.Element])
      .takeWhile(_ != null)
      .find { element =>
        val overflow = window.getComputedStyle(element).overflowY
        (overflow == "auto" || overflow == "scroll") &&
        element.scrollHeight > element.clientHeight
      }
      .filter(_ ne surface.ownerDocument.documentElement)
    val height                 = scrolling.fold(window.innerHeight)(_.clientHeight.toDouble)
    val withBars               = scrolling.forall(scroller => bars.forall(scroller.contains))
    def high(bar: dom.Element) = bar.getBoundingClientRect().height
    if withBars then height - bars.map(high).sum else height

  /** Prints the window, in which the page view lays its pages out as sheets (WL5). */
  def print: Option[() => Unit] = Some(() => window.asInstanceOf[js.Dynamic].print(): Unit)

  // ---------------------------------------------------------------------------------------------
  // A picture file
  // ---------------------------------------------------------------------------------------------

  def choosePicture: Option[PictureChooser] = Some(chooser)

  private object chooser extends PictureChooser:

    val scheme: String = "data"

    def choose(use: PickedPicture => Unit): Unit =
      val input = surface.ownerDocument.createElement("input").asInstanceOf[dom.html.Input]
      input.`type` = "file"
      input.accept = "image/*"
      input.addEventListener(
        "change",
        (_: dom.Event) =>
          Option(input.files).filter(_.length > 0).foreach(list => load(list(0), use))
      )
      input.click()

    private def load(file: dom.File, use: PickedPicture => Unit): Unit =
      val reader = new dom.FileReader()
      reader.onload = _ => measure(file, reader.result.toString, use)
      reader.onerror = _ => report(ToolbarFailure(text("picture-refused", file.name)))
      reader.readAsDataURL(file)

    private def measure(file: dom.File, source: String, use: PickedPicture => Unit): Unit =
      val image = surface.ownerDocument.createElement("img").asInstanceOf[dom.html.Image]
      def picked(width: Option[Int], height: Option[Int]): Unit =
        use(new PickedPicture(file.name, file.`type`, source, width, height))
      image.addEventListener(
        "load",
        (_: dom.Event) =>
          picked(Some(image.naturalWidth).filter(_ > 0), Some(image.naturalHeight).filter(_ > 0))
      )
      image.addEventListener("error", (_: dom.Event) => picked(None, None))
      image.src = source

  // ---------------------------------------------------------------------------------------------
  // The pointer
  // ---------------------------------------------------------------------------------------------

  def onPointerSelection(listener: () => Unit): Subscription =
    val document                                   = surface.ownerDocument
    var pressed                                    = false
    val down: js.Function1[dom.PointerEvent, Unit] = event =>
      if event.button == 0 then pressed = true
    val up: js.Function1[dom.PointerEvent, Unit] = event =>
      if pressed && event.button == 0 then
        pressed = false
        // A click into a selection takes it away only after the button went up.
        window.setTimeout(
          () =>
            if !editor.session.isDisposed then
              editor.selection.importPendingNative()
              listener(),
          0
        ): Unit
    surface.addEventListener("pointerdown", down)
    document.addEventListener("pointerup", up)
    Subscription { () =>
      surface.removeEventListener("pointerdown", down)
      document.removeEventListener("pointerup", up)
    }

private[documentcontrol] object BrowserShell:

  // What is left of the desk on each side of a page that fits.
  private val Desk = 16.0
