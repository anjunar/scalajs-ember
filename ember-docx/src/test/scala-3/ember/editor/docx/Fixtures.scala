package ember.editor.docx

import java.io.ByteArrayOutputStream

/** The fixtures of spike S-WL4, made by hand: every byte of every archive is written here, so that
  * a test can put a lie into any field. No document of anybody's is a fixture.
  */
object Fixtures:

  // -----------------------------------------------------------------------------------------
  // Deflate data, written bit by bit
  // -----------------------------------------------------------------------------------------

  private final class BitWriter:
    private val out     = new ByteArrayOutputStream
    private var current = 0
    private var filled  = 0

    def bit(value: Int): Unit =
      current |= (value & 1) << filled
      filled += 1
      if filled == 8 then
        out.write(current)
        current = 0
        filled = 0

    /** A header field or extra bits: least significant bit first. */
    def bits(value: Int, count: Int): Unit =
      var index = 0
      while index < count do
        bit(value >> index)
        index += 1

    /** A Huffman code: most significant bit first. */
    def code(value: Int, length: Int): Unit =
      var index = length - 1
      while index >= 0 do
        bit(value >> index)
        index -= 1

    def bytes: Array[Byte] =
      if filled > 0 then
        out.write(current)
        current = 0
        filled = 0
      out.toByteArray

  /** Raw deflate data that holds `content` in stored blocks: valid deflate without a compressor. */
  def storedDeflate(content: Array[Byte]): Array[Byte] =
    val out  = new ByteArrayOutputStream
    var at   = 0
    var more = true
    while more do
      val length = math.min(0xffff, content.length - at)
      val last   = at + length >= content.length
      out.write(if last then 1 else 0)
      out.write(length & 0xff)
      out.write(length >> 8)
      out.write(~length & 0xff)
      out.write((~length >> 8) & 0xff)
      out.write(content, at, length)
      at += length
      more = !last
    out.toByteArray

  /** Raw deflate data that inflates to `1 + 258 * matches` zero bytes: one literal and then matches
    * of the greatest length at distance one, in one block with the fixed codes. Thirteen bits for
    * 258 bytes: this is what a decompression bomb is made of.
    */
  def zerosDeflate(matches: Int): Array[Byte] =
    val writer = new BitWriter
    writer.bits(1, 1)    // the last block
    writer.bits(1, 2)    // fixed Huffman codes
    writer.code(0x30, 8) // the literal 0
    var index = 0
    while index < matches do
      writer.code(0xc5, 8) // length code 285: 258 bytes
      writer.code(0, 5)    // distance code 0: one byte back
      index += 1
    writer.code(0, 7) // end of block
    writer.bytes

  def zerosLength(matches: Int): Int = 1 + 258 * matches

  // -----------------------------------------------------------------------------------------
  // ZIP archives, written field by field
  // -----------------------------------------------------------------------------------------

  /** One entry as it is written. `size` and `crc` are what the directory will claim: honest by
    * default, a lie where a test wants one.
    */
  final case class Item(
      name: String,
      method: Int,
      data: Array[Byte],
      size: Long,
      crc: Int,
      flags: Int = 0x0800,
      nameBytes: Option[Array[Byte]] = None
  )

  def stored(name: String, content: Array[Byte]): Item =
    Item(name, 0, content, content.length, Crc32.of(content))

  def stored(name: String, content: String): Item = stored(name, Utf8.encode(content))

  /** A deflated entry whose data is stored blocks: real method 8, real checksum. */
  def deflated(name: String, content: Array[Byte]): Item =
    Item(name, 8, storedDeflate(content), content.length, Crc32.of(content))

  def deflated(name: String, content: String): Item = deflated(name, Utf8.encode(content))

  /** An entry of zero bytes, really compressed. */
  def zeros(name: String, matches: Int): Item =
    val length = zerosLength(matches)
    Item(name, 8, zerosDeflate(matches), length, Crc32.of(new Array[Byte](length)))

  private def le16(out: ByteArrayOutputStream, value: Int): Unit =
    out.write(value & 0xff)
    out.write((value >> 8) & 0xff)

  private def le32(out: ByteArrayOutputStream, value: Long): Unit =
    le16(out, (value & 0xffff).toInt)
    le16(out, ((value >> 16) & 0xffff).toInt)

  /** @param claimedCount
    *   the number of entries the end record names, where it shall differ from the truth
    * @param disk
    *   the disk number the end record names
    */
  def zip(
      items: Seq[Item],
      comment: Array[Byte] = Array.empty,
      claimedCount: Option[Int] = None,
      disk: Int = 0
  ): Array[Byte] =
    val out     = new ByteArrayOutputStream
    val offsets = Vector.newBuilder[Int]
    items.foreach { item =>
      val name = item.nameBytes.getOrElse(Utf8.encode(item.name))
      offsets += out.size()
      le32(out, 0x04034b50L)
      le16(out, 20)
      le16(out, item.flags)
      le16(out, item.method)
      le16(out, 0)
      le16(out, 0x21)
      le32(out, item.crc.toLong & 0xffffffffL)
      le32(out, item.data.length)
      le32(out, item.size)
      le16(out, name.length)
      le16(out, 0)
      out.write(name, 0, name.length)
      out.write(item.data, 0, item.data.length)
    }
    val directory = out.size()
    items.zip(offsets.result()).foreach { (item, offset) =>
      val name = item.nameBytes.getOrElse(Utf8.encode(item.name))
      le32(out, 0x02014b50L)
      le16(out, 20)
      le16(out, 20)
      le16(out, item.flags)
      le16(out, item.method)
      le16(out, 0)
      le16(out, 0x21)
      le32(out, item.crc.toLong & 0xffffffffL)
      le32(out, item.data.length)
      le32(out, item.size)
      le16(out, name.length)
      le16(out, 0)
      le16(out, 0)
      le16(out, 0)
      le16(out, 0)
      le32(out, 0)
      le32(out, offset)
      out.write(name, 0, name.length)
    }
    val size  = out.size() - directory
    val count = claimedCount.getOrElse(items.length)
    le32(out, 0x06054b50L)
    le16(out, disk)
    le16(out, disk)
    le16(out, count)
    le16(out, count)
    le32(out, size)
    le32(out, directory)
    le16(out, comment.length)
    out.write(comment, 0, comment.length)
    out.toByteArray

  // -----------------------------------------------------------------------------------------
  // A document, written by hand
  // -----------------------------------------------------------------------------------------

  val contentTypes: String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      |<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
      |  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
      |  <Default Extension="xml" ContentType="application/xml"/>
      |  <Default Extension="png" ContentType="image/png"/>
      |  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
      |  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
      |  <Override PartName="/word/settings.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.settings+xml"/>
      |</Types>""".stripMargin

  val packageRelationships: String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
      |  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
      |</Relationships>""".stripMargin

  val documentRelationships: String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      |<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
      |  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
      |  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/settings" Target="settings.xml"/>
      |  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>
      |  <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://beispiel.invalid/geheimer-pfad?kunde=4711" TargetMode="External"/>
      |</Relationships>""".stripMargin

  /** Three paragraphs and what the census looks for: a section break in the text and the last
    * section, a complex and a simple field, a hyperlink field with its address, a field whose first
    * word is no field name, a tracked insertion with an author, a picture in the line, and an
    * element of somebody's own namespace.
    */
  val document: String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      |<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
      |    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
      |    xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
      |    xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
      |    xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"
      |    xmlns:firma="urn:beispiel:firmenschema">
      |  <w:body>
      |    <w:p>
      |      <w:pPr><w:pStyle w:val="Vertragsklausel"/><w:jc w:val="both"/></w:pPr>
      |      <w:r><w:t xml:space="preserve">Sehr geehrte Frau Mustermann, </w:t></w:r>
      |      <w:r><w:rPr><w:b/></w:rPr><w:t>Größe &amp; Maß</w:t><w:tab/><w:t>Ende</w:t></w:r>
      |    </w:p>
      |    <w:p>
      |      <w:pPr><w:sectPr><w:type w:val="continuous"/><w:pgSz w:w="11906" w:h="16838"/><w:cols w:num="2"/></w:sectPr></w:pPr>
      |      <w:r><w:fldChar w:fldCharType="begin"/></w:r>
      |      <w:r><w:instrText xml:space="preserve"> PAGE </w:instrText></w:r>
      |      <w:r><w:fldChar w:fldCharType="separate"/></w:r>
      |      <w:r><w:t>1</w:t></w:r>
      |      <w:r><w:fldChar w:fldCharType="end"/></w:r>
      |      <w:fldSimple w:instr=" TOC \o &quot;1-3&quot; \h "><w:r><w:t>Inhalt</w:t></w:r></w:fldSimple>
      |      <w:r><w:fldChar w:fldCharType="begin"/></w:r>
      |      <w:r><w:instrText> HYPERLINK "https://beispiel.invalid/geheimer-pfad?kunde=4711" </w:instrText></w:r>
      |      <w:r><w:fldChar w:fldCharType="separate"/></w:r>
      |      <w:r><w:t>Verweis</w:t></w:r>
      |      <w:r><w:fldChar w:fldCharType="end"/></w:r>
      |      <w:r><w:fldChar w:fldCharType="begin"/></w:r>
      |      <w:r><w:instrText>Geheimwort mit Text</w:instrText></w:r>
      |      <w:r><w:fldChar w:fldCharType="end"/></w:r>
      |    </w:p>
      |    <w:p>
      |      <w:ins w:id="1" w:author="Erika Mustermann" w:date="2026-01-01T00:00:00Z"><w:r><w:t>eingefügt</w:t></w:r></w:ins>
      |      <w:r>
      |        <w:drawing>
      |          <wp:inline>
      |            <a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic/></a:graphicData></a:graphic>
      |          </wp:inline>
      |        </w:drawing>
      |      </w:r>
      |      <firma:Kundennummer firma:wert="4711">vertraulich</firma:Kundennummer>
      |      <w:r><w:br/><w:t>Zeile zwei</w:t></w:r>
      |    </w:p>
      |    <w:sectPr><w:pgSz w:w="16838" w:h="11906" w:orient="landscape"/><w:titlePg/></w:sectPr>
      |  </w:body>
      |</w:document>""".stripMargin

  val styles: String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      |<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
      |  <w:style w:type="paragraph" w:styleId="Vertragsklausel" w:customStyle="1"><w:name w:val="Vertragsklausel der Firma"/></w:style>
      |</w:styles>""".stripMargin

  val settings: String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
      |<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:trackRevisions/></w:settings>""".stripMargin

  val picture: Array[Byte] = Array[Byte](0x89.toByte, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3)

  /** The items of the hand-made document, one of them replaced where a test wants another. */
  def docxItems(replace: Map[String, Item] = Map.empty, add: Seq[Item] = Seq.empty): Seq[Item] =
    val base = Seq(
      deflated("[Content_Types].xml", contentTypes),
      deflated("_rels/.rels", packageRelationships),
      deflated("word/document.xml", document),
      deflated("word/_rels/document.xml.rels", documentRelationships),
      stored("word/styles.xml", styles),
      deflated("word/settings.xml", settings),
      stored("word/media/image1.png", picture)
    )
    base.map(item => replace.getOrElse(item.name, item)) ++ add

  def docx(replace: Map[String, Item] = Map.empty, add: Seq[Item] = Seq.empty): Array[Byte] =
    zip(docxItems(replace, add))
