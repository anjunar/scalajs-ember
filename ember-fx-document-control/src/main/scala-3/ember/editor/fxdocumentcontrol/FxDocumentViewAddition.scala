package ember.editor.fxdocumentcontrol

import ember.editor.core.Subscription
import ember.editor.fx.FxDocumentView
import ember.editor.fxdecoration.FxDecorations
import javafx.scene.Node

/** What an addition that draws on an [[FxDocumentEditor]]'s view gets (docs/WORD-LEVEL-PLAN.md,
  * 5.12; WL8, D-WL202): the editor, the view it shows now and its decoration painter, and a place
  * beside the view.
  */
final class FxDocumentEditorView private[fxdocumentcontrol] (
    val editor: FxDocumentEditor,
    val view: FxDocumentView,
    val painter: FxDecorations,
    placeSide: Node => Subscription
):

  /** Shows `node` on the right of the document, as tall as it, until the answer is disposed. */
  def side(node: Node): Subscription = placeSide(node)

/** An editor addition that also draws on the editor's view, as the review draws its display, its
  * change bars and its pane (WL8, D-WL202). The editor calls [[attach]] once its view is mounted,
  * and again over the new view after each switch between pages and the continuous view; it disposes
  * the subscription [[attach]] answers when that view goes.
  */
trait FxDocumentViewAddition:

  def attach(shown: FxDocumentEditorView): Subscription
