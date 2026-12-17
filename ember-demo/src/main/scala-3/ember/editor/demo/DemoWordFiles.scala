package ember.editor.demo

import ember.editor.docx.{DocxError, DocxMediaStore}
import ember.editor.image.{MediaReference, MediaUrlPolicy}
import org.scalajs.dom

import scala.concurrent.{ExecutionContext, Future, Promise}
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.scalajs.js.typedarray.{ArrayBuffer, Int8Array, Uint8Array}
import scala.util.control.NonFatal

/** Where the Word page's files come from and go to: the browser's file dialog and its downloads. */
object DemoWordFiles:

  /** What the demo's document may show: its own site's pictures, and those of a file or of the
    * user's disk, whose address is their content.
    */
  val media: MediaUrlPolicy = MediaUrlPolicy(schemes = Set("https", "data"))

  private val Docx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

  /** Asks for a DOCX file and hands its bytes on. */
  def choose(use: Array[Byte] => Unit): Unit =
    val input = dom.document.createElement("input").asInstanceOf[dom.html.Input]
    input.`type` = "file"
    input.accept = s".docx,$Docx"
    input.addEventListener(
      "change",
      (_: dom.Event) =>
        Option(input.files).filter(_.length > 0).foreach { files =>
          val reader = new dom.FileReader()
          reader.onload = _ => use(bytesOf(reader.result.asInstanceOf[ArrayBuffer]))
          reader.readAsArrayBuffer(files(0))
        }
    )
    input.click()

  /** Offers bytes as a download. */
  def download(bytes: Array[Byte], name: String): Unit =
    val blob = new dom.Blob(
      js.Array(new Int8Array(bytes.toJSArray)),
      new dom.BlobPropertyBag:
        `type` = Docx
    )
    val address = dom.URL.createObjectURL(blob)
    val link    = dom.document.createElement("a").asInstanceOf[dom.html.Anchor]
    link.href = address
    link.setAttribute("download", name)
    link.click()
    dom.window.setTimeout(() => dom.URL.revokeObjectURL(address), 10000): Unit

  private def bytesOf(buffer: ArrayBuffer): Array[Byte] = new Int8Array(buffer).toArray

  /** The pictures of a document in their addresses: a file's as `data:`, the site's own loaded
    * again. A drawing (SVG) is written as the pixels it shows, since Word's files want a picture.
    */
  val store: DocxMediaStore = new DocxMediaStore:

    def store(bytes: Array[Byte], contentType: String, name: String)(using
        ExecutionContext
    ): Future[Either[DocxError, MediaReference]] =
      val address =
        s"data:$contentType;base64,${java.util.Base64.getEncoder.encodeToString(bytes)}"
      Future.successful(
        media
          .parse(address)
          .left
          .map(_ => DocxError.Unwritable("the media policy refuses a picture's data"))
          .map(MediaReference(_))
      )

    def load(reference: MediaReference)(using ExecutionContext): Future[Option[Array[Byte]]] =
      val address = reference.src.value
      if address.startsWith("data:") && !address.startsWith("data:image/svg") then
        val comma = address.indexOf(',')
        Future.successful(
          Option.when(comma > 0 && address.substring(0, comma).endsWith(";base64"))(
            java.util.Base64.getDecoder.decode(address.substring(comma + 1))
          )
        )
      else if address.takeWhile(_ != '?').endsWith(".svg") || address.startsWith("data:image/svg")
      then drawn(address)
      else
        dom
          .fetch(address)
          .toFuture
          .flatMap(answer =>
            if answer.ok then answer.arrayBuffer().toFuture.map(buffer => Some(bytesOf(buffer)))
            else Future.successful(None)
          )
          .recover { case NonFatal(_) => None }

  // An SVG as a PNG of twice its size.
  private def drawn(address: String): Future[Option[Array[Byte]]] =
    val done  = Promise[Option[Array[Byte]]]()
    val image = dom.document.createElement("img").asInstanceOf[dom.html.Image]
    image.addEventListener(
      "load",
      (_: dom.Event) =>
        val canvas = dom.document.createElement("canvas").asInstanceOf[dom.html.Canvas]
        canvas.width = math.max(1, image.naturalWidth) * 2
        canvas.height = math.max(1, image.naturalHeight) * 2
        val context =
          canvas.getContext("2d").asInstanceOf[dom.CanvasRenderingContext2D]
        context.drawImage(image, 0, 0, canvas.width, canvas.height)
        val data = canvas.toDataURL("image/png")
        done.success(
          Some(java.util.Base64.getDecoder.decode(data.substring(data.indexOf(',') + 1)))
        ): Unit
    )
    image.addEventListener("error", (_: dom.Event) => done.success(None): Unit)
    image.src = address
    done.future
