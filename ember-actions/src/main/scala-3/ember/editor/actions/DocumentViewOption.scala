package ember.editor.actions

/** How a `DocumentEditor` shows its document (docs/WORD-LEVEL-PLAN.md, 5.12, the owner's
  * requirement of 2026-12-15).
  */
enum DocumentViewOption:

  /** One continuous surface, the start; the user may switch to pages where the application hands
    * the editor a page view.
    */
  case Flow

  /** Pages, the start; the user may switch to the continuous surface. Needs a page view, which the
    * page module brings (WL5); without one the editor shows the continuous surface.
    */
  case Page

  /** Only the continuous surface: no switch, no page setup, no print layout. The mail composer's
    * view.
    */
  case FlowOnly
