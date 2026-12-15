package ember.editor.richtext

import ember.editor.core.*

/** A range selection whose two ends lie in different stories (docs/WORD-LEVEL-PLAN.md, 5.2.1).
  *
  * Refused before commit by [[RichText.SelectionInOneStory]]: the body and a note, or a note and
  * another note, are separate flows of text, and no command knows what a range across them would
  * mean.
  */
final case class RangeAcrossStories(anchor: Point, focus: Point) extends EditorError:
  def message: String =
    s"The selection runs from `${anchor.owner.value}` into `${focus.owner.value}`, " +
      "which lie in different stories."
  override def path: DiagnosticPath = DiagnosticPath.node(focus.owner.value)
