package ember.editor.actions

import ember.editor.toolbar.DialogKind

/** The dialogs of the document actions: a toolbar draws an item of one of these as a button that
  * opens the platform's dialog of that kind.
  */
object DocumentDialogs:

  /** The font dialog: [[FontSettings]] of the selection. */
  case object Font extends DialogKind

  /** The paragraph dialog: [[ParagraphSettings]] of the selection. */
  case object Paragraph extends DialogKind
