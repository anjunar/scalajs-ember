package ember.editor.fxtoolbar

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.dsl.DslLayer
import ember.editor.core.*
import ember.editor.toolbar.*
import javafx.scene.control as jfxc
import javafx.scene.input.KeyCode
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** The command toolbar on JavaFX: its buttons, their states, the pointer and the keyboard. */
final class FxEditorToolbarSpec extends AnyFunSuite:

  /** Three groups: a toggle whose pressed state follows the text, a plain action that fails, a
    * disabled one, and one more plain action.
    */
  private final class Actions(f: FxToolbarFixture):
    var runs                 = 0
    var reads                = 0
    var disabled             = false
    def startsWithX: Boolean = f.session.document.inDocumentOrder
      .collect { case t: TextNode => t.text }
      .mkString
      .startsWith("x")
    val toggle = ToolbarAction(
      "toggle",
      "Toggle it",
      () =>
        reads += 1
        CommandState(!disabled, Some(if startsWithX then "true" else "false"))
      ,
      () =>
        runs += 1
        Right(())
      ,
      shortLabel = Some("T")
    )
    val failing = ToolbarAction(
      "failing",
      "Fails",
      () => CommandState(true),
      () => Left(ToolbarFailure("nope"))
    )
    val off    = ToolbarAction("off", "Never", () => CommandState(false), () => Right(()))
    val last   = ToolbarAction("last", "Last one", () => CommandState(true), () => Right(()))
    val groups = Vector(
      ToolbarGroup("one", Vector(toggle)),
      ToolbarGroup("two", Vector(failing, off)),
      ToolbarGroup("three", Vector(last))
    )

  private def mounted(
      f: FxToolbarFixture,
      a: Actions,
      reported: Vector[EditorError] => Unit = _ => ()
  ) =
    var errors  = Vector.empty[EditorError]
    var toolbar = null: FxEditorToolbar
    f.fx {
      DslLayer.renderInto(f.box) {
        toolbar = FxEditorToolbar.editorToolbar(
          f.session,
          a.groups,
          "Test toolbar",
          () => f.focusEditor(),
          error =>
            errors :+= error
            reported(errors)
        )()
      }
    }
    f.settle()
    toolbar

  test(
    "one button per action, a toggle button where the action has a pressed state, separators between groups"
  ) {
    val f = new FxToolbarFixture
    try
      val a       = new Actions(f)
      val toolbar = mounted(f, a)
      f.fx {
        assert(toolbar.buttons.map(_._1) == Vector("toggle", "failing", "off", "last"))
        val items = toolbar.node.getItems.asScala.toVector
        assert(
          items.map(_.getClass.getSimpleName) == Vector(
            "ToggleButton",
            "Separator",
            "Button",
            "Button",
            "Separator",
            "Button"
          )
        )
        val toggle = toolbar.button("toggle").get
        assert(toggle.getText == "T")
        assert(toggle.getAccessibleText == "Toggle it")
        assert(toggle.getTooltip.getText == "Toggle it")
        assert(toggle.getProperties.get(FxEditorToolbar.CommandKey) == "toggle")
        assert(toolbar.button("failing").get.getText == "Fails")
        assert(toolbar.button("off").get.isDisabled)
        assert(toolbar.node.getAccessibleText == "Test toolbar")
        assert(toolbar.node.getStyleClass.contains("ember-toolbar"))
      }
    finally f.dispose()
  }

  test("the states follow the session's commits and refresh") {
    val f = new FxToolbarFixture
    try
      val a       = new Actions(f)
      val toolbar = mounted(f, a)
      val toggle  = f.fx(toolbar.button("toggle").get.asInstanceOf[jfxc.ToggleButton])
      assert(f.fx(toggle.isSelected) == false)
      f.edit()
      assert(f.fx(toggle.isSelected) == true)
      a.disabled = true
      assert(f.fx(toggle.isDisabled) == false) // nothing told the toolbar yet
      f.fx(toolbar.refresh())
      assert(f.fx(toggle.isDisabled) == true)
    finally f.dispose()
  }

  test("a click runs the action and gives the focus back to the editor; a failure is reported") {
    val f = new FxToolbarFixture
    try
      val a        = new Actions(f)
      var reported = Vector.empty[EditorError]
      val toolbar  = mounted(f, a, errors => reported = errors)
      f.fx {
        val toggle = toolbar.button("toggle").get
        toggle.requestFocus()
        f.press(toggle)
        toggle.fire()
      }
      assert(a.runs == 1)
      assert(f.focusOwner eq f.editor)
      f.fx {
        val failing = toolbar.button("failing").get
        failing.requestFocus()
        failing.fire() // by the keyboard: the focus stays
      }
      assert(reported.map(_.message) == Vector("nope"))
      assert(f.focusOwner eq f.fx(toolbar.button("failing").get))
    finally f.dispose()
  }

  test(
    "the keyboard: one Tab stop, the arrows, Home and End over the enabled buttons, Escape to the editor"
  ) {
    val f = new FxToolbarFixture
    try
      val a       = new Actions(f)
      val toolbar = mounted(f, a)
      def stops   = f.fx(toolbar.buttons.collect {
        case (id, button) if button.isFocusTraversable => id
      })
      assert(stops == Vector("toggle"))
      f.fx(toolbar.button("toggle").get.requestFocus())
      f.fx(f.key(f.focusOwner, KeyCode.RIGHT))
      assert(f.focusOwner eq f.fx(toolbar.button("failing").get))
      f.fx(f.key(f.focusOwner, KeyCode.RIGHT)) // "off" is disabled and skipped
      assert(f.focusOwner eq f.fx(toolbar.button("last").get))
      assert(stops == Vector("last"))
      f.fx(f.key(f.focusOwner, KeyCode.RIGHT)) // around
      assert(f.focusOwner eq f.fx(toolbar.button("toggle").get))
      f.fx(f.key(f.focusOwner, KeyCode.LEFT))
      assert(f.focusOwner eq f.fx(toolbar.button("last").get))
      f.fx(f.key(f.focusOwner, KeyCode.HOME))
      assert(f.focusOwner eq f.fx(toolbar.button("toggle").get))
      f.fx(f.key(f.focusOwner, KeyCode.END))
      assert(f.focusOwner eq f.fx(toolbar.button("last").get))
      f.fx(f.key(f.focusOwner, KeyCode.ESCAPE))
      assert(f.focusOwner eq f.editor)
    finally f.dispose()
  }

  test("unmounting stops following the session") {
    val f = new FxToolbarFixture
    try
      val a       = new Actions(f)
      val toolbar = mounted(f, a)
      f.fx(Runtime.unmount(toolbar))
      val before = a.reads
      f.edit()
      assert(a.reads == before)
      assert(f.fx(toolbar.buttons).isEmpty)
    finally f.dispose()
  }
