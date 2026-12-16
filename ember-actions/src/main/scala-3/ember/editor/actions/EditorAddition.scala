package ember.editor.actions

import ember.editor.core.EditorSession
import ember.editor.toolbar.ToolbarGroup

/** What an application adds to a document editor beside the editor's own parts
  * (docs/WORD-LEVEL-PLAN.md, 5.12; D-WL112): toolbar groups after the editor's, as the page
  * module's Layout group, and a ruler, on both platforms. An addition keeps the editors free of the
  * modules it needs (`ember-section` for the Layout group and the ruler, which the mail profile
  * does not have).
  */
trait EditorAddition:

  /** Whether the addition is about pages: an editor that shows no pages, with `FlowOnly` or without
    * the page module's view, leaves it out.
    */
  def needsPages: Boolean = false

  /** The groups over `session`, labelled in `text`'s language; `available` says whether the editor
    * takes commands now.
    */
  def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] = Vector.empty

  /** A ruler over the caret's paragraph, which the editor shows above the pages. */
  def ruler(
      session: EditorSession,
      actions: DocumentActions,
      text: ActionText,
      available: () => Boolean
  ): Option[ParagraphRuler] = None
