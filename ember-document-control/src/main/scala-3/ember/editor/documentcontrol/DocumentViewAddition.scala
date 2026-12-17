package ember.editor.documentcontrol

import ember.editor.browser.SelectionPort
import ember.editor.browserdecoration.BrowserDecorations
import ember.editor.core.Subscription
import ember.editor.ui.ProjectedView
import org.scalajs.dom

/** What an addition that draws on a [[DocumentEditor]]'s view gets (docs/WORD-LEVEL-PLAN.md, 5.12;
  * WL8, D-WL202): the editor, the view it shows now with its selection and its decoration painter,
  * the editor's element and its document surface.
  */
final class DocumentEditorView private[documentcontrol] (
    val editor: DocumentEditor,
    val view: ProjectedView,
    val selection: SelectionPort,
    val painter: BrowserDecorations,
    val container: dom.Element,
    val surface: dom.Element
)

/** An editor addition that also draws on the editor's view, as the review draws its display, its
  * change bars and its pane (WL8, D-WL202). The editor calls [[attach]] once it is mounted, and
  * again over the new view after each switch between pages and the continuous surface; it disposes
  * the subscription [[attach]] answers when that view goes.
  */
trait DocumentViewAddition:

  def attach(shown: DocumentEditorView): Subscription
