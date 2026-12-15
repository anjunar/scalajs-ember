package ember.editor.fxinput

import ember.editor.clipboard.*
import javafx.scene.input.{Clipboard, ClipboardContent, DataFormat}

import scala.util.control.NonFatal

/** The clipboard formats on JavaFX: Ember's own JSON as a custom [[DataFormat]] under its MIME
  * type, HTML and plain text as JavaFX's. The same mapping serves the system clipboard and a drag's
  * dragboard.
  */
object FxClipboardFormats:

  /** Ember's JSON. A `DataFormat` exists once per JVM, so the second editor finds the first's. */
  val internal: DataFormat = synchronized {
    Option(DataFormat.lookupMimeType(ClipboardMime.Internal))
      .getOrElse(new DataFormat(ClipboardMime.Internal))
  }

  def formatOf(mime: String): Option[DataFormat] =
    mime match
      case ClipboardMime.Internal => Some(internal)
      case ClipboardMime.Html     => Some(DataFormat.HTML)
      case ClipboardMime.Text     => Some(DataFormat.PLAIN_TEXT)
      case _                      => None

  /** Every format of the data JavaFX has a name for. */
  def content(data: ClipboardData): ClipboardContent =
    val content = new ClipboardContent()
    data.formats.foreach((mime, value) => formatOf(mime).foreach(content.put(_, value)))
    content

  /** The formats a clipboard holds, in Ember's order of preference; the codec picks. */
  def data(read: DataFormat => Option[String]): ClipboardData =
    ClipboardData(
      ClipboardMime.priority.flatMap(mime => formatOf(mime).flatMap(read).map(mime -> _)).toMap
    )

  /** Whether a clipboard holds anything the codec could read. */
  def readable(has: DataFormat => Boolean): Boolean =
    ClipboardMime.priority.exists(mime => formatOf(mime).exists(has))

  /** The formats of a JavaFX clipboard or dragboard. */
  def of(clipboard: Clipboard): ClipboardData =
    data(format =>
      if clipboard.hasContent(format) then
        clipboard.getContent(format) match
          case text: String => Some(text)
          case _            => None
      else None
    )

/** A [[ClipboardPort]] over a JavaFX clipboard: the system clipboard unless a test gives another.
  * On the JavaFX application thread only, as JavaFX's clipboard is.
  */
final class FxClipboardPort(clipboard: () => Clipboard) extends ClipboardPort:

  def read(): Either[ClipboardError, ClipboardData] =
    try
      val data = FxClipboardFormats.of(clipboard())
      if data.formats.isEmpty then Left(ClipboardError("The clipboard holds nothing to paste."))
      else Right(data)
    catch
      case NonFatal(error) =>
        Left(ClipboardError(s"The clipboard could not be read: ${error.getMessage}"))

  def write(data: ClipboardData): Either[ClipboardError, Unit] =
    try
      if clipboard().setContent(FxClipboardFormats.content(data)) then Right(())
      else Left(ClipboardError("The clipboard refused the content."))
    catch
      case NonFatal(error) =>
        Left(ClipboardError(s"The clipboard could not be written: ${error.getMessage}"))

object FxClipboardPort:

  /** The system clipboard, looked up at each use. */
  def system: FxClipboardPort = new FxClipboardPort(() => Clipboard.getSystemClipboard)
