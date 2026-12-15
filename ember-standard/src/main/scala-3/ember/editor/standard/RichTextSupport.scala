package ember.editor.standard

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.ui.*
import ember.editor.richtext.*

/** The semantic HTML of headings, quotes and breaks, with the views for `ember-ui`.
  *
  * Since 2.1 the semantics are [[RichTextSemantics]] in `ember-standard-formats`, which runs on the
  * JVM too; the values here are the same instances. Only [[views]] needs the browser.
  */
object RichTextSupport:

  /** `h1` through `h6`; see [[RichTextSemantics.heading]]. */
  val heading: HtmlSemantics[HeadingNode] = RichTextSemantics.heading

  val quote: HtmlSemantics[QuoteNode] = RichTextSemantics.quote

  /** `br`, or a `span` for a soft break; see [[RichTextSemantics.lineBreak]]. */
  val lineBreak: HtmlSemantics[BreakNode] = RichTextSemantics.lineBreak

  val thematicBreak: HtmlSemantics[ThematicBreakNode] = RichTextSemantics.thematicBreak

  /** All four, plus the three from [[ParagraphSupport]]. */
  val semantics: HtmlSupport = RichTextSemantics.semantics

  val views: ViewSupport = ViewSupport.semantic(semantics)
