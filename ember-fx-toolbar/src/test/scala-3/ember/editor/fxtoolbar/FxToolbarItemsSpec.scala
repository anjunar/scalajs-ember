package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.dsl.DslLayer
import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.scene.control as jfxc
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** The items of the Word profile's toolbar besides actions, on JavaFX: a choice with icons as one
  * button per option, a choice without as a list, values as editable boxes, a gallery and a dialog
  * with its form.
  */
final class FxToolbarItemsSpec extends AnyFunSuite:

  private final class Items:
    var align     = "start"
    var size      = 11.0
    var family    = "Calibri"
    var style     = "normal"
    var spacing   = "single"
    var submitted = Map.empty[String, String]
    var enabled   = true
    val alignment = ToolbarChoice[String](
      "alignment",
      "Alignment",
      Vector(
        ToolbarOption("start", "Left", Some("format_align_left")),
        ToolbarOption("center", "Centre", Some("format_align_center"))
      ),
      () => ValueState(enabled, Some(align)),
      value => { align = value; Right(()) }
    )
    val lineSpacing = ToolbarChoice[String](
      "line-spacing",
      "Line spacing",
      Vector(ToolbarOption("single", "1.0"), ToolbarOption("double", "2.0")),
      () => ValueState(enabled, Some(spacing)),
      value => { spacing = value; Right(()) }
    )
    val fontSize = ToolbarValue[Double](
      "font-size",
      "Size",
      ValueKind.FontSize,
      () => Vector(10.0, 11.0, 12.0),
      () => ValueState(enabled, Some(size)),
      value => { size = value; Right(()) },
      value => if value == value.floor then value.toInt.toString else value.toString,
      text => text.trim.toDoubleOption.filter(_ > 0)
    )
    val fontFamily = ToolbarValue[String](
      "font-family",
      "Font",
      ValueKind.FontFamily,
      () => Vector("Calibri", "Cambria"),
      () => ValueState(enabled, Some(family)),
      value => { family = value; Right(()) },
      identity,
      text => Option(text.trim).filter(_.nonEmpty)
    )
    val gallery = ToolbarGallery[String](
      "style",
      "Styles",
      () =>
        Vector(
          GalleryEntry("normal", "Normal", Preview()),
          GalleryEntry("heading", "Heading 1", Preview(size = Some(16), bold = true))
        ),
      () => ValueState(enabled, Some(style)),
      value => { style = value; Right(()) }
    )
    val dialog = ToolbarDialog(
      "settings",
      "Settings",
      () => CommandState(enabled),
      () =>
        Right(
          DialogForm(
            "Settings",
            Vector(
              FormSection(
                "General",
                Vector(
                  FormField.Text("name", "Name", "first"),
                  FormField.Choice(
                    "kind",
                    "Kind",
                    Vector(FormOption("a", "A"), FormOption("b", "B")),
                    "a"
                  ),
                  FormField.Check("on", "On", ""),
                  FormField.Lines("list", "List", "a;b\n1;2", rows = 4)
                )
              )
            ),
            values =>
              if values("name").isEmpty then Left(ToolbarFailure("A name, please"))
              else { submitted = values; Right(()) }
          )
        ),
      Some("settings")
    )
    val groups = Vector(
      ToolbarGroup("Paragraph", Vector(alignment, lineSpacing)),
      ToolbarGroup("Font", Vector(fontFamily, fontSize, gallery, dialog))
    )

  private def mounted(f: FxToolbarFixture, items: Items): FxEditorToolbar =
    var toolbar = null: FxEditorToolbar
    f.fx {
      DslLayer.renderInto(f.box) {
        toolbar =
          FxEditorToolbar.editorToolbar(f.session, items.groups, "Items", () => f.focusEditor())()
      }
    }
    f.settle()
    toolbar

  test("a choice with icons is a button per option; one without, values and a gallery are lists"):
    val f = new FxToolbarFixture
    try
      val items   = new Items
      val toolbar = mounted(f, items)
      f.fx {
        val options = toolbar.buttons.filter(_._1 == "alignment").map(_._2)
        assert(options.size == 2)
        assert(options.map(_.getProperties.get(FxEditorToolbar.ValueKey)) == Vector("0", "1"))
        assert(options.head.asInstanceOf[jfxc.ToggleButton].isSelected)
        options(1).fire()
        assert(items.align == "center")
        toolbar.refresh()
        assert(options(1).asInstanceOf[jfxc.ToggleButton].isSelected)
        assert(!options.head.asInstanceOf[jfxc.ToggleButton].isSelected)

        val size = toolbar.field("font-size").get.asInstanceOf[jfxc.ComboBox[String]]
        assert(size.isEditable)
        assert(size.getValue == "11")
        assert(size.getItems.asScala.toVector == Vector("10", "11", "12"))
        size.setValue("14")
        assert(items.size == 14.0)

        val family = toolbar.field("font-family").get.asInstanceOf[jfxc.ComboBox[String]]
        assert(family.getValue == "Calibri")
        family.setValue("Cambria")
        assert(items.family == "Cambria")

        val spacing = toolbar.field("line-spacing").get.asInstanceOf[jfxc.ComboBox[Any]]
        assert(!spacing.isEditable)
        spacing.getSelectionModel.select(1)
        assert(items.spacing == "double")

        val gallery = toolbar.field("style").get.asInstanceOf[jfxc.ComboBox[Any]]
        assert(gallery.getItems.size == 2)
        gallery.getSelectionModel.select(1)
        assert(items.style == "heading")

        items.enabled = false
        toolbar.refresh()
        assert(size.isDisable && gallery.isDisable && options.head.isDisable)
        assert(toolbar.button("settings").get.isDisable)
      }
    finally f.dispose()

  test("a dialog opens its form, keeps a refused one open with the reason, and applies"):
    val f = new FxToolbarFixture
    try
      val items   = new Items
      val toolbar = mounted(f, items)
      f.fx(toolbar.button("settings").get.fire())
      val dialog = f.fx(toolbar.openDialog.get)
      f.fx {
        assert(dialog.title == "Settings")
        assert(
          dialog.values == Map("name" -> "first", "kind" -> "a", "on" -> "", "list" -> "a;b\n1;2")
        )
        assert(dialog.control("on").get.asInstanceOf[jfxc.CheckBox].isIndeterminate)
        // Text of several lines (WL10) is a text area that keeps its line breaks.
        val list = dialog.control("list").get.asInstanceOf[jfxc.TextArea]
        assert(list.getPrefRowCount == 4)
        list.setText("a;b\r\n1;2\n3;4")
        dialog.control("name").get.asInstanceOf[jfxc.TextField].setText("")
        dialog.applyNow()
      }
      assert(f.fx(dialog.error) == "A name, please")
      assert(f.fx(toolbar.openDialog).nonEmpty)
      f.fx {
        dialog.control("name").get.asInstanceOf[jfxc.TextField].setText("second")
        val kind = dialog.control("kind").get.asInstanceOf[jfxc.ComboBox[FormOption]]
        kind.setValue(kind.getItems.get(1))
        dialog.control("on").get.asInstanceOf[jfxc.CheckBox].setIndeterminate(false)
        dialog.control("on").get.asInstanceOf[jfxc.CheckBox].setSelected(true)
        dialog.applyNow()
      }
      assert(
        items.submitted ==
          Map("name" -> "second", "kind" -> "b", "on" -> "true", "list" -> "a;b\n1;2\n3;4")
      )
      assert(f.fx(toolbar.openDialog).isEmpty)
    finally f.dispose()
