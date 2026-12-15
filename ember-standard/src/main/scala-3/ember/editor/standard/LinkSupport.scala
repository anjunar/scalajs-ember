package ember.editor.standard

import ember.editor.html.*
import ember.editor.ui.*
import ember.editor.link.*

/** Links as HTML, with the views for `ember-ui`.
  *
  * Since 2.1 the semantics are [[LinkSemantics]] in `ember-standard-formats`, which runs on the JVM
  * too, and which explains why no link opens a new tab by default. The values here are the same
  * instances; only [[views]] needs the browser.
  */
object LinkSupport:

  /** Links without any external-link attributes. The default. */
  val link: HtmlSemantics[LinkNode] = LinkSemantics.link

  /** Links whose external targets open in a new tab, with `rel` set accordingly. */
  val openingExternally: HtmlSemantics[LinkNode] = LinkSemantics.openingExternally

  def of(externalTarget: Option[String]): HtmlSemantics[LinkNode] =
    LinkSemantics.of(externalTarget)

  val semantics: HtmlSupport = LinkSemantics.semantics

  /** Links on top of the rich-text profile and lists -- the full standard set. */
  val withEverything: HtmlSupport = LinkSemantics.withEverything

  val views: ViewSupport = ViewSupport.semantic(withEverything)
