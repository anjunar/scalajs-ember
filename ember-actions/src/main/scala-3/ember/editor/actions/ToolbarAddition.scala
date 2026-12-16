package ember.editor.actions

import ember.editor.core.EditorSession
import ember.editor.toolbar.ToolbarGroup

/** Toolbar groups an application adds to a document editor beside the editor's own
  * (docs/WORD-LEVEL-PLAN.md, 5.12; D-WL112), as the page module's Layout group: the editors put
  * them after their own groups, on both platforms. An addition keeps the editors free of the
  * modules its groups need (`ember-section` for the Layout group, which the mail profile does not
  * have).
  */
trait ToolbarAddition:

  /** Whether the groups are about pages: an editor that shows no pages, with `FlowOnly` or without
    * the page module's view, leaves them out.
    */
  def needsPages: Boolean = false

  /** The groups over `session`, labelled in `text`'s language; `available` says whether the editor
    * takes commands now.
    */
  def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup]
