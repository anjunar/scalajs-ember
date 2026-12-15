package ember.editor.richtext

import ember.editor.core.*

/** An element whose children are the blocks of a story: a flow of text that is edited on its own
  * (docs/WORD-LEVEL-PLAN.md, section 5.2.1). A note, a header, a comment.
  *
  * It isolates the way a table cell does, which is why it extends [[IsolatingElementNode]]: no
  * Backspace at its start joins outwards, and no empty block is pruned past it. It goes further
  * than a cell in one respect: a walk over a story's text ([[Flow]]) ends at the story's top, where
  * a walk through a table goes on from one cell to the next.
  *
  * The body is a story too, without this marker: its top is the document's root.
  */
trait StoryNode extends IsolatingElementNode
