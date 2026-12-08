package ember.editor.toolbar

import ember.editor.core.*
import ember.editor.browser.*
import org.scalajs.dom
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.html.TextComponent
import com.anjunar.scalaee.property.{Subscription, Property}
import scala.scalajs.js

/** A labelled ribbon group; actions still share the toolbar's single roving Tab stop. */
final case class ToolbarGroup(label: String, actions: Vector[ToolbarAction])
