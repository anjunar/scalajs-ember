package ember.editor.fx

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.component.NodeComponent
import ember.editor.core.EditorSession
import javafx.scene.control.ScrollPane

/** A [[FxDocumentView]] as a component of Scala EE UI on JavaFX: its node is the view's scroll
  * pane, and unmounting the component disposes the view.
  *
  * {{{
  * vbox {
  *   FxEditorComponent.documentView(session, FxStandardViews.support) {
  *     vgrow = Priority.ALWAYS
  *   }
  * }
  * }}}
  */
final class FxEditorComponent(
    session: EditorSession,
    support: FxViewSupport,
    theme: FxTheme = FxTheme.default,
    options: FxViewOptions = FxViewOptions()
) extends NodeComponent[ScrollPane]:

  private var viewRef: FxDocumentView = null

  /** The document view, once the component is mounted. */
  def view: FxDocumentView =
    if viewRef == null then throw new IllegalStateException("The editor is not mounted yet.")
    viewRef

  override protected def createNode(): ScrollPane =
    viewRef = FxDocumentView.create(session, support, theme, options)
    viewRef.scrollPane

  override protected def onDispose(): Unit =
    if viewRef != null then viewRef.dispose()
    super.onDispose()

object FxEditorComponent:

  /** The editor as a child of the enclosing component, in Scala EE UI's DSL. */
  def documentView(
      session: EditorSession,
      support: FxViewSupport,
      theme: FxTheme = FxTheme.default,
      options: FxViewOptions = FxViewOptions()
  )(body: FxEditorComponent ?=> Unit)(using AbstractComponent): FxEditorComponent =
    DslLayer.child(new FxEditorComponent(session, support, theme, options))(body)
