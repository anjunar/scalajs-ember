package ember.editor.standard

import ember.editor.code.*
import ember.editor.html.*
import ember.editor.ui.*

/** Code blocks as HTML, with the views for `ember-ui`.
  *
  * Since 2.1 the semantics are [[CodeSemantics]] in `ember-standard-formats`, which runs on the JVM
  * too, and which explains the two tags and the language class. The values here are the same
  * instances; only [[views]] needs the browser.
  */
object CodeSupport:

  val codeBlock: HtmlSemantics[CodeBlockNode] = CodeSemantics.codeBlock

  val semantics: HtmlSupport = CodeSemantics.semantics

  /** Everything the standard profile offers: rich text, lists, links and code. */
  val everything: HtmlSupport = CodeSemantics.everything

  val views: ViewSupport = ViewSupport.semantic(everything)
