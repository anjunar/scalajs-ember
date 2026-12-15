package ember.editor.fxtoolbar

import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.event.ActionEvent
import javafx.scene.Node
import javafx.scene.control as jfxc
import javafx.scene.input.{KeyCode, KeyEvent}
import javafx.scene.layout.{Pane, StackPane}
import javafx.scene.shape.Line

/** A field of the JavaFX toolbar beside its buttons: an editable combo box for a value the user
  * types (a font, a size), a combo box for a list (a choice without icons, the style gallery, a
  * colour). Each is a focus stop of its own, and the arrow keys stay inside it.
  */
private[fxtoolbar] sealed trait FxToolbarField:
  def node: jfxc.ComboBox[?]
  def refresh(): Unit

/** A value the user types or picks: Enter or a pick sets it and gives the focus back to the editor;
  * leaving the box sets it too; a text that does not parse is reported and the box shows the value
  * again; Escape shows it again and gives the focus back.
  */
private[fxtoolbar] final class FxValueBox[A](
    value: ToolbarValue[A],
    val node: jfxc.ComboBox[String],
    report: EditorError => Unit,
    focusEditor: () => Unit
) extends FxToolbarField:

  private var refreshing = false

  node.setEditable(true)
  node.getStyleClass.add("ember-toolbar-field")
  node.getProperties.put(FxEditorToolbar.CommandKey, value.id)
  node.setAccessibleText(value.label)
  node.setTooltip(new jfxc.Tooltip(value.label))
  node.getItems.setAll(value.suggestions().map(value.show)*)
  node.setPrefWidth(if value.kind == ValueKind.FontSize then 70.0 else 160.0)
  node.setOnAction((_: ActionEvent) => if !refreshing then commit())
  node.addEventFilter(
    KeyEvent.KEY_PRESSED,
    (event: KeyEvent) =>
      if event.getCode == KeyCode.ESCAPE then
        event.consume()
        refresh()
        focusEditor()
  )

  private def shown: String = value.state().current.map(value.show).getOrElse("")

  private def commit(): Unit =
    val text = Option(node.getValue).getOrElse("")
    if text != shown then
      val result = value.parse(text) match
        case Some(parsed) => value.set(parsed)
        case None         => Left(ToolbarFailure(s"${value.label}: $text"))
      result.left.foreach(report)
      refresh()
    if node.isFocused then focusEditor()

  def refresh(): Unit =
    refreshing = true
    try
      val state = value.state()
      node.setDisable(!state.enabled)
      val text = state.current.map(value.show).getOrElse("")
      node.setValue(text)
      node.getEditor.setText(text)
    finally refreshing = false

/** One of a list: picking an entry runs it and gives the focus back to the editor. The box shows
  * nothing where the selection holds several values.
  */
private[fxtoolbar] final class FxListBox(
    id: String,
    label: String,
    val node: jfxc.ComboBox[FxListBox.Entry],
    entries: () => Vector[FxListBox.Entry],
    current: () => (Boolean, Option[Int]),
    choose: Int => Either[EditorError, Unit],
    report: EditorError => Unit,
    focusEditor: () => Unit
) extends FxToolbarField:

  private var refreshing = false
  private var shownItems = Vector.empty[FxListBox.Entry]

  node.getStyleClass.add("ember-toolbar-field")
  node.getProperties.put(FxEditorToolbar.CommandKey, id)
  node.setAccessibleText(label)
  node.setTooltip(new jfxc.Tooltip(label))
  node.setCellFactory(_ => FxListBox.Cell(preview = true))
  node.setButtonCell(FxListBox.Cell(preview = false))
  node.setOnAction((_: ActionEvent) =>
    if !refreshing then
      val index = node.getSelectionModel.getSelectedIndex
      if index >= 0 then
        choose(index).left.foreach(report)
        refresh()
        focusEditor()
  )

  def refresh(): Unit =
    refreshing = true
    try
      val next = entries()
      if next != shownItems then
        node.getItems.setAll(next*)
        shownItems = next
      val (enabled, selected) = current()
      node.setDisable(!enabled)
      selected.filter(shownItems.indices.contains) match
        case Some(index) => node.getSelectionModel.select(index)
        case None        =>
          node.getSelectionModel.clearSelection()
          node.setValue(null)
    finally refreshing = false

private[fxtoolbar] object FxListBox:

  /** An entry: its text, its look in the list (JavaFX CSS), a swatch. */
  final case class Entry(label: String, style: String = "", swatch: Option[Int] = None)

  final class Cell(preview: Boolean) extends jfxc.ListCell[Entry]:
    override protected def updateItem(item: Entry, empty: Boolean): Unit =
      super.updateItem(item, empty)
      if empty || item == null then
        setText(null)
        setGraphic(null)
        setStyle("")
      else
        setText(item.label)
        setGraphic(item.swatch.map(FxFormDialog.swatch).orNull)
        setStyle(if preview then item.style else "")

  /** A gallery entry's look: font, size (capped so that a heading fits), colour, weight, slant. */
  def previewStyle(preview: Preview): String =
    Vector(
      preview.family.map(family => s"-fx-font-family: \"${family.replace("\"", "")}\""),
      preview.size.map(size => s"-fx-font-size: ${math.min(size, 24.0).round}px"),
      preview.color.map(rgb => f"-fx-text-fill: #$rgb%06x"),
      Option.when(preview.bold)("-fx-font-weight: bold"),
      Option.when(preview.italic)("-fx-font-style: italic")
    ).flatten.mkString("; ")

/** Small drawn glyphs for the icons the toolbar shows without an icon font: alignment. */
private[fxtoolbar] object FxGlyphs:

  def of(icon: String): Option[Node] =
    val widths: Option[Vector[(Double, Double)]] = icon match
      case "format_align_left"   => Some(Vector(0.0 -> 14.0, 0.0 -> 9.0, 0.0 -> 14.0, 0.0 -> 9.0))
      case "format_align_center" => Some(Vector(0.0 -> 14.0, 2.5 -> 11.5, 0.0 -> 14.0, 2.5 -> 11.5))
      case "format_align_right"  => Some(Vector(0.0 -> 14.0, 5.0 -> 14.0, 0.0 -> 14.0, 5.0 -> 14.0))
      case "format_align_justify" => Some(Vector.fill(4)(0.0 -> 14.0))
      case _                      => None
    widths.map { lines =>
      val pane = new Pane()
      pane.setMinSize(14, 12)
      pane.setPrefSize(14, 12)
      lines.zipWithIndex.foreach { case ((from, to), row) =>
        val line = new Line(from, row * 3.5 + 1, to, row * 3.5 + 1)
        line.getStyleClass.add("ember-toolbar-glyph")
        line.setStrokeWidth(1.5)
        pane.getChildren.add(line)
      }
      new StackPane(pane)
    }
