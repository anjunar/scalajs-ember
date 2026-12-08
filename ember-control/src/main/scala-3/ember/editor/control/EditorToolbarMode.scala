package ember.editor.control

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.browser.UrlScope

import com.anjunar.scalaee.ui.html.AttributeDsl.{ariaLabel, ariaLabel_=, setAttribute as setDslAttribute}
import com.anjunar.scalaee.ui.html.ClassDsl.{addClass, classes}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.StyleDsl.*
import com.anjunar.scalaee.ui.html.Button.{button, buttonType}
import com.anjunar.scalaee.ui.html.EventDsl.onClick
import com.anjunar.scalaee.ui.statement.when
import com.anjunar.scalaee.ui.html.Div
import com.anjunar.scalaee.ui.html.Div.div
import com.anjunar.scalaee.ui.html.TextComponent.text
import com.anjunar.scalaee.ui.browser.DomHostElement
import com.anjunar.scalaee.property.{Subscription, Property}
import com.anjunar.scalaee.ui.statement.dynamic
import ember.editor.control.plugins.EditorPlugin
import com.anjunar.scalaee.ui.forms.Form.FormContext
import com.anjunar.scalaee.ui.forms.{Control, Editable, Placeholder}

import org.scalajs.dom.{HTMLDivElement, HTMLElement}

import scala.collection.mutable
import scala.compiletime.uninitialized

enum EditorToolbarMode:
  case Ribbon, Menu, Floating
