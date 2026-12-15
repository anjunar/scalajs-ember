package ember.editor.richtext

import ember.editor.core.*

/** Where the marks come from that a run does not state itself (docs/WORD-LEVEL-PLAN.md, 5.3.1).
  *
  * A run says what it says with its own marks: a mark is on, its [[MarkOff]] is off. What it does
  * not say, the levels below it decide: the paragraph's style, the character style it names, the
  * look of the table it stands in. This profile knows none of those levels. The module that does
  * (styles come with WL2) answers through this SPI, injected into [[RichText]] the way
  * [[TextBoundaryService]] is.
  *
  * The toggle command asks it, so that pressing "bold" in a paragraph whose style is bold switches
  * bold off instead of setting it a second time.
  */
trait MarkResolver:

  /** Whether the levels below give this mark to text at `node`. `node` is a text run, or the node a
    * caret stands in where there is no run yet.
    */
  def inherited(document: DocumentRead, node: NodeId, mark: MarkId): Boolean

object MarkResolver:

  /** Nothing is inherited: the 2.x behaviour, and the default of [[RichText]]. With it no command
    * ever writes a [[MarkOff]].
    */
  val none: MarkResolver = new MarkResolver:
    def inherited(document: DocumentRead, node: NodeId, mark: MarkId): Boolean = false

  /** Whether text at `node` with these marks of its own shows `mark`: what the marks state, and
    * what the resolver says where they state nothing.
    */
  def shown(
      resolver: MarkResolver,
      document: DocumentRead,
      node: NodeId,
      marks: MarkSet,
      mark: MarkId
  ): Boolean =
    MarkOff.stated(marks, mark).getOrElse(resolver.inherited(document, node, mark))
