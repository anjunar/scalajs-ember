package ember.editor.docx

import scala.concurrent.{ExecutionContext, Future, Promise}
import scala.scalajs.js
import scala.scalajs.js.typedarray.{Uint8Array, byteArray2Int8Array}

/** Deflate on Scala.js: the Compression Streams API, `DecompressionStream("deflate-raw")` and
  * `CompressionStream("deflate-raw")`, which browsers (Chrome 80, Firefox 113, Safari 16.4) and
  * Node.js have (docs/WORD-LEVEL-PLAN.md, 5.10). They are streams, so the answer comes later; that
  * is why import and export return a `Future` on every platform (F-WL4-1).
  */
private[docx] object DeflatePlatform:

  /** Inflates raw deflate data that the directory says is `expected` bytes long. As soon as more
    * comes out, the stream is cancelled: [[DocxError.SizeMismatch]]. Less is for the caller to see.
    */
  def inflateRaw(data: Array[Byte], expected: Int)(using
      ExecutionContext
  ): Future[Either[DocxError, Array[Byte]]] =
    run(false, data, Some(expected), DocxError.InflateFailed)

  /** Raw deflate data of `content`. */
  def deflateRaw(content: Array[Byte])(using
      ExecutionContext
  ): Future[Either[DocxError, Array[Byte]]] =
    run(true, content, None, DocxError.DeflateFailed)

  private def run(
      compress: Boolean,
      data: Array[Byte],
      expected: Option[Int],
      failure: DocxError
  ): Future[Either[DocxError, Array[Byte]]] =
    val promise = Promise[Either[DocxError, Array[Byte]]]()
    try
      val constructor =
        if compress then js.Dynamic.global.CompressionStream
        else js.Dynamic.global.DecompressionStream
      val stream = js.Dynamic.newInstance(constructor)("deflate-raw")
      val writer = stream.writable.getWriter()
      val reader = stream.readable.getReader()
      var output = new Array[Byte](expected.getOrElse(math.max(64, data.length / 3)))
      var filled = 0

      def fail(error: DocxError): Unit =
        if !promise.isCompleted then promise.success(Left(error)): Unit

      // The writes are not awaited: the stream takes what it can while the loop below reads. Their
      // failures are the read's failure too and are reported there.
      val signed  = byteArray2Int8Array(data)
      val input   = new Uint8Array(signed.buffer, signed.byteOffset, signed.length)
      val ignored = (_: js.Any) => ()
      writer.write(input).`catch`(ignored)
      writer.close().`catch`(ignored)

      def pump(): Unit =
        reader
          .read()
          .`then`(
            { (step: js.Dynamic) =>
              if step.done.asInstanceOf[Boolean] then
                if !promise.isCompleted then
                  promise.success(
                    Right(if filled == output.length then output
                    else java.util.Arrays.copyOf(output, filled))
                  ): Unit
              else
                val chunk = step.value.asInstanceOf[Uint8Array]
                expected match
                  case Some(limit) if filled + chunk.length > limit =>
                    reader.cancel().`catch`(ignored)
                    fail(DocxError.SizeMismatch)
                  case _ =>
                    if filled + chunk.length > output.length then
                      output = java.util.Arrays
                        .copyOf(output, math.max(output.length * 2, filled + chunk.length))
                    var index = 0
                    while index < chunk.length do
                      output(filled + index) = chunk(index).toByte
                      index += 1
                    filled += chunk.length
                    pump()
              ()
            },
            (_: js.Any) => fail(failure)
          )
        ()

      pump()
    catch case _: Throwable => promise.trySuccess(Left(failure)): Unit
    promise.future
