package ember.editor.standard

import ember.editor.html.*
import ember.editor.ui.*
import ember.editor.list.*

/** The semantic HTML of lists, with the views for `ember-ui`.
  *
  * Since 2.1 the semantics are [[ListSemantics]] in `ember-standard-formats`, which runs on the JVM
  * too; the values here are the same instances. Only [[views]] needs the browser.
  */
object ListSupport:

  /** `ol` or `ul`, with `start` when the list does not begin at one; see [[ListSemantics.list]]. */
  val list: HtmlSemantics[ListNode] = ListSemantics.list

  /** `li`; see [[ListSemantics.item]] for why a tight list keeps its paragraph. */
  val item: HtmlSemantics[ListItemNode] = ListSemantics.item

  val semantics: HtmlSupport = ListSemantics.semantics

  /** Lists on top of the rich-text profile -- the usual set for an application that wants both. */
  val withRichText: HtmlSupport = ListSemantics.withRichText

  val views: ViewSupport = ViewSupport.semantic(withRichText)
