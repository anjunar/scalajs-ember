package ember.editor.standard

import ember.editor.html.*
import ember.editor.image.*
import ember.editor.ui.*

/** Images as HTML, with the views for `ember-ui`.
  *
  * Since 2.1 the semantics are [[ImageSemantics]] in `ember-standard-formats`, which runs on the
  * JVM too, and which explains the attributes it writes. The values here are the same instances;
  * only [[views]] needs the browser.
  */
object ImageSupport:

  val image: HtmlSemantics[ImageNode] = ImageSemantics.image

  val semantics: HtmlSupport = ImageSemantics.semantics

  /** Every standard adapter: rich text, lists, links, code and images. */
  val everything: HtmlSupport = ImageSemantics.everything

  val views: ViewSupport = ViewSupport.semantic(everything)
