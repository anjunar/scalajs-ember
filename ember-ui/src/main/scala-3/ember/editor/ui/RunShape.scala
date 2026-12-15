package ember.editor.ui

import com.anjunar.scalaee.ui.component.{AbstractComponent, HostNode}
import org.scalajs.dom

/** How a run holds text that one text node does not show as a profile wants it: the Word profile
  * shows each tab in an element of its own, so that each can have its own width (`ember-document`,
  * docs/WORD-LEVEL-PLAN.md, 5.6).
  *
  * A profile installs a shape on a [[TextRunElement]] ([[TextRunElement.setShape]]); the run then
  * hands text its shape [[splits]] to a [[RunBody]] of the shape. A run without a shape, or with
  * text its shape leaves alone, keeps its one text node (§15.1). The shapes live with the profiles
  * that install them, so a profile that installs none links none of their code.
  */
trait RunShape:

  /** Whether `value` needs a [[RunBody]], or stays in the run's one text node. */
  def splits(value: String): Boolean

  /** A new body that holds `value`. */
  def body(value: String): RunBody

/** The text of one run in the components of a [[RunShape]], inside the run's marks. */
trait RunBody:

  /** The components, in order. */
  def components: Vector[AbstractComponent]

  def text: String

  /** Each DOM text node of the body, `None` where it is not mounted, with the offset in the run's
    * text it starts at.
    */
  def hosts: Vector[(Option[HostNode], Int)]

  /** Writes `value` in place; `false` where the body cannot hold it, and the run builds a new one.
    */
  def setText(value: String): Boolean

  /** Replaces a range of the text in place; `false` where it cannot, and the run writes its whole
    * text anew.
    */
  def spliceText(start: Int, deleteCount: Int, inserted: String): Boolean

  /** The text node of [[hosts]] and the offset in it where the DOM shows the model's `offset`. */
  def domPointOf(offset: Int): Option[(HostNode, Int)]

  /** The offset in the run's text of a DOM position inside the run's element. */
  def offsetOf(node: dom.Node, offset: Int): Int
