package ember.editor.actions

import ember.editor.core.EditorSession
import ember.editor.image.MediaUrlPolicy
import ember.editor.link.LinkUrlPolicy
import ember.editor.ribbon.RibbonFragment
import ember.editor.toolbar.ToolbarItem

/** What a ribbon's items and contexts are built from (docs/RIBBON-PLAN.md, 5.4): the editor's
  * session, its actions, its words, and the shell around the document. A final class, so that it
  * can gain members in 3.x (D-RB4).
  *
  * @param available
  *   whether the editor takes commands now: not while read-only or while an input method composes
  * @param links
  *   the link targets the profile accepts
  * @param media
  *   the pictures' addresses the profile accepts
  * @param pictures
  *   where a picture file goes the user chose; without one a file's own address is used, if `media`
  *   accepts it
  */
final class EditorParts(
    val session: EditorSession,
    val actions: DocumentActions,
    val text: ActionText,
    val available: () => Boolean,
    val shell: EditorShell,
    val links: LinkUrlPolicy = LinkUrlPolicy.default,
    val media: MediaUrlPolicy = MediaUrlPolicy.default,
    val pictures: Option[PictureStore] = None
):

  def withText(text: ActionText): EditorParts =
    new EditorParts(session, actions, text, available, shell, links, media, pictures)

  def withPictures(pictures: Option[PictureStore]): EditorParts =
    new EditorParts(session, actions, text, available, shell, links, media, pictures)

/** What a module adds to a ribbon (docs/RIBBON-PLAN.md, 5.4; D-RB3): its items beyond its toolbar
  * groups, and where all of them go. Mixed into an [[EditorAddition]], which the ribbon then finds
  * among the editor's additions by its type, or given on its own as the ribbon's base.
  */
trait RibbonAddition:

  /** Items the module has for a ribbon and not for a toolbar. */
  def ribbonItems(parts: EditorParts): Vector[ToolbarItem] = Vector.empty

  /** Words the module brings for its items: labels, and by the form of their key help lines
    * (`tip.<id>`), key tips (`keytip.<tab>.<id>`) and labels with a soft hyphen (`hyphen.<label>`).
    * They go under the editor's text, whose own entries win.
    */
  def ribbonTexts(language: String): Map[String, String] = Map.empty

  /** Where the module's items go, labelled in the language of the parts' text. */
  def ribbon(parts: EditorParts): RibbonFragment
