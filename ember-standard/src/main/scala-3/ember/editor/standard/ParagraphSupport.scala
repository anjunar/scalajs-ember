package ember.editor.standard

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.ui.*
import ember.editor.richtext.ParagraphNode

/** The semantic HTML of the rich-text profile's root, paragraphs and text runs, with the views for
  * `ember-ui`.
  *
  * Since 2.1 the semantics are [[ParagraphSemantics]] in `ember-standard-formats`, which runs on
  * the JVM too; the values here are the same instances. Only [[views]] needs the browser.
  */
object ParagraphSupport:

  /** The document root as `article`; see [[ParagraphSemantics.root]]. */
  val root: HtmlSemantics[RootNode] = ParagraphSemantics.root

  /** See [[ParagraphSemantics.paragraph]]. */
  val paragraph: HtmlSemantics[ParagraphNode] = ParagraphSemantics.paragraph

  /** A text run as a `span` with one text child; see [[ParagraphSemantics.text]]. */
  val text: HtmlSemantics[TextNode] = ParagraphSemantics.text

  /** All three. */
  val semantics: HtmlSupport = ParagraphSemantics.semantics

  /** The UI adapters derived from them. */
  val views: ViewSupport = ViewSupport.semantic(semantics)
