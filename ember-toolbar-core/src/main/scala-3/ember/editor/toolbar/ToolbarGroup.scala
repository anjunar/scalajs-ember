package ember.editor.toolbar

import ember.editor.core.*

/** A labelled ribbon group; actions still share the toolbar's single roving Tab stop. */
final case class ToolbarGroup(label: String, actions: Vector[ToolbarAction])
