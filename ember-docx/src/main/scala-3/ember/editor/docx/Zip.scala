package ember.editor.docx

import scala.concurrent.{ExecutionContext, Future}

/** One entry of a ZIP archive as its central directory describes it. */
private[editor] final case class ZipEntry(
    name: String,
    method: Int,
    compressedSize: Long,
    size: Long,
    crc: Int,
    headerOffset: Long
)

/** A ZIP archive read from memory: the part of the format an Office Open XML package uses, and
  * nothing else (spike S-WL4, appendix G of the plan).
  *
  * The central directory is the truth: names, sizes and checksums come from there, and the local
  * headers are only walked over. Stored and deflated entries are read; Zip64, encryption, archives
  * on several disks and every other compression method are refused by name. An entry's name is
  * never a path: it is a string that the package layer above checks again as a part name.
  *
  * Opening an archive inflates nothing. Reading an entry inflates it through the platform
  * ([[DeflatePlatform]]), which stops as soon as more bytes come out than the directory names or
  * the limits allow.
  */
private[editor] final class ZipArchive private (
    bytes: Array[Byte],
    val entries: Vector[ZipEntry],
    limits: DocxLimits
):

  private var produced = 0L

  def entry(name: String): Option[ZipEntry] = entries.find(_.name == name)

  /** The bytes of an entry, checked against the length and the checksum the directory names. */
  def read(entry: ZipEntry)(using ExecutionContext): Future[Either[DocxError, Array[Byte]]] =
    locate(entry) match
      case Left(error)  => Future.successful(Left(error))
      case Right(start) =>
        if produced + entry.size > limits.maxTotalBytes then
          Future.successful(Left(DocxError.TotalTooLarge(limits.maxTotalBytes)))
        else
          val data = java.util.Arrays.copyOfRange(bytes, start, start + entry.compressedSize.toInt)
          val raw: Future[Either[DocxError, Array[Byte]]] = entry.method match
            case 0 => Future.successful(Right(data))
            case _ => DeflatePlatform.inflateRaw(data, entry.size.toInt)
          raw.map(_.flatMap { content =>
            if content.length.toLong != entry.size then Left(DocxError.SizeMismatch)
            else if Crc32.of(content) != entry.crc then Left(DocxError.ChecksumMismatch)
            else
              produced += content.length
              Right(content)
          })

  /** Where an entry's data begins: behind its local header, which must be where the directory says
    * and must leave room for the data.
    */
  private def locate(entry: ZipEntry): Either[DocxError, Int] =
    val at = entry.headerOffset
    if at < 0 || at + 30 > bytes.length then Left(DocxError.Truncated("local header"))
    else
      val offset = at.toInt
      if ZipArchive.int(bytes, offset) != 0x04034b50 then
        Left(DocxError.BadSignature("local header"))
      else
        val start =
          offset.toLong + 30 + ZipArchive.short(bytes, offset + 26) + ZipArchive.short(
            bytes,
            offset + 28
          )
        if start + entry.compressedSize > bytes.length then Left(DocxError.Truncated("entry"))
        else Right(start.toInt)

