package ember.editor.fxhandles

import ember.editor.core.Subscription
import ember.editor.handles.MenuEntry
import javafx.scene.Node
import javafx.scene.control.*

/** Where the context menu of a picture or a table shows on JavaFX (WL11, D-WL273): the seam between
  * the menus' entries, which `ember-handles` makes, and a menu of a UI library.
  * [[FxMenuHost.native]] is JavaFX's own `ContextMenu`; an application whose UI library has a menu
  * of its own passes it to [[FxHandles]] instead.
  */
trait FxMenuHost:

  /** Shows `entries` as a menu at the screen point `(x, y)` over `owner`, named `label`; `back`
    * gives the focus back to the editor when it closes without a choice. Disposing the answer
    * closes it.
    */
  def show(
      owner: Node,
      x: Double,
      y: Double,
      label: String,
      entries: Vector[MenuEntry],
      back: () => Unit
  ): Subscription

object FxMenuHost:

  /** JavaFX's own context menu: a command a `MenuItem` (a `CheckMenuItem` where it is on or off), a
    * choice a submenu of `RadioMenuItem`s, a separator a `SeparatorMenuItem`. Each item has the
    * entry's id as its id.
    */
  val native: FxMenuHost = new NativeFxMenuHost

private final class NativeFxMenuHost extends FxMenuHost:

  def show(
      owner: Node,
      x: Double,
      y: Double,
      label: String,
      entries: Vector[MenuEntry],
      back: () => Unit
  ): Subscription =
    val menu                             = new ContextMenu()
    var chosen                           = false
    def item(entry: MenuEntry): MenuItem =
      if entry.id == MenuEntry.Separator then new SeparatorMenuItem()
      else if entry.children.nonEmpty then
        val sub    = new Menu(entry.label)
        val toggle = new ToggleGroup()
        entry.children.foreach { child =>
          val radio = new RadioMenuItem(child.label)
          radio.setId(child.id)
          radio.setToggleGroup(toggle)
          radio.setSelected(child.checked)
          radio.setDisable(!child.enabled)
          radio.setOnAction(_ =>
            chosen = true
            child.run(): Unit
          )
          sub.getItems.add(radio)
        }
        sub.setId(entry.id)
        sub.setDisable(!entry.enabled)
        sub
      else
        val plain =
          if entry.checked then
            val check = new CheckMenuItem(entry.label)
            check.setSelected(true)
            check
          else new MenuItem(entry.label)
        plain.setId(entry.id)
        plain.setDisable(!entry.enabled)
        plain.setOnAction(_ =>
          chosen = true
          entry.run(): Unit
        )
        plain
    entries.foreach(entry => menu.getItems.add(item(entry)))
    menu.getProperties.put(FxHandles.MenuLabel, label)
    menu.getStyleClass.add("ember-fx-context-menu")
    menu.setOnHidden(_ => if !chosen then back())
    menu.show(owner, x, y)
    Subscription(() => menu.hide())
