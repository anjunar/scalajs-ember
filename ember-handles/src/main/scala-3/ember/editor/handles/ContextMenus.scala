package ember.editor.handles

import ember.editor.core.*
import ember.editor.toolbar.*

/** One line of a context menu (WL11): a command, a choice with its options below it, or a
  * separator. A menu host draws it; what it runs is the item's own action, so that the menu does
  * what the toolbar's or the ribbon's button with the same id does.
  *
  * @param checked
  *   whether it is ticked, for a command that is on or an option that is chosen
  */
final case class MenuEntry(
    id: String,
    label: String,
    enabled: Boolean = true,
    checked: Boolean = false,
    children: Vector[MenuEntry] = Vector.empty,
    run: () => Either[EditorError, Unit] = () => Right(())
):
  def separator: Boolean = id == MenuEntry.Separator

object MenuEntry:

  /** The id of a separator. */
  val Separator: String = "-"

  val separatorEntry: MenuEntry = MenuEntry(Separator, "", enabled = false)

/** The context menus of a picture and of a table, from the ids of items the editor has (D-WL273): a
  * menu runs the same items a toolbar or a ribbon shows, found by id among them. An id the editor
  * has no item for is left out, and so is a separator that would stand at an end or beside another.
  */
object ContextMenus:

  /** The picture's menu, in Word's order. */
  val picture: Vector[String] = Vector(
    "cut",
    "copy",
    "paste",
    MenuEntry.Separator,
    "image-crop",
    "image-rotate-right",
    "image-rotate-left",
    "image-reset-size",
    MenuEntry.Separator,
    "wrap-text",
    MenuEntry.Separator,
    "alt-text",
    "replace-picture"
  )

  /** The table's menu, in Word's order. */
  val table: Vector[String] = Vector(
    "cut",
    "copy",
    "paste",
    MenuEntry.Separator,
    "insert-row-above",
    "insert-row-below",
    "insert-column-left",
    "insert-column-right",
    MenuEntry.Separator,
    "delete-row",
    "delete-column",
    "delete-table",
    MenuEntry.Separator,
    "merge-cells",
    "split-cell",
    MenuEntry.Separator,
    "table-select",
    "table-properties"
  )

  /** The menu of `ids` over `items`, the first item of each id; `dialog` opens a dialog item's
    * dialog by its id, as the editor does for its buttons.
    */
  def entries(
      ids: Vector[String],
      items: Vector[ToolbarItem],
      dialog: String => Either[EditorError, Unit]
  ): Vector[MenuEntry] =
    val byId  = items.reverseIterator.map(item => item.id -> item).toMap
    val lines = ids.flatMap { id =>
      if id == MenuEntry.Separator then Some(MenuEntry.separatorEntry)
      else byId.get(id).flatMap(entry(_, dialog))
    }
    tidy(lines)

  private def entry(
      item: ToolbarItem,
      dialog: String => Either[EditorError, Unit]
  ): Option[MenuEntry] =
    item match
      case action: ToolbarAction =>
        val state = action.state()
        Some(
          MenuEntry(
            action.id,
            action.label,
            state.enabled,
            state.pressed.contains("true"),
            run = action.activate
          )
        )
      case open: ToolbarDialog =>
        Some(MenuEntry(open.id, open.label, open.state().enabled, run = () => dialog(open.id)))
      case choice: ToolbarChoice[?] => Some(options(choice))
      case _                        => None

  private def options[A](choice: ToolbarChoice[A]): MenuEntry =
    val state = choice.state()
    MenuEntry(
      choice.id,
      choice.label,
      state.enabled,
      children = choice.options.map { option =>
        MenuEntry(
          s"${choice.id}:${choice.options.indexOf(option)}",
          option.label,
          state.enabled,
          state.current.contains(option.value),
          run = () => choice.choose(option.value)
        )
      }
    )

  // No separator at an end or beside another.
  private def tidy(lines: Vector[MenuEntry]): Vector[MenuEntry] =
    lines
      .foldLeft(Vector.empty[MenuEntry]) { (kept, line) =>
        if line.separator && (kept.isEmpty || kept.last.separator) then kept else kept :+ line
      }
      .reverse
      .dropWhile(_.separator)
      .reverse
