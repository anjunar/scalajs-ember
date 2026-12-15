package ember.editor.document

import ember.editor.ui.ViewSupport

/** The Word profile in the browser (docs/WORD-LEVEL-PLAN.md, WL2): every node of the profile as its
  * shape in [[DocumentSemantics]], formatted text with its resolved formatting as typed CSS, the
  * root as a column whose blocks space themselves. The twin of `ember-fx-document`.
  *
  * The views read the document each node is in, so a paragraph shows the styles in the head. When a
  * style changes, the session's indexes name every paragraph it reaches and every neighbour whose
  * shared border or contextual spacing changes with it; the projection updates their views, which
  * resolve again.
  *
  * Mount them in the editor profile (`RenderProfile.Editor`): there a multiple line spacing is
  * written against the font's line, hidden text is shown dotted, and the root is a column, so that
  * the space after one paragraph and before the next add up as in Word.
  */
object DocumentViews:

  /** The views of a profile, sharing its resolver. */
  def of(profile: DocumentProfile): ViewSupport = ViewSupport.semantic(profile.html)
