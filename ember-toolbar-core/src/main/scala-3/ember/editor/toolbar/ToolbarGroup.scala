package ember.editor.toolbar

/** A labelled ribbon group; its items still share the toolbar's single roving Tab stop.
  *
  * Since 3.0 a group holds any [[ToolbarItem]]; `actions` are its commands, as in 2.x.
  */
final case class ToolbarGroup(label: String, items: Vector[ToolbarItem]):

  /** The group's commands. */
  def actions: Vector[ToolbarAction] = items.collect { case action: ToolbarAction => action }

  /** The group with each of its commands changed by `change`, the other items as they are. */
  def mapActions(change: ToolbarAction => ToolbarAction): ToolbarGroup =
    copy(items = items.map {
      case action: ToolbarAction => change(action)
      case other                 => other
    })
