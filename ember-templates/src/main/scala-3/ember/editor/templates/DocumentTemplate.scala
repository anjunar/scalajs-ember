package ember.editor.templates

import ember.editor.core.*
import ember.editor.richtext.RichText

/** A template of the gallery (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL257): a document a new one
  * starts as, and whose styles another can take. A template is nothing but a document whose head is
  * copied (5.3.4); a new document from it is a copy of the whole.
  *
  * @param name
  *   the name the gallery shows: a key of the toolbar's text, or the words themselves
  * @param description
  *   what it is for, in the same way
  * @param document
  *   the template as a document of `schema`, its ids from `generator`; it is read when the template
  *   is used, so that an application can read a file only then
  */
final case class DocumentTemplate(
    id: String,
    name: String,
    description: String,
    document: (Schema, NodeIdGenerator) => Either[EditorError, Document]
)

object DocumentTemplate:

  /** A template of a document the application holds already, such as one it read from a `.dotx`
    * file; it is built again in the editor's schema when it is used.
    */
  def of(id: String, name: String, description: String, template: Document): DocumentTemplate =
    DocumentTemplate(
      id,
      name,
      description,
      (schema, _) =>
        if schema eq template.schema then Right(template)
        else
          Document
            .build(schema, template.rootId, template.nodes.toVector, template.headId)
            .left
            .map(violations => TemplateError.Invalid(violations.map(_.render)))
    )

/** Why a template could not be used. */
enum TemplateError extends EditorError:

  /** The template is no document of the editor's profile: what its schema says against it. */
  case Invalid(violations: Vector[String])

  /** The template has no head, so it has no styles to give. */
  case NoHead

  def message: String = this match
    case Invalid(violations) =>
      violations.mkString("The template is not a document of this editor: ", "; ", "")
    case NoHead => "The template has no styles."

/** Where the templates come from: the application's, for each editor (D-WL257). */
trait TemplateGallery:

  /** The templates offered for `session`'s editor, in the language of its toolbar. */
  def templates(session: EditorSession, language: String): Vector[DocumentTemplate]

object TemplateGallery:

  /** Ember's own templates ([[BuiltInTemplates]]), in the toolbar's language. */
  val builtIn: TemplateGallery = (_, language) => BuiltInTemplates.all(language)

  /** The same templates for every editor and every language. */
  def of(templates: DocumentTemplate*): TemplateGallery = (_, _) => templates.toVector

  /** Ember's templates, then the application's. */
  def withBuiltIn(own: TemplateGallery): TemplateGallery =
    (session, language) => builtIn.templates(session, language) ++ own.templates(session, language)

/** What "New from Template" does with the new document (D-WL259): an application with several
  * editors opens it in one of its own, as Word opens a new window; one with a single editor makes
  * it that editor's document.
  */
trait NewDocument:

  /** Opens `document`, made from a template of `session`'s gallery. */
  def open(session: EditorSession, document: Document): Either[EditorError, Unit]

object NewDocument:

  /** The new document becomes the editor's, as one step undo takes back, the caret at its start.
    */
  val replace: NewDocument = (session, document) =>
    session
      .update(TransactionMeta.labelled("new-from-template").withHistory(HistoryPolicy.Push)) { tx =>
        tx.restore(document, RichText.caretAtStart(document)): Unit
      }
      .map(_ => ())
