package ember.editor.docx

import ember.editor.core.*
import ember.editor.field.FieldContext

import scala.concurrent.{ExecutionContext, Future}

/** Word's templates, `.dotx` files, in DOCX (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL261). The
  * import reads a template as it reads a document and keeps the type of its main part, so that the
  * export writes a template back as one. A document made from a template is a document:
  * [[asDocument]] makes it one before it is written. [[write]] writes any document as a template.
  */
object DocxTemplates:

  private def mainPart(document: DocumentRead): Option[PreservedPartNode] =
    PreservedPartNode
      .all(document)
      .find(part => part.merged && Wml.mainTypes(part.contentType))

  /** Whether `document` was read from a template, so that the export writes it as one. */
  def isTemplate(document: DocumentRead): Boolean =
    mainPart(document).exists(_.contentType == Wml.TemplateType)

  /** The document a template starts, as Word makes one from a `.dotx` file: the same, its main part
    * a document's, so that the export writes a `.docx` file. A document that is no template is
    * returned as it is.
    */
  def asDocument(document: Document): Document =
    mainPart(document).filter(_.contentType == Wml.TemplateType) match
      case None       => document
      case Some(main) =>
        val made = main.copy(contentType = Wml.MainType)
        Document.unsafe(
          document.schema,
          document.rootId,
          document.nodes.toVector.map(node => if node.id == main.id then made else node),
          document.headId
        )

  /** Writes `document` as a template, a `.dotx` file; with the layout's `fields` as
    * [[DocxExport.write]] takes them.
    */
  def write(
      document: DocumentRead,
      media: DocxMediaStore,
      fields: FieldContext = FieldContext.flow,
      limits: DocxLimits = DocxLimits.default
  )(using ExecutionContext): Future[Either[DocxError, DocxExported]] =
    DocxExport.writeTemplate(document, media, fields, limits)
