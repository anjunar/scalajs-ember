package ember.editor.clipboard

import org.scalajs.dom

import scala.concurrent.{ExecutionContext, Future}
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.util.control.NonFatal

/** The browser's asynchronous clipboard, which is what a button can read (docs/RIBBON-PLAN.md,
  * 13.6): HTML and plain text, after the browser asked the user or showed its own small paste
  * button. Only a page that is a secure context has one. The fragment of another Ember editor comes
  * inside the HTML ([[ClipboardCodec.carrying]]).
  */
final class BrowserAsyncClipboard(window: dom.Window) extends AsyncClipboardPort:

  private def clipboard: Option[js.Dynamic] =
    Option(window.asInstanceOf[js.Dynamic].navigator.clipboard)
      .filterNot(js.isUndefined)

  private def has(method: String): Boolean =
    clipboard.exists(found => js.typeOf(found.selectDynamic(method)) == "function")

  /** Whether a button may ask for what is on the clipboard. */
  def canRead: Boolean = has("read") || has("readText")

  /** Whether a button may write without the browser's own command. */
  def canWrite: Boolean = has("write") && js.typeOf(constructor) == "function"

  private def constructor: js.Dynamic = window.asInstanceOf[js.Dynamic].ClipboardItem

  private def failed(error: Throwable): ClipboardError =
    ClipboardError(Option(error.getMessage).getOrElse(error.toString))

  /** What is on the clipboard as HTML and as plain text; or as plain text only. An error where the
    * browser or the user says no, or there is no text.
    */
  def read(plain: Boolean = false)(using
      ExecutionContext
  ): Future[Either[ClipboardError, ClipboardData]] =
    val asked = clipboard match
      case None                                 => Future.successful(Map.empty[String, String])
      case Some(found) if plain || !has("read") => text(found)
      case Some(found)                          => items(found)
    asked
      .map(formats =>
        if formats.isEmpty then Left(ClipboardError("Kein Text in der Zwischenablage."))
        else Right(ClipboardData(formats))
      )
      .recover { case NonFatal(error) => Left(failed(error)) }

  private def text(found: js.Dynamic)(using ExecutionContext): Future[Map[String, String]] =
    attempt(found.readText().asInstanceOf[js.Promise[String]])
      .map(text => if text.isEmpty then Map.empty else Map(ClipboardMime.Text -> text))

  private def items(found: js.Dynamic)(using ExecutionContext): Future[Map[String, String]] =
    attempt(found.read().asInstanceOf[js.Promise[js.Array[js.Dynamic]]]).flatMap { items =>
      val wanted = Vector(ClipboardMime.Html, ClipboardMime.Text)
      val found  = for
        item <- items.toVector
        mime <- wanted
        if item.types.asInstanceOf[js.Array[String]].contains(mime)
      yield attempt(item.getType(mime).asInstanceOf[js.Promise[js.Dynamic]])
        .flatMap(blob => attempt(blob.text().asInstanceOf[js.Promise[String]]))
        .map(mime -> _)
      Future.sequence(found).map(_.filter(_._2.nonEmpty).reverse.toMap)
    }

  // A browser may throw where it should reject.
  private def attempt[A](promise: => js.Promise[A]): Future[A] =
    try promise.toFuture
    catch case NonFatal(error) => Future.failed(error)

  /** Writes HTML and plain text; the browser takes no format of the editor's own. */
  def write(data: ClipboardData): Future[Either[ClipboardError, Unit]] =
    given ExecutionContext = ExecutionContext.parasitic
    if !canWrite then Future.successful(Left(ClipboardError("Der Browser schreibt hier nicht.")))
    else
      val formats = Vector(ClipboardMime.Html, ClipboardMime.Text)
        .flatMap(mime => data.get(mime).map(mime -> _))
      val blobs = js.Dictionary[js.Any]()
      formats.foreach { (mime, value) =>
        blobs(mime) = new dom.Blob(
          js.Array(value),
          new dom.BlobPropertyBag:
            `type` = mime
        )
      }
      attempt(
        clipboard.get
          .write(js.Array(js.Dynamic.newInstance(constructor)(blobs)))
          .asInstanceOf[js.Promise[Unit]]
      ).map(_ => Right(())).recover { case NonFatal(error) => Left(failed(error)) }
