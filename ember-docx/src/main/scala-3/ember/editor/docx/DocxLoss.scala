package ember.editor.docx

/** What an import or an export could neither carry over nor keep (docs/WORD-LEVEL-PLAN.md, 5.10,
  * like `HtmlLoss`). A loss names a kind and what was concerned in WordprocessingML's own words (an
  * element, a relationship type), never text of the document.
  */
enum DocxLossKind:

  /** Content that is not imported, such as an `altChunk`, or not exported. */
  case DroppedContent

  /** A property whose value was not kept, or written only as near as the format allows. */
  case DroppedProperty

  /** A part that is not carried: macros, a signature that the first change breaks. */
  case DroppedPart

  /** Content that is kept and shown only as a frame or not at all, until a later stage maps it: a
    * table in DX1, an equation, a drawing.
    */
  case PreservedOnly

  /** A reference that names nothing, or a style that is based on itself. */
  case BrokenReference

/** One loss, with how often it happened. */
final case class DocxLoss(kind: DocxLossKind, what: String, count: Int = 1)

private[editor] object DocxLoss:

  /** The losses of a run, one entry per kind and subject, in the order first seen. */
  final class Report:
    private val seen = scala.collection.mutable.LinkedHashMap.empty[(DocxLossKind, String), Int]

    def add(kind: DocxLossKind, what: String): Unit =
      seen.update((kind, what), seen.getOrElse((kind, what), 0) + 1)

    def result: Vector[DocxLoss] =
      seen.iterator.map { case ((kind, what), count) => DocxLoss(kind, what, count) }.toVector
