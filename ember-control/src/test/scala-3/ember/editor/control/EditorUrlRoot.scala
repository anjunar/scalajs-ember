package ember.editor.control

import com.anjunar.scalaee.ui.browser.UrlScope

private abstract class EditorUrlRoot(scope: UrlScope) extends EditorRoot {
  override def compose(): Unit = {
    UrlScope.provide(scope)(using this)
    super.compose()
  }
}
