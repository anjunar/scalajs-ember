package ember.editor.toolbar

import ember.editor.core.*
import ember.editor.browser.*
import org.scalajs.dom
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.html.{Button, TextComponent}
import com.anjunar.scalaee.property.{Subscription, Property}
import scala.scalajs.js
private final class TriggerButton(val group: ToolbarGroup) extends Button:
  def refresh(): Unit = disabled = !group.actions.exists(_.state().enabled)
