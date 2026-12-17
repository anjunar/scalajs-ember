package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.AbstractComponent
import ember.editor.toolbar.DialogForm

/** Shows [[DialogForm]]s over a component, one at a time, as [[FxEditorToolbar]] shows its own: for
  * a command surface of another module, such as a ribbon (docs/RIBBON-PLAN.md, 10.7).
  *
  * On the JavaFX application thread only.
  *
  * @param owner
  *   the component the dialogs belong to; they go with it
  * @param closed
  *   called after a dialog closed, whichever way
  */
final class FxFormDialogs(owner: AbstractComponent, closed: () => Unit = () => ()):

  private var shown = Option.empty[FxFormDialog]

  /** The open dialog, if one is open. */
  def current: Option[FxFormDialog] = shown

  /** Shows a form's dialog; one that is open closes first. */
  def open(form: DialogForm): FxFormDialog =
    close()
    lazy val dialog: FxFormDialog = new FxFormDialog(
      form,
      () =>
        if shown.contains(dialog) then shown = None
        closed()
    )
    shown = Some(dialog)
    dialog.show(owner)
    dialog

  /** Closes the open dialog without applying anything. */
  def close(): Unit =
    shown.foreach(_.close())
    shown = None
