package ember.editor.core

/** A node that lives directly under the head, and nowhere else: a style sheet, the numbering
  * definitions, the first section, the comment threads (docs/WORD-LEVEL-PLAN.md, section 5.2.2).
  *
  * A marker, like [[AtomNode]]: the validator and the operations ask for it and never for a type.
  * The rule has two halves, and both are structural, so the operations keep them by construction: a
  * head part's parent is the head, and the head's children are head parts.
  */
trait HeadPartNode extends EditorNode
