package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.control.ControlDsl
import com.anjunar.scalaee.ui.javafx.control.dialog.{Dialog, DialogPane}
import com.anjunar.scalaee.ui.javafx.control.text.Label
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.application.Platform
import javafx.event.ActionEvent
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.control as jfxc
import javafx.scene.layout.GridPane
import javafx.scene.paint.Color
import javafx.scene.shape.Rectangle
import javafx.stage.Modality

/** A [[DialogForm]] as a window-modal JavaFX dialog of Scala EE UI: a titled grid per section, a
  * text field (an editable combo box where it has suggestions), a combo box or a check box per
  * field, the error of the last Apply, Apply and Cancel. A check box of a mixed selection starts
  * undecided and stays so until it is clicked. Apply keeps the dialog open when the form refuses
  * the values; Cancel and Escape close it.
  *
  * On the JavaFX application thread only.
  */
final class FxFormDialog private[fxtoolbar] (form: DialogForm, finished: () => Unit):

  private val applyType  = new jfxc.ButtonType(form.apply, jfxc.ButtonBar.ButtonData.OK_DONE)
  private val cancelType = new jfxc.ButtonType(form.cancel, jfxc.ButtonBar.ButtonData.CANCEL_CLOSE)

  // A form with actions has a button for each and none for Apply; the default action answers Enter.
  private val actionTypes: Vector[(FormAction, jfxc.ButtonType)] = form.actions.map { action =>
    action -> new jfxc.ButtonType(
      action.label,
      if action.default then jfxc.ButtonBar.ButtonData.OK_DONE else jfxc.ButtonBar.ButtonData.OTHER
    )
  }

  private var component: Dialog[jfxc.ButtonType]   = null
  private var dialog: jfxc.Dialog[jfxc.ButtonType] = null
  private var inputs                               = Vector.empty[(FormField, Node)]
  private var message: jfxc.Label                  = null
  private var done                                 = false

  /** The dialog's window title. */
  def title: String = form.title

  /** The control of a field, by its key. */
  def control(key: String): Option[Node] = inputs.find(_._1.key == key).map(_._2)

  /** The fields' values, as Apply would hand them to the form. */
  def values: Map[String, String] =
    inputs.map { (field, node) =>
      field.key -> (node match
        case box: jfxc.CheckBox      => if box.isIndeterminate then "" else box.isSelected.toString
        case combo: jfxc.ComboBox[?] =>
          if combo.isEditable then Option(combo.getEditor.getText).getOrElse("")
          else
            Option(combo.getValue).collect { case option: FormOption => option.value }.getOrElse("")
        case text: jfxc.TextField => Option(text.getText).getOrElse("")
        case area: jfxc.TextArea  => Option(area.getText).getOrElse("").replace("\r\n", "\n")
        case _                    => field.value)
    }.toMap

  /** The message the dialog shows: the error of the last Apply, or the answer of the last action;
    * empty while there is none.
    */
  def error: String = if message == null then "" else message.getText

  /** Presses Apply. */
  def applyNow(): Unit = buttonOf(applyType).foreach(_.fire())

  /** Presses the button of the action `key`. */
  def press(key: String): Unit =
    actionTypes.find(_._1.key == key).flatMap((_, kind) => buttonOf(kind)).foreach(_.fire())

  /** Presses Cancel. */
  def cancelNow(): Unit = buttonOf(cancelType).foreach(_.fire())

  /** The JavaFX dialog. */
  def native: jfxc.Dialog[jfxc.ButtonType] = dialog

  private[fxtoolbar] def show(owner: AbstractComponent): Unit =
    component = Dialog.dialog[jfxc.ButtonType, String](
      form.title,
      if form.modal then Modality.WINDOW_MODAL else Modality.NONE,
      show = false
    ) {
      DialogPane.dialogPane {
        ControlDsl.content {
          VBox.vbox {
            summon[VBox].node.setSpacing(10.0)
            // One grid for every group, so that the fields of all of them stand in one line.
            val grid = new GridPane()
            grid.setHgap(8.0)
            grid.setVgap(6.0)
            var row = 0
            form.sections.foreach { section =>
              // A form of one group may leave it without a name: the title says it all.
              val named = section.label.nonEmpty
              if named then
                val caption = new jfxc.Label(section.label)
                caption.getStyleClass.add("ember-form-section")
                caption.setStyle("-fx-font-weight: bold")
                GridPane.setMargin(caption, new Insets(if row == 0 then 0 else 6, 0, 0, 0))
                grid.add(caption, 0, row, 2, 1)
                row += 1
              val inset = new Insets(0, 0, 0, if named then 12 else 0)
              section.fields.foreach { field =>
                val node = controlOf(field)
                inputs :+= field -> node
                node match
                  case _: jfxc.CheckBox =>
                    GridPane.setMargin(node, inset)
                    grid.add(node, 0, row, 2, 1)
                    row += 1
                  case _: jfxc.TextArea =>
                    // A text of several lines has its label over it, as wide as the text: the label
                    // may be a sentence.
                    val label = new jfxc.Label(field.label)
                    label.setLabelFor(node)
                    label.setWrapText(true)
                    label.setMinWidth(0)
                    label.setPrefWidth(0)
                    label.setMaxWidth(Double.MaxValue)
                    GridPane.setMargin(label, inset)
                    GridPane.setMargin(node, inset)
                    grid.add(label, 0, row, 2, 1)
                    grid.add(node, 0, row + 1, 2, 1)
                    row += 2
                  case _ =>
                    val label = new jfxc.Label(field.label)
                    label.setLabelFor(node)
                    GridPane.setMargin(label, inset)
                    grid.add(label, 0, row)
                    grid.add(node, 1, row)
                    row += 1
              }
            }
            summon[VBox].node.getChildren.add(grid)
            message = Label.label("")().node
          }
        }
        if actionTypes.isEmpty then DialogPane.buttonTypes(applyType, cancelType)
        else DialogPane.buttonTypes(actionTypes.map(_._2) :+ cancelType*)
      }
    }(using owner, summon)
    dialog = component.native
    message.getStyleClass.add("ember-dialog-error")
    message.setWrapText(true)
    buttonOf(applyType).foreach(
      _.addEventFilter(
        ActionEvent.ACTION,
        (event: ActionEvent) =>
          form.submit(values) match
            case Left(failure) =>
              event.consume()
              message.setText(failure.message)
            case Right(()) => message.setText("")
      )
    )
    actionTypes.foreach { (action, kind) =>
      buttonOf(kind).foreach(
        _.addEventFilter(
          ActionEvent.ACTION,
          (event: ActionEvent) =>
            // An action keeps the dialog open: its answer goes into the message line.
            event.consume()
            message.setText(action.run(values).fold(_.message, identity))
        )
      )
    }
    // The showing state, not the component's `onResult`: Scala EE UI unmounts the component when it
    // is hidden, and unmounting its owner hides the window without a dialog event.
    dialog.showingProperty.addListener((_, _, showing) => if !showing then end())
    dialog.show()
    inputs.headOption.foreach((_, first) => Platform.runLater(() => first.requestFocus()))

  private def controlOf(field: FormField): Node =
    field match
      case FormField.Text(_, label, value, suggestions, columns) =>
        if suggestions.isEmpty then
          val text = new jfxc.TextField(value)
          text.setPrefColumnCount(columns)
          text.setAccessibleText(label)
          text
        else
          val combo = new jfxc.ComboBox[String]()
          combo.setEditable(true)
          combo.getItems.setAll(suggestions*)
          combo.getEditor.setText(value)
          combo.getEditor.setPrefColumnCount(columns)
          combo.setAccessibleText(label)
          combo
      case FormField.Choice(_, label, options, value) =>
        val combo = new jfxc.ComboBox[FormOption]()
        combo.getItems.setAll(options*)
        combo.setCellFactory(_ => FxFormDialog.OptionCell())
        combo.setButtonCell(FxFormDialog.OptionCell())
        options.find(_.value == value).foreach(combo.setValue)
        combo.setAccessibleText(label)
        combo
      case FormField.Secret(_, label, columns, _) =>
        val secret = new jfxc.PasswordField()
        secret.setPrefColumnCount(columns)
        secret.setAccessibleText(label)
        secret
      case FormField.Lines(_, label, value, rows, columns) =>
        val area = new jfxc.TextArea(value)
        area.setPrefRowCount(rows)
        area.setPrefColumnCount(columns)
        area.setAccessibleText(label)
        area
      case FormField.Check(_, label, value) =>
        val box = new jfxc.CheckBox(label)
        box.setAllowIndeterminate(value.isEmpty)
        if value.isEmpty then box.setIndeterminate(true) else box.setSelected(value == "true")
        // Once clicked, a box decides: it no longer cycles back to undecided.
        box.selectedProperty.addListener((_, _, _) => box.setAllowIndeterminate(false))
        box.indeterminateProperty.addListener((_, _, _) => box.setAllowIndeterminate(false))
        box

  /** Closes the dialog without applying anything. */
  private[fxtoolbar] def close(): Unit =
    if dialog != null then
      if dialog.isShowing then dialog.close()
      else end()

  private def buttonOf(kind: jfxc.ButtonType): Option[jfxc.Button] =
    if component == null || component.isDisposed then None
    else
      Option(component.pane.node.lookupButton(kind)).collect { case button: jfxc.Button => button }

  private def end(): Unit = if !done then
    done = true
    form.closed()
    if component != null && !component.isDisposed && component.isBound then
      Runtime.unmount(component)
    finished()

private[fxtoolbar] object FxFormDialog:

  /** A swatch of `0xRRGGBB`. */
  def swatch(rgb: Int): Rectangle =
    val box = new Rectangle(14, 14, Color.rgb((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff))
    box.setStroke(Color.gray(0.5))
    box

  /** A cell of a form option: its label, and its colour as a swatch. */
  final class OptionCell extends jfxc.ListCell[FormOption]:
    override protected def updateItem(item: FormOption, empty: Boolean): Unit =
      super.updateItem(item, empty)
      if empty || item == null then
        setText(null)
        setGraphic(null)
      else
        setText(item.label)
        setGraphic(item.color.map(swatch).orNull)
