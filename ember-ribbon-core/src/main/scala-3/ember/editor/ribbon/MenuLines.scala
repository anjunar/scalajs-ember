package ember.editor.ribbon

import ember.editor.core.*

/** The mark before a menu entry (docs/RIBBON-PLAN.md, 10.2). */
enum MenuMark:

  /** None: the entry runs a command or opens a dialog. */
  case Plain

  /** A toggle: on, off, or on for a part of the selection. */
  case Check(pressed: String)

  /** An option of a choice: the current one, or another. */
  case Radio(current: Boolean)

/** A line of an open menu, as both platforms draw it: read when the menu opens. */
enum MenuLine:

  /** @param id
    *   the item's id; `id:n` for the option `n` of a choice
    * @param shortcut
    *   the keys that do the same, as the platform writes them
    */
  case Entry(
      id: String,
      label: String,
      icon: Option[String],
      mark: MenuMark,
      enabled: Boolean,
      shortcut: Option[String],
      run: RibbonHost => Either[EditorError, Unit]
  )

  case Header(label: String)

  case Separator

object MenuLines:

  /** The lines of a menu now: the options of a choice as radio entries, a toggle as a check entry,
    * a dialog with an ellipsis.
    */
  def of(entries: Vector[BoundEntry], shortcut: String => Option[String]): Vector[MenuLine] =
    entries.flatMap {
      case entry: BoundEntry.Command =>
        val command = entry.command
        val state   = command.state
        Vector(
          MenuLine.Entry(
            command.id,
            if command.opensDialog then RibbonLabels.dialogEntry(command.label)
            else RibbonLabels.plain(command.label),
            command.icon,
            state.pressed.fold(MenuMark.Plain)(MenuMark.Check(_)),
            state.enabled,
            shortcut(command.id),
            command.run
          )
        )
      case entry: BoundEntry.Options =>
        val choice = entry.choice
        val state  = choice.state
        choice.options.zipWithIndex.map((option, index) =>
          MenuLine.Entry(
            s"${choice.id}:$index",
            option.name,
            option.icon,
            MenuMark.Radio(state.current.contains(index)),
            state.enabled,
            shortcut(s"${choice.id}:$index"),
            _ => choice.choose(index)
          )
        )
      case entry: BoundEntry.Header => Vector(MenuLine.Header(entry.label))
      case BoundEntry.Separator     => Vector(MenuLine.Separator)
    }

  /** Whether a menu has an entry that can be used now: else the button that opens it is
    * unavailable.
    */
  def available(entries: Vector[BoundEntry]): Boolean = entries.exists {
    case entry: BoundEntry.Command => entry.command.state.enabled
    case entry: BoundEntry.Options => entry.choice.state.enabled
    case _                         => false
  }
