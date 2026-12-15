package ember.editor.core

/** A node that carries block formatting (docs/WORD-LEVEL-PLAN.md, 5.3.2).
  *
  * The standard block and object nodes are formatted nodes: paragraph, heading, quote, list, list
  * item, table, row, cell, code block, picture. Code that rebuilds a node -- a paragraph made a
  * heading, a block split in two -- carries the set over through [[withFormat]], so that no command
  * drops formatting it does not know.
  */
trait FormattedNode extends EditorNode:

  /** The node's own formatting. Empty means: everything inherited. */
  def format: FormatSet

  /** The same node with this formatting. */
  def withFormat(format: FormatSet): FormattedNode
