package ember.editor.ui

import ember.editor.core.*
import ember.editor.html.*
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.html.TextComponent
import com.anjunar.scalaee.ui.browser.{DomNodes, HostElement}
import com.anjunar.scalaee.ui.component.HostNode
import com.anjunar.scalaee.ui.html.ElementComponent

/** One tag that only describes: a mark around a text run, or `<code>` inside a `<pre>`.
  *
  * Carries no attributes and no identity. Neither a mark (§8.2) nor a presentational wrapper is a
  * node -- they have no ID, and nothing outside their chain ever needs to find them again.
  */
private final class MarkElement(val tagName: String, inner: AbstractComponent)
    extends ElementComponent:

  override def compose(): Unit = Runtime.mount(inner, this): Unit
