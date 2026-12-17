package ember.editor.actions

import ember.editor.core.*

/** How [[EditorShell.zoomToFit]] sizes the pages. */
enum ZoomFit:

  /** The page as wide as the editor. */
  case PageWidth

  /** A whole page in the editor. */
  case OnePage

/** A picture file the user chose (docs/RIBBON-PLAN.md, 5.6).
  *
  * @param source
  *   where the platform has it: a `data:` address in the browser, a `file:` one on JavaFX. A
  *   document takes it only where the application's media policy accepts the scheme; else a
  *   [[PictureStore]] gives it an address.
  * @param width
  *   its width in pixels, where the platform could read it
  */
final class PickedPicture(
    val name: String,
    val mimeType: String,
    val source: String,
    val width: Option[Int] = None,
    val height: Option[Int] = None
)

/** The platform's dialog for a picture file. */
trait PictureChooser:

  /** The scheme of the addresses it gives, `data` or `file`. A document takes such an address only
    * where the profile's media policy accepts the scheme; else the application needs a
    * [[PictureStore]], and without one nothing offers a file.
    */
  def scheme: String

  /** Asks the user for a file; `use` is not called where they choose none. */
  def choose(use: PickedPicture => Unit): Unit

/** Where an application puts a picture the user chose: it answers the address the document then
  * holds, when it has one, or why there is none.
  */
trait PictureStore:
  def store(picture: PickedPicture, done: Either[EditorError, String] => Unit): Unit

object PictureStore:

  /** The address the platform has for the file: for a media policy that accepts it. */
  val asPicked: PictureStore = (picture, done) => done(Right(picture.source))

/** The platform's clipboard, as buttons reach it (docs/RIBBON-PLAN.md, 13.6). */
trait ShellClipboard:

  /** Whether a button may read it. A browser's page that is no secure context may not. */
  def canPaste: Boolean

  def cut(): Either[EditorError, Unit]

  def copy(): Either[EditorError, Unit]

  /** Pastes at the selection. A browser may ask the user first; what fails later goes to
    * [[EditorShell.report]].
    */
  def paste(): Either[EditorError, Unit]

  /** Pastes the text alone. */
  def pastePlain(): Either[EditorError, Unit]

/** The editor around the document, named once for both platforms (docs/RIBBON-PLAN.md, 5.6;
  * D-RB19): the clipboard, the view, the zoom, the ruler, printing and choosing a file are methods
  * of the two document editors and controls of their status bars. Each editor offers one (`shell`),
  * and [[ShellActions]] makes the same items of both.
  */
trait EditorShell:

  /** The clipboard; none where the platform has none. */
  def clipboard: Option[ShellClipboard]

  /** Whether the editor can show pages. */
  def canShowPages: Boolean

  /** Whether it shows pages now. */
  def showsPages: Boolean

  /** Shows the pages or the continuous view; answers whether it shows pages afterwards. */
  def showPages(on: Boolean): Boolean

  /** The scale of the pages, 1 for 100 %. */
  def zoom: Double

  def setZoom(value: Double): Unit

  /** Shows the pages at the scale that fits. */
  def zoomToFit(fit: ZoomFit): Unit

  /** Whether the ruler is shown above the pages; none where the editor has none. */
  def rulerShown: Option[Boolean]

  def showRuler(on: Boolean): Unit

  /** Prints the document; none where the editor does not print by itself. */
  def print: Option[() => Unit]

  /** Asks the user for a picture file; none where the platform has no chooser. */
  def choosePicture: Option[PictureChooser]

  /** Calls `listener` after the pointer made a selection or placed the caret in the document: what
    * the format painter waits for.
    */
  def onPointerSelection(listener: () => Unit): Subscription

  /** Puts the focus into the document. */
  def focusDocument(): Unit

  /** Shows why something could not be done, where the editor shows refusals. */
  def report(error: EditorError): Unit
