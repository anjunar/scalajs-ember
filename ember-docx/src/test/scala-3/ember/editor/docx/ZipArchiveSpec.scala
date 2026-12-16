package ember.editor.docx

import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

/** The ZIP reader on honest archives and on hostile ones, on the JVM and on Scala.js. */
final class ZipArchiveSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import Fixtures.*

  private def opened(bytes: Array[Byte], limits: DocxLimits = DocxLimits.default): ZipArchive =
    ZipArchive.open(bytes, limits) match
      case Right(archive) => archive
      case Left(error)    => fail(s"the archive was refused: ${error.kind}")

  private def refused(bytes: Array[Byte], limits: DocxLimits = DocxLimits.default): DocxError =
    ZipArchive.open(bytes, limits) match
      case Left(error) => error
      case Right(_)    => fail("the archive was opened")

  private val text = "Zeile eins\nZeile zwei mit ä, ö und ü\n"

  behavior of "an honest archive"

  it should "list its entries from the central directory" in {
    val archive = opened(
      zip(
        Seq(stored("a.txt", text), deflated("b/c.xml", "<x/>")),
        comment = Utf8.encode("a comment")
      )
    )
    archive.entries.map(_.name) shouldBe Vector("a.txt", "b/c.xml")
    archive.entries.map(_.method) shouldBe Vector(0, 8)
    archive.entries.map(_.size) shouldBe Vector(Utf8.encode(text).length.toLong, 4L)
  }

  it should "read a stored and a deflated entry" in {
    val archive = opened(zip(Seq(stored("a.txt", text), deflated("b/c.xml", text * 3000))))
    for
      first  <- archive.read(archive.entries(0))
      second <- archive.read(archive.entries(1))
    yield
      first.map(Utf8.decode) shouldBe Right(Right(text))
      second.map(Utf8.decode) shouldBe Right(Right(text * 3000))
  }

  it should "inflate data that is really compressed" in {
    // Hand-made deflate with the fixed codes against the platform's inflate: 258,001 zero bytes
    // from 1,627 bytes. Below the floor of the ratio limit.
    val archive = opened(zip(Seq(zeros("zeros.bin", 1000))))
    archive.entries.head.compressedSize should be < 2000L
    archive.read(archive.entries.head).map { result =>
      val content = result.fold(error => fail(error.kind), identity)
      content.length shouldBe zerosLength(1000)
      content.forall(_ == 0) shouldBe true
    }
  }

  it should "read an empty entry and take a directory entry as nothing" in {
    val directory = Item("word/", 0, Array.empty, 0, 0)
    val archive   =
      opened(zip(Seq(directory, stored("word/empty.xml", ""), deflated("word/also-empty.xml", ""))))
    archive.entries.map(_.name) shouldBe Vector("word/empty.xml", "word/also-empty.xml")
    for
      first  <- archive.read(archive.entries(0))
      second <- archive.read(archive.entries(1))
    yield
      first.map(_.length) shouldBe Right(0)
      second.map(_.length) shouldBe Right(0)
  }

  behavior of "what is not an archive"

  it should "be refused by name" in {
    refused(Array.empty) shouldBe DocxError.NotAZip
    refused(Utf8.encode("This is a text file and nothing else at all.")) shouldBe DocxError.NotAZip
    val whole = zip(Seq(stored("a.txt", text)))
    // The end record names a directory that is not there any more.
    refused(whole.drop(40)) shouldBe a[DocxError.Truncated]
    refused(whole.take(whole.length - 30)) shouldBe DocxError.NotAZip
  }

  it should "name an OLE compound file, which is what a document with a password is" in {
    val magic = Array(0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1).map(_.toByte)
    refused(magic ++ new Array[Byte](504)) shouldBe DocxError.Protected
    refused(magic) shouldBe DocxError.Protected
    // Seven of the eight bytes are no compound file.
    refused(magic.take(7) ++ new Array[Byte](505)) shouldBe DocxError.NotAZip
  }

  it should "refuse Zip64, several disks, encryption and other methods" in {
    refused(zip(Seq(stored("a.txt", text)), claimedCount = Some(0xffff))) shouldBe DocxError.Zip64
    refused(zip(Seq(stored("a.txt", text)), disk = 1)) shouldBe DocxError.MultiDisk
    refused(zip(Seq(stored("a.txt", text).copy(flags = 0x0801)))) shouldBe DocxError.Encrypted
    refused(zip(Seq(stored("a.txt", text).copy(method = 14)))) shouldBe DocxError.UnsupportedMethod(
      14
    )
    refused(zip(Seq(stored("a.txt", text).copy(method = 9)))) shouldBe DocxError.UnsupportedMethod(
      9
    )
  }

  it should "refuse a directory that does not add up" in {
    refused(
      zip(Seq(stored("a.txt", text), stored("b.txt", text)), claimedCount = Some(3))
    ) shouldBe a[DocxError.Truncated]
    refused(
      zip(Seq(stored("a.txt", text), stored("A.TXT", text)))
    ) shouldBe DocxError.DuplicateEntry
    refused(zip(Seq(stored("a.txt", text).copy(size = 5)))) shouldBe DocxError.SizeMismatch
    refused(zip(Seq(Item("", 0, Array.empty, 0, 0)))) shouldBe a[DocxError.BadEntryName]
    refused(zip(Seq(stored("a\u0001b", text)))) shouldBe a[DocxError.BadEntryName]
    refused(
      zip(Seq(stored("x", text).copy(nameBytes = Some(Array[Byte](0xc3.toByte, 0x28)))))
    ) shouldBe a[DocxError.BadEntryName]
  }

  behavior of "the limits"

  it should "bound the number of entries before any is read" in {
    val many = (0 until 40).map(index => stored(s"part$index.xml", "<x/>"))
    refused(zip(many), DocxLimits(maxEntries = 39)) shouldBe DocxError.TooManyEntries(39)
    opened(zip(many), DocxLimits(maxEntries = 40)).entries.length shouldBe 40
  }

  it should "bound the size of an entry and of all entries by what the directory says" in {
    val limits = DocxLimits(maxEntryBytes = 1000, maxTotalBytes = 1500)
    val large  = zip(Seq(stored("a.bin", new Array[Byte](1001))))
    val two = zip(Seq(stored("a.bin", new Array[Byte](900)), stored("b.bin", new Array[Byte](900))))
    refused(large, limits) shouldBe DocxError.EntryTooLarge(1000)
    refused(two, limits) shouldBe DocxError.TotalTooLarge(1500)
    refused(large, DocxLimits(maxArchiveBytes = 512)) shouldBe DocxError.ArchiveTooLarge(512)
  }

  behavior of "a decompression bomb"

  it should "be refused when it says how large it is" in {
    // 5.2 MB of zeros in 32.5 KB, honestly declared: 159 to 1. Nothing is inflated to find out.
    val bomb = zip(Seq(zeros("word/document.xml", 20000)))
    bomb.length should be < 40000
    refused(bomb) shouldBe DocxError.RatioTooHigh(100)
    // And by size alone, whatever the ratio.
    refused(bomb, DocxLimits(maxEntryBytes = 1024 * 1024, maxCompressionRatio = 100000)) shouldBe
      DocxError.EntryTooLarge(1024 * 1024)
  }

  it should "be stopped while it inflates when it lies about its size" in {
    // The same 5.2 MB, declared as 1,000 bytes. The inflate ends at byte 1,001.
    val honest  = zeros("word/document.xml", 20000)
    val liar    = honest.copy(size = 1000, crc = Crc32.of(new Array[Byte](1000)))
    val archive = opened(zip(Seq(liar)))
    archive.read(archive.entries.head).map(_ shouldBe Left(DocxError.SizeMismatch))
  }

  it should "be refused as a whole when its entries are small and many" in {
    // Sixty entries of 258,001 zeros each: every one is below the floor of the ratio limit, and
    // together they are 15 MB from 100 KB.
    val many   = (0 until 60).map(index => zeros(s"part$index.bin", 1000))
    val limits = DocxLimits(maxTotalBytes = 4L * 1024 * 1024)
    refused(zip(many), limits) shouldBe DocxError.TotalTooLarge(4L * 1024 * 1024)
  }

  behavior of "an entry that is not what the directory says"

  it should "be refused for its length, its checksum or its data" in {
    val content = Utf8.encode(text * 10)
    val short   = deflated("a.txt", content).copy(size = content.length + 5)
    val wrong   = deflated("b.txt", content).copy(crc = 12345)
    val broken  = Item("c.txt", 8, Array[Byte](7, 7, 7, 7, 7, 7, 7, 7), 40, 0)
    val archive = opened(zip(Seq(short, wrong, broken)))
    for
      first  <- archive.read(archive.entries(0))
      second <- archive.read(archive.entries(1))
      third  <- archive.read(archive.entries(2))
    yield
      first shouldBe Left(DocxError.SizeMismatch)
      second shouldBe Left(DocxError.ChecksumMismatch)
      third shouldBe Left(DocxError.InflateFailed)
  }

  it should "be refused when its local header is not where the directory points" in {
    val bytes = zip(Seq(stored("a.txt", text)))
    bytes(0) = 0
    val archive = opened(bytes)
    archive.read(archive.entries.head).map(_ shouldBe Left(DocxError.BadSignature("local header")))
  }

  behavior of "an error"

  it should "never quote the archive" in {
    val secret = "streng-geheim.xml"
    val errors = Vector(
      refused(zip(Seq(stored(secret, text), stored(secret.toUpperCase, text)))),
      refused(zip(Seq(stored(secret + "\u0002", text)))),
      refused(zip(Seq(stored(secret, text).copy(method = 12))))
    )
    errors.foreach { error =>
      error.kind should not include "geheim"
      error.toString should not include "geheim"
    }
    succeed
  }
