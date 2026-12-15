package ember.editor.richtext

import ember.editor.core.*

/** What Enter makes of the block it opens (docs/WORD-LEVEL-PLAN.md, 5.3.7).
  *
  * This profile opens a [[ParagraphNode]] with the split block's own formatting: a centred
  * paragraph goes on centred. A word processor decides more: a heading split in two stays a heading
  * on both sides, and Enter at the end of a paragraph whose style names a following style ("Heading
  * 1" is followed by "Normal") opens a paragraph of that style. This profile knows no styles; the
  * module that does answers through this SPI, injected into [[RichText]] the way [[MarkResolver]]
  * is.
  */
trait BlockSplit:

  /** The block Enter opens after `original`.
    *
    * @param document
    *   the draft with the new block in place and the text after the caret moved into it
    * @param original
    *   the block that was split
    * @param created
    *   the block as this profile opened it
    * @param atEnd
    *   whether nothing followed the caret, so that the new block holds only an empty run
    * @return
    *   `created`, or a block of the same id and children to put in its place
    */
  def following(
      document: DocumentRead,
      original: NodeId,
      created: ParagraphNode,
      atEnd: Boolean
  ): EditorNode

object BlockSplit:

  /** The new block as this profile opens it: the 2.x behaviour, and the default of [[RichText]]. */
  val none: BlockSplit = new BlockSplit:
    def following(
        document: DocumentRead,
        original: NodeId,
        created: ParagraphNode,
        atEnd: Boolean
    ): EditorNode = created
