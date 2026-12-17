package ember.editor.ui

import ember.editor.core.*
import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.html.TextComponent

/** The view of an opaque element that shows its subtree itself (docs/WORD-LEVEL-PLAN.md, 5.2.1;
  * D-WL170): a section break's line in the flow view, a note's reference mark in the text.
  *
  * The projection builds no view for anything below it, as JavaFX's leaf views own theirs; after a
  * change below it, [[showSubtree]] is told, and `show` decides what that means for the view. It is
  * never edited inside: it says `contenteditable="false"` and is one unit for the caret, as a
  * picture is. What it shows is a text of its own ([[setText]]), or nothing.
  *
  * @param show
  *   what the view does with its element's subtree as the document has it now: nothing by default
  */
class OpaqueElement(
    tagName: String,
    show: (OpaqueElement, ElementNode, DocumentRead) => Unit = (_, _, _) => ()
) extends SemanticElement(tagName):

  private val content = new TextComponent()

  override def compose(): Unit =
    super.compose()
    host.setAttribute("contenteditable", "false")
    Runtime.mount(content, this): Unit

  /** The text the view shows. */
  def text: String = content.getText

  def setText(value: String): Unit = if content.getText != value then content.setText(value)

  /** Shows the element's subtree as `document` has it: after the view was built, and after a change
    * below it.
    */
  def showSubtree(element: ElementNode, document: DocumentRead): Unit =
    show(this, element, document)
