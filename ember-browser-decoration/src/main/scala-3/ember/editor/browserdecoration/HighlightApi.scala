package ember.editor.browserdecoration

import org.scalajs.dom

import scala.scalajs.js

/** The few calls into the CSS Custom Highlight API. `scalajs-dom` 2.8.1 has no facade for it. */
object HighlightApi:

  /** The window a node belongs to -- an iframe's own, not the page's (§11, P21). */
  def windowOf(node: dom.Node): Option[js.Dynamic] =
    Option(node.ownerDocument).flatMap { document =>
      val window = document.asInstanceOf[js.Dynamic].defaultView
      if js.isUndefined(window) || window == null then None else Some(window)
    }

  /** Whether `window` can paint highlights. */
  def supported(window: js.Dynamic): Boolean =
    val css = window.CSS
    !js.isUndefined(css) && css != null && !js.isUndefined(css.highlights) &&
    !js.isUndefined(window.Highlight)

  /** Adds `range` to the highlight `name` of the window's registry, creating it if needed.
    * Highlight names are global per document: two editors on one page add to the same highlight.
    */
  def add(window: js.Dynamic, registry: js.Dynamic, name: String, range: dom.Range): Unit =
    val existing  = registry.get(name)
    val highlight =
      if js.isUndefined(existing) then
        val created = js.Dynamic.newInstance(window.Highlight)()
        registry.set(name, created)
        created
      else existing
    highlight.add(range): Unit

  /** Removes exactly `range` again; the name goes once its last range is gone. */
  def remove(registry: js.Dynamic, name: String, range: dom.Range): Unit =
    val existing = registry.get(name)
    if !js.isUndefined(existing) then
      existing.delete(range)
      if existing.size.asInstanceOf[Int] == 0 then registry.delete(name): Unit
