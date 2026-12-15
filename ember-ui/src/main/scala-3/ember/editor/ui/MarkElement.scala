package ember.editor.ui

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.html.ElementComponent

/** One tag that only describes: a mark around a text run, or `<code>` inside a `<pre>`.
  *
  * Carries no attributes and no identity. Neither a mark (§8.2) nor a presentational wrapper is a
  * node -- they have no ID, and nothing outside their chain ever needs to find them again. It holds
  * one component, or the pieces of a run whose tabs are shown one by one ([[RunTab]]).
  */
private final class MarkElement(val tagName: String, inner: Vector[AbstractComponent])
    extends ElementComponent:

  def this(tagName: String, inner: AbstractComponent) = this(tagName, Vector(inner))

  override def compose(): Unit = inner.foreach(Runtime.mount(_, this))
