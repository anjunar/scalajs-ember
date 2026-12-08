package ember.editor.control.plugins

import ember.editor.control.Editor

final class LinkPlugin extends EditorPlugin {
  val name = "link"
}
object LinkPlugin {
  def linkPlugin(body: LinkPlugin ?=> Unit = {})(using editor: Editor): LinkPlugin = {
    val plugin = new LinkPlugin()
    body(using plugin)
    editor.registerPlugin(plugin)
    plugin
  }
}