private[editor] object ZipArchive:

  private[editor] def short(bytes: Array[Byte], at: Int): Int =
    (bytes(at) & 0xff) | ((bytes(at + 1) & 0xff) << 8)

  private[editor] def int(bytes: Array[Byte], at: Int): Int =
    (bytes(at) & 0xff) | ((bytes(at + 1) & 0xff) << 8) | ((bytes(at + 2) & 0xff) << 16) |
      ((bytes(at + 3) & 0xff) << 24)

  private def unsigned(bytes: Array[Byte], at: Int): Long = int(bytes, at).toLong & 0xffffffffL

  /** Reads the directory of an archive. No entry is inflated. */
  def open(
      bytes: Array[Byte],
      limits: DocxLimits = DocxLimits.default
  ): Either[DocxError, ZipArchive] =
    if bytes.length.toLong > limits.maxArchiveBytes then
      Left(DocxError.ArchiveTooLarge(limits.maxArchiveBytes))
    else
      for
        end     <- endRecord(bytes)
        entries <- directory(bytes, end, limits)
      yield new ZipArchive(bytes, entries, limits)

  /** The offset of the end-of-central-directory record: the last one in the file, at most a
    * comment's length from its end.
    */
  private def endRecord(bytes: Array[Byte]): Either[DocxError, Int] =
    if bytes.length < 22 then Left(notAnArchive(bytes))
    else
      val lowest = math.max(0, bytes.length - 22 - 0xffff)
      var at     = bytes.length - 22
      var found  = -1
      while found < 0 && at >= lowest do
        if int(bytes, at) == 0x06054b50 && at + 22 + short(bytes, at + 20) <= bytes.length then
          found = at
        else at -= 1
      if found < 0 then Left(notAnArchive(bytes)) else Right(found)

  /** The eight bytes an OLE compound file starts with. Nothing of such a file is read: the name of
    * its kind is all a user needs, "this document has a password" being the usual case.
    */
  private val compoundFile = Array(0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1).map(_.toByte)

  private def notAnArchive(bytes: Array[Byte]): DocxError =
    if bytes.length >= compoundFile.length &&
      compoundFile.indices.forall(index => bytes(index) == compoundFile(index))
    then DocxError.Protected
    else DocxError.NotAZip

  private def directory(
      bytes: Array[Byte],
      end: Int,
      limits: DocxLimits
  ): Either[DocxError, Vector[ZipEntry]] =
    val disk      = short(bytes, end + 4)
    val startDisk = short(bytes, end + 6)
    val onDisk    = short(bytes, end + 8)
    val count     = short(bytes, end + 10)
    val size      = unsigned(bytes, end + 12)
    val offset    = unsigned(bytes, end + 16)
    // A Zip64 locator stands 20 bytes before the end record; the 16- and 32-bit fields are all ones.
    val zip64 =
      count == 0xffff || onDisk == 0xffff || size == 0xffffffffL || offset == 0xffffffffL ||
        (end >= 20 && int(bytes, end - 20) == 0x07064b50)
    if zip64 then Left(DocxError.Zip64)
    else if disk != 0 || startDisk != 0 || onDisk != count then Left(DocxError.MultiDisk)
    else if count > limits.maxEntries then Left(DocxError.TooManyEntries(limits.maxEntries))
    else if offset + size > end then Left(DocxError.Truncated("central directory"))
    else
      val entries                  = Vector.newBuilder[ZipEntry]
      val seen                     = scala.collection.mutable.HashSet.empty[String]
      var at                       = offset.toInt
      var index                    = 0
      var total                    = 0L
      var error: Option[DocxError] = None
      while error.isEmpty && index < count do
        if at + 46 > end then error = Some(DocxError.Truncated("central directory"))
        else if int(bytes, at) != 0x02014b50 then
          error = Some(DocxError.BadSignature("central directory"))
        else
          val flags      = short(bytes, at + 8)
          val method     = short(bytes, at + 10)
          val crc        = int(bytes, at + 16)
          val compressed = unsigned(bytes, at + 20)
          val plain      = unsigned(bytes, at + 24)
          val nameLength = short(bytes, at + 28)
          val extra      = short(bytes, at + 30)
          val comment    = short(bytes, at + 32)
          val header     = unsigned(bytes, at + 42)
          val next       = at + 46 + nameLength + extra + comment
          if next > end then error = Some(DocxError.Truncated("central directory"))
          else if compressed == 0xffffffffL || plain == 0xffffffffL || header == 0xffffffffL then
            error = Some(DocxError.Zip64)
          else if (flags & 0x0001) != 0 || (flags & 0x0040) != 0 then
            error = Some(DocxError.Encrypted)
          else if nameLength == 0 then error = Some(DocxError.BadEntryName("that is empty"))
          else if nameLength > limits.maxNameBytes then
            error = Some(DocxError.BadEntryName("that is too long"))
          else
            nameOf(bytes, at + 46, nameLength) match
              case Left(problem) => error = Some(problem)
              case Right(name)   =>
                // A directory entry holds nothing; an archive may have them, a package does not need them.
                if name.endsWith("/") then
                  if plain != 0 then
                    error = Some(DocxError.BadEntryName("of a directory that has content"))
                else if method != 0 && method != 8 then
                  error = Some(DocxError.UnsupportedMethod(method))
                else if method == 0 && compressed != plain then error = Some(DocxError.SizeMismatch)
                else if plain > limits.maxEntryBytes then
                  error = Some(DocxError.EntryTooLarge(limits.maxEntryBytes))
                else if plain >= limits.ratioFloorBytes && plain > compressed * limits.maxCompressionRatio
                then error = Some(DocxError.RatioTooHigh(limits.maxCompressionRatio))
                else if header + 30 + compressed > bytes.length then
                  error = Some(DocxError.Truncated("entry"))
                // Part names are compared without regard to case; two entries that differ only in
                // case are one part twice.
                else if !seen.add(Ascii.lower(name)) then error = Some(DocxError.DuplicateEntry)
                else
                  total += plain
                  if total > limits.maxTotalBytes then
                    error = Some(DocxError.TotalTooLarge(limits.maxTotalBytes))
                  else entries += ZipEntry(name, method, compressed, plain, crc, header)
          at = next
          index += 1
      error.toLeft(entries.result())

  /** An entry's name as text. Strict UTF-8, which has ASCII in it; no NUL and no control character.
    * What the name may look like as a part name is the package layer's to say.
    */
  private def nameOf(bytes: Array[Byte], at: Int, length: Int): Either[DocxError, String] =
    Utf8.decode(java.util.Arrays.copyOfRange(bytes, at, at + length)) match
      case Left(_)     => Left(DocxError.BadEntryName("that is not UTF-8"))
      case Right(name) =>
        if name.exists(character => character < ' ' || character == 0x7f) then
          Left(DocxError.BadEntryName("with a control character"))
        else Right(name)

