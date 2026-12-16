package ember.editor.document

import ember.editor.core.*
import ember.editor.html.HtmlSupport
import ember.editor.json.JsonSupport

/** What a module adds to the Word profile without the profile depending on it
  * (docs/WORD-LEVEL-PLAN.md, 5.12 and D-WL77): its extensions, the JSON of its nodes, marks and
  * properties, and their HTML.
  *
  * The pages come this way. `ember-section` is no dependency of this module or of the controls, so
  * that the mail profile, which has no sections, pays nothing for them; an application that wants
  * pages hands the page module's addition to [[DocumentProfile]] and its view to the control.
  *
  * @param name
  *   what the addition is, for messages
  */
final case class ProfileAddition(
    name: String,
    extensions: NodeIdGenerator => Vector[Extension],
    json: JsonSupport = JsonSupport.of(),
    html: HtmlSupport = HtmlSupport.of()
)
