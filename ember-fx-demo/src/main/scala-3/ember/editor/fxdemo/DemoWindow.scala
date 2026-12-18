package ember.editor.fxdemo

import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.container.TabPane
import com.anjunar.scalaee.ui.javafx.control.container.TabPane.{RenderMode, tab, tabPane}
import com.anjunar.scalaee.ui.javafx.layout.VBox
import javafx.scene.layout.Priority

/** The demo's window: the Word editor (D-WL123), the Markdown form and the mail composer (RB4),
  * each in a tab. A tab builds its view when it is first shown, the Word editor at once.
  */
final class DemoWindow extends VBox {

  /** The tabs, and their views once shown, for the demo's test. */
  var tabs: TabPane      = null
  var word: WordView     = null
  var mail: MailView     = null
  var markdown: DemoView = null

  override def compose(): Unit = DslLayer.render(this) {
    tabs = tabPane(RenderMode.Lazy) {
      tab("Word-Dokument") { word = DslLayer.child(new WordView) {} }
      tab("Markdown-Formular") { markdown = DslLayer.child(new DemoView(new Article())) {} }
      tab("E-Mail") { mail = DslLayer.child(new MailView) {} }
    }
    javafx.scene.layout.VBox.setVgrow(tabs.node, Priority.ALWAYS)
  }
}
