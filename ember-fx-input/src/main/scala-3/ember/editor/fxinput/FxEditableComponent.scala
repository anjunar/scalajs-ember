package ember.editor.fxinput

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.component.NodeComponent
import ember.editor.core.EditorSession
import ember.editor.fx.*
import javafx.scene.control.ScrollPane

/** An editable [[FxDocumentView]] as a component of Scala EE UI on JavaFX: the view with an
  * [[FxEditorInput]] on it. Unmounting the component disposes both.
  *
  * {{{
  * vbox {
  *   FxEditableComponent.editor(session, FxStandardViews.support, input = FxInputOptions(history = Some(history))) {
  *     vgrow = Priority.ALWAYS
  *   }
  * }
  * }}}
  */
final class FxEditableComponent(
    session: EditorSession,
    support: FxViewSupport,
    theme: FxTheme = FxTheme.default,
    options: FxViewOptions = FxViewOptions(),
    inputOptions: FxInputOptions = FxInputOptions()
) extends NodeComponent[ScrollPane]:

  private var viewRef: FxDocumentView = null
  private var inputRef: FxEditorInput = null

  /** The document view, once the component is mounted. */
  def view: FxDocumentView =
    if viewRef == null then throw new IllegalStateException("The editor is not mounted yet.")
    viewRef

  /** The input, once the component is mounted. */
  def input: FxEditorInput =
    if inputRef == null then throw new IllegalStateException("The editor is not mounted yet.")
    inputRef

  override protected def createNode(): ScrollPane =
    viewRef = FxDocumentView.create(session, support, theme, options)
    inputRef = FxEditorInput.attach(viewRef, inputOptions)
    viewRef.scrollPane

  override protected def onDispose(): Unit =
    if inputRef != null then inputRef.dispose()
    if viewRef != null then viewRef.dispose()
    super.onDispose()

object FxEditableComponent:

  /** The editable editor as a child of the enclosing component, in Scala EE UI's DSL. */
  def editor(
      session: EditorSession,
      support: FxViewSupport,
      theme: FxTheme = FxTheme.default,
      options: FxViewOptions = FxViewOptions(),
      input: FxInputOptions = FxInputOptions()
  )(body: FxEditableComponent ?=> Unit)(using AbstractComponent): FxEditableComponent =
    DslLayer.child(new FxEditableComponent(session, support, theme, options, input))(body)
