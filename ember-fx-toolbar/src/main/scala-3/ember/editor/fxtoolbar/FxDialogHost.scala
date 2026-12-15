package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.control.ControlDsl
import com.anjunar.scalaee.ui.javafx.control.dialog.{Dialog, DialogPane}
import com.anjunar.scalaee.ui.javafx.control.text.{Label, TextField}
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.application.Platform
import javafx.event.ActionEvent
import javafx.scene.control as jfxc
import javafx.stage.Modality

/** The texts of a dialog's buttons; an application passes them in its language. The defaults are
  * the browser's `EditorDialog` texts.
  */
final case class FxDialogTexts(apply: String = "Übernehmen", cancel: String = "Abbrechen")

/** Opens Ember's editor dialogs (link, image) as JavaFX dialogs of Scala EE UI, one at a time: the
  * counterpart of the browser's `EditorDialogHost`, over the same [[EditorDialogService]].
  *
  * `open` captures the selection as a [[DialogTarget]] and shows a window-modal dialog with one
  * text field per entry of `fields` (caption, first value). Apply runs `submit` with the fields'
  * values: the dialog closes when it succeeds and shows the error and stays open when it fails.
  * `extra` is a further button (remove the link), which works the same. Cancel and Escape close it.
  * Closing gives the focus back to the editor through `focusEditor`.
  *
  * `owner` is the component the dialogs belong to: a dialog takes the window of the scene `owner`
  * is in as its owner, and unmounting `owner` closes it.
  *
  * On the JavaFX application thread only.
  */
final class FxDialogHost(
    service: EditorDialogService,
    owner: AbstractComponent,
    focusEditor: () => Unit = () => (),
    texts: FxDialogTexts = FxDialogTexts()
):

  private var opened   = Option.empty[FxOpenDialog]
  private var disposed = false

  /** Whether a dialog is open. */
  def isOpen: Boolean = opened.nonEmpty

  /** The open dialog, for an application's tests and the editor's own. */
  private[editor] def current: Option[FxOpenDialog] = opened

  def open(title: String, fields: Vector[(String, String)])(
      submit: (DialogTarget, Vector[String]) => Either[EditorError, Unit],
      extra: Option[(String, (DialogTarget, Vector[String]) => Either[EditorError, Unit])] = None
  ): Either[EditorError, Unit] =
    if disposed || opened.nonEmpty then
      Left(ToolbarFailure("Ein Dialog ist bereits geöffnet oder geschlossen."))
    else
      service.capture().map { target =>
        val dialog = new FxOpenDialog(
          title,
          fields,
          texts,
          values => submit(target, values),
          extra.map((label, callback) =>
            label -> ((values: Vector[String]) => callback(target, values))
          ),
          () => finish(target)
        )
        opened = Some(dialog)
        dialog.show(owner)
      }

  /** Closes the open dialog, as Cancel would. */
  def close(): Unit = opened.foreach(_.close())

  def dispose(): Unit =
    close()
    disposed = true

  private def finish(target: DialogTarget): Unit =
    opened = None
    service.cancel(target)
    if !disposed then focusEditor()

/** An open editor dialog: its fields, its buttons and the error it shows. */
final class FxOpenDialog private[fxtoolbar] (
    title: String,
    fieldSpecs: Vector[(String, String)],
    texts: FxDialogTexts,
    submit: Vector[String] => Either[EditorError, Unit],
    extraSpec: Option[(String, Vector[String] => Either[EditorError, Unit])],
    finished: () => Unit
):

  private val applyType  = new jfxc.ButtonType(texts.apply, jfxc.ButtonBar.ButtonData.OK_DONE)
  private val cancelType = new jfxc.ButtonType(texts.cancel, jfxc.ButtonBar.ButtonData.CANCEL_CLOSE)
  private val extraType  =
    extraSpec.map((label, _) => new jfxc.ButtonType(label, jfxc.ButtonBar.ButtonData.OTHER))

  private var component: Dialog[jfxc.ButtonType]   = null
  private var dialog: jfxc.Dialog[jfxc.ButtonType] = null
  private var inputs                               = Vector.empty[jfxc.TextField]
  private var message: jfxc.Label                  = null
  private var done                                 = false

  /** The text fields, in the order of the fields. */
  def fields: Vector[jfxc.TextField] = inputs

  /** The error the dialog shows, empty while there is none. */
  def error: String = if message == null then "" else message.getText

  /** The dialog's window title. */
  def windowTitle: String = title

  /** Presses Apply. */
  def applyNow(): Unit = buttonOf(applyType).foreach(_.fire())

  /** Presses the further button, if there is one. */
  def extraNow(): Unit = extraType.flatMap(buttonOf).foreach(_.fire())

  /** Presses Cancel. */
  def cancelNow(): Unit = buttonOf(cancelType).foreach(_.fire())

  /** The JavaFX dialog. */
  def native: jfxc.Dialog[jfxc.ButtonType] = dialog

  private[fxtoolbar] def show(owner: AbstractComponent): Unit =
    component = Dialog.dialog[jfxc.ButtonType, String](title, Modality.WINDOW_MODAL, show = false) {
      DialogPane.dialogPane {
        ControlDsl.content {
          VBox.vbox {
            summon[VBox].node.setSpacing(6.0)
            inputs = fieldSpecs.map { (caption, initial) =>
              Label.label(caption)()
              val field = TextField.textField().node
              field.setText(initial)
              field.setPrefColumnCount(36)
              field
            }
            message = Label.label("")().node
          }
        }
        DialogPane.buttonTypes((Vector(applyType) ++ extraType ++ Vector(cancelType))*)
      }
    }(using owner, summon)
    dialog = component.native
    message.getStyleClass.add("ember-dialog-error")
    message.setWrapText(true)
    inputs.lazyZip(fieldSpecs).foreach((input, spec) => input.setAccessibleText(spec._1))
    // Apply and the further action keep the dialog open when they fail: the event is consumed.
    guard(applyType, () => submit(values))
    extraSpec.zip(extraType).foreach((spec, kind) => guard(kind, () => spec._2(values)))
    // The showing state, not the component's `onResult`: Scala EE UI unmounts the component when it is hidden, and
    // unmounting its owner hides the window without a dialog event.
    dialog.showingProperty.addListener((_, _, showing) => if !showing then end())
    dialog.show()
    inputs.headOption.foreach(first => Platform.runLater(() => first.requestFocus()))

  /** Closes the dialog without applying anything. */
  private[fxtoolbar] def close(): Unit =
    if dialog != null then
      if dialog.isShowing then dialog.close()
      else end()

  private def values: Vector[String] = inputs.map(input => Option(input.getText).getOrElse(""))

  private def buttonOf(kind: jfxc.ButtonType): Option[jfxc.Button] =
    if component == null || component.isDisposed then None
    else
      Option(component.pane.node.lookupButton(kind)).collect { case button: jfxc.Button => button }

  private def guard(kind: jfxc.ButtonType, run: () => Either[EditorError, Unit]): Unit =
    buttonOf(kind).foreach(
      _.addEventFilter(
        ActionEvent.ACTION,
        (event: ActionEvent) =>
          run() match
            case Left(failure) =>
              event.consume()
              message.setText(failure.message)
            case Right(()) => message.setText("")
      )
    )

  private def end(): Unit = if !done then
    done = true
    if component != null && !component.isDisposed && component.isBound then
      Runtime.unmount(component)
    finished()
