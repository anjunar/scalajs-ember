package ember.editor.docx

/** The limits a reader of untrusted files works under (docs/WORD-LEVEL-PLAN.md, 5.10, F-WL4-3).
  * Every one is checked before the work it bounds is done: a size the directory names before
  * anything is inflated, the bytes that come out while they come out.
  *
  * The defaults let through every one of the 1,650 public test documents spike S-WL4 read, and
  * refused none by size, count or ratio.
  *
  * @param maxCompressionRatio
  *   uncompressed to compressed size of one entry. WordprocessingML compresses ten- to twentyfold.
  *   Deflate can reach about a thousandfold on equal bytes, and 159-fold with the fixed codes
  *   alone. Entries below `ratioFloorBytes` are not asked: an almost empty part has a ratio that
  *   says nothing, and what small parts add up to is the business of `maxTotalBytes`.
  */
final case class DocxLimits(
    maxArchiveBytes: Long = 256L * 1024 * 1024,
    maxEntries: Int = 4096,
    maxEntryBytes: Long = 64L * 1024 * 1024,
    maxTotalBytes: Long = 512L * 1024 * 1024,
    maxCompressionRatio: Int = 100,
    ratioFloorBytes: Long = 1024 * 1024,
    maxNameBytes: Int = 512,
    maxXmlDepth: Int = 256,
    maxXmlAttributes: Int = 512,
    maxXmlNameLength: Int = 256
)

object DocxLimits:
  /** The limits of 5.10. */
  val default: DocxLimits = DocxLimits()