/** An item to be written into an archive. `compress` is false for data that is compressed already,
  * such as a PNG or a JPEG: deflating it again costs time and gains nothing.
  */
private[editor] final case class ZipItem(
    name: String,
    content: Array[Byte],
    compress: Boolean = true
)

/** Writes a ZIP archive: the same part of the format the reader takes, and nothing more.
  *
  * Every entry's sizes and checksum are known before its local header is written, so there are no
  * data descriptors. Names are UTF-8 with the flag that says so. Every entry has the same time, the
  * first moment DOS time can say, so that the same document gives the same bytes. Zip64 is not
  * written: an archive that would need it is refused, as the reader would refuse it.
  */
private[editor] object ZipWriter:

  def write(items: Seq[ZipItem])(using ExecutionContext): Future[Either[DocxError, Array[Byte]]] =
    if items.length >= 0xffff then Future.successful(Left(DocxError.Zip64))
    else
      val compressed = Step.traverse(items) { item =>
        if item.compress && item.content.nonEmpty then
          Step.from(DeflatePlatform.deflateRaw(item.content)).map { data =>
            // Stored is never worse; deflate may be, for data that is random already.
            if data.length < item.content.length then (item, 8, data) else (item, 0, item.content)
          }
        else Step.pure((item, 0, item.content))
      }
      compressed.flatMap(entries => Step.of(assemble(entries))).run

  private def assemble(
      entries: Vector[(ZipItem, Int, Array[Byte])]
  ): Either[DocxError, Array[Byte]] =
    val total = entries.iterator
      .map((item, _, data) => 30L + 46L + 2 * Utf8.encode(item.name).length + data.length)
      .sum
    if total + 22 >= 0xffffffffL then Left(DocxError.Zip64)
    else
      val out      = new java.io.ByteArrayOutputStream(total.toInt + 22)
      val headers  = Vector.newBuilder[Int]
      val prepared = entries.map { (item, method, data) =>
        (Utf8.encode(item.name), method, data, Crc32.of(item.content), item.content.length)
      }
      prepared.foreach { (name, method, data, crc, size) =>
        headers += out.size()
        le32(out, 0x04034b50L)
        le16(out, 20)
        le16(out, 0x0800)
        le16(out, method)
        le16(out, 0)
        le16(out, 0x21)
        le32(out, crc.toLong & 0xffffffffL)
        le32(out, data.length.toLong)
        le32(out, size.toLong)
        le16(out, name.length)
        le16(out, 0)
        out.write(name, 0, name.length)
        out.write(data, 0, data.length)
      }
      val directory = out.size()
      prepared.lazyZip(headers.result()).foreach { case ((name, method, data, crc, size), offset) =>
        le32(out, 0x02014b50L)
        le16(out, 20)
        le16(out, 20)
        le16(out, 0x0800)
        le16(out, method)
        le16(out, 0)
        le16(out, 0x21)
        le32(out, crc.toLong & 0xffffffffL)
        le32(out, data.length.toLong)
        le32(out, size.toLong)
        le16(out, name.length)
        le16(out, 0)
        le16(out, 0)
        le16(out, 0)
        le16(out, 0)
        le32(out, 0)
        le32(out, offset.toLong)
        out.write(name, 0, name.length)
      }
      val size = out.size() - directory
      le32(out, 0x06054b50L)
      le16(out, 0)
      le16(out, 0)
      le16(out, prepared.length)
      le16(out, prepared.length)
      le32(out, size.toLong)
      le32(out, directory.toLong)
      le16(out, 0)
      Right(out.toByteArray)

  private def le16(out: java.io.ByteArrayOutputStream, value: Int): Unit =
    out.write(value & 0xff)
    out.write((value >> 8) & 0xff)

  private def le32(out: java.io.ByteArrayOutputStream, value: Long): Unit =
    le16(out, (value & 0xffff).toInt)
    le16(out, ((value >> 16) & 0xffff).toInt)
