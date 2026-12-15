package ember.editor.core

/** A node that carries marks (docs/WORD-LEVEL-PLAN.md, 5.3.1).
  *
  * A text run always did. With 3.0 inline atoms and opaque inline elements may as well: a picture
  * inside a tracked insertion, a comment on a field, the character format of a note's reference.
  */
trait MarkedNode extends EditorNode:

  /** The node's own marks. */
  def marks: MarkSet

  /** The same node with these marks. */
  def withMarks(marks: MarkSet): MarkedNode
