package ember.editor.docx

import java.util.zip.{DataFormatException, Deflater, Inflater}
import scala.concurrent.{ExecutionContext, Future}

/** Deflate on the JVM: `java.util.zip` over raw deflate data (docs/WORD-LEVEL-PLAN.md, 5.10). The
  * answer is there at once; it is a `Future` because the browser's is not.
  */
private[docx] object DeflatePlatform:

  /** Inflates raw deflate data that the directory says is `expected` bytes long. As soon as more
    * comes out, the work stops: [[DocxError.SizeMismatch]]. Less is for the caller to see.
    */
  def inflateRaw(data: Array[Byte], expected: Int)(using
      ExecutionContext
  ): Future[Either[DocxError, Array[Byte]]] =
    Future.successful(inflate(data, expected))

  /** Raw deflate data of `content`, at the default level. */
  def deflateRaw(content: Array[Byte])(using
      ExecutionContext
  ): Future[Either[DocxError, Array[Byte]]] =
    val deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true)
    try
      deflater.setInput(content)
      deflater.finish()
      val out    = new java.io.ByteArrayOutputStream(math.max(64, content.length / 4))
      val buffer = new Array[Byte](64 * 1024)
      while !deflater.finished() do
        val count = deflater.deflate(buffer)
        out.write(buffer, 0, count)
      Future.successful(Right(out.toByteArray))
    finally deflater.end()

  private def inflate(data: Array[Byte], expected: Int): Either[DocxError, Array[Byte]] =
    val inflater = new Inflater(true)
    try
      inflater.setInput(data)
      val output = new Array[Byte](expected)
      var filled = 0
      var result = Option.empty[Either[DocxError, Array[Byte]]]
      // One byte of room beyond the expected length shows that there is more.
      val probe = new Array[Byte](1)
      while result.isEmpty do
        if filled < expected then
          val count = inflater.inflate(output, filled, expected - filled)
          filled += count
          if count == 0 then
            if inflater.finished() then
              result = Some(Right(java.util.Arrays.copyOf(output, filled)))
            else if inflater.needsInput() || inflater.needsDictionary() then
              result = Some(Left(DocxError.InflateFailed))
        else if inflater.finished() then result = Some(Right(output))
        else
          val more = inflater.inflate(probe)
          if more > 0 then result = Some(Left(DocxError.SizeMismatch))
          else if inflater.finished() then result = Some(Right(output))
          else if inflater.needsInput() || inflater.needsDictionary() then
            result = Some(Left(DocxError.InflateFailed))
      result.get
    catch case _: DataFormatException => Left(DocxError.InflateFailed)
    finally inflater.end()
