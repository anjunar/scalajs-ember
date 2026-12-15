package ember.editor.core

/** An element that the content around it treats as one unit and never looks into
  * (docs/WORD-LEVEL-PLAN.md, section 5.2.1).
  *
  * A note is the case it was made for: the paragraph that holds a note's reference sees one
  * atom-like thing, although the note has blocks of its own below it. Validation of the content
  * around an opaque element stops at it, and so does every walk over that content's text.
  *
  * It differs from an [[AtomNode]] in having children, and from an [[InlineElementNode]] in that
  * editing does not cross its boundary.
  */
trait OpaqueElementNode extends ElementNode
