package ember.editor.templates

import ember.editor.actions.{ActionText, DocumentRibbon, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.format.*
import ember.editor.ribbon.*
import ember.editor.toolbar.*

/** The template gallery as an editor addition (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL259): the
  * Templates group with New from Template, which makes a new document from a template, and the
  * gallery of the templates' styles, which gives the editor's document the styles of the one
  * chosen, as one step undo takes back. The document's profile is the Word profile, with pages or
  * without.
  *
  * @param gallery
  *   the templates; Ember's own by default
  * @param opened
  *   what New from Template does with the new document: by default it becomes the editor's
  */
final class TemplateAddition(
    gallery: TemplateGallery = TemplateGallery.builtIn,
    opened: NewDocument = NewDocument.replace
) extends EditorAddition
    with RibbonAddition:

  override def ribbonTexts(language: String): Map[String, String] = TemplateLabels.ribbon(language)

  /** Where the group goes in a ribbon: the File tab, as Word has its templates under File, New
    * (docs/RIBBON-PLAN.md, 6.3), first among its groups. The templates' styles open as a gallery.
    */
  def ribbon(parts: EditorParts): RibbonFragment =
    DocumentRibbon
      .onFileTab(
        parts,
        new RibbonGroup(
          "templates",
          parts.text("templates"),
          Vector(
            GroupLayout.of(
              Column.Tall(new Control.Button("new-from-template", ControlSize.Large)),
              Column.Tall(new Control.GalleryButton("template-styles", ControlSize.Large))
            )
          ),
          icon = Some("description")
        ),
        Place.First
      )
      .withIcons(Map("new-from-template" -> "description", "template-styles" -> "style"))

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new TemplateActions(session, gallery, opened, text, available).group)

/** The Templates group over one session. */
final class TemplateActions(
    session: EditorSession,
    gallery: TemplateGallery,
    opened: NewDocument,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text = TemplateLabels.over(base)

  /** The templates, asked once, as the toolbar is made. */
  val templates: Vector[DocumentTemplate] = gallery.templates(session, base.language)

  // Each template built once for the editor's schema: the gallery's previews and its state read
  // them on every refresh of the toolbar.
  private val built = scala.collection.mutable.Map.empty[String, Either[EditorError, Document]]

  private def documentOf(template: DocumentTemplate): Either[EditorError, Document] =
    built.getOrElseUpdate(
      template.id,
      template.document(session.document.schema, NodeIdGenerator.random("tpl"))
    )

  private def find(id: String): Either[EditorError, DocumentTemplate] =
    templates.find(_.id == id).toRight(ToolbarFailure(text("templates")))

  /** Makes a new document from the template of this id and hands it to the application. */
  def newFromTemplate(id: String): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      for
        template <- find(id)
        // Built afresh: the new document is not the gallery's copy, which stays as it was.
        document <- template.document(session.document.schema, NodeIdGenerator.random("tpl"))
        _        <- opened.open(session, document)
      yield ()

  /** Gives the editor's document the styles of the template of this id. */
  def applyStyles(id: String): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      for
        template <- find(id)
        source   <- documentOf(template)
        applied  <- Templates.applyStyles(session.document, source)
        _        <- session.update(
          TransactionMeta.labelled("template-styles").withHistory(HistoryPolicy.Push)
        ) { tx =>
          tx.restore(applied.document, session.selection, Some(applied.changed)): Unit
        }
      yield ()

  /** The template whose styles the editor's document has, if any. */
  def current: Option[String] =
    val document = session.document
    templates
      .find(template => documentOf(template).exists(Templates.hasStylesOf(document, _)))
      .map(_.id)

  // The entries, made once: a template's styles do not change while the editor runs.
  private lazy val entries: Vector[GalleryEntry[String]] =
    templates.flatMap(template =>
      documentOf(template).toOption.map(document =>
        GalleryEntry(template.id, text(template.name), TemplateActions.preview(document))
      )
    )

  /** Word's New dialog as a form: the template, which the new document is made from. */
  def newForm: DialogForm =
    val options =
      templates.map(template =>
        FormOption(template.id, s"${text(template.name)}: ${text(template.description)}")
      )
    DialogForm(
      text("new-from-template"),
      Vector(
        FormSection(
          text("templates"),
          Vector(
            FormField.Choice(
              "template",
              text("template"),
              options,
              templates.headOption.fold("")(_.id)
            )
          )
        )
      ),
      values => newFromTemplate(values.getOrElse("template", "")),
      apply = text("create"),
      cancel = text("cancel")
    )

  /** The group: New from Template and the gallery of the templates' styles. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("templates"),
      Vector(
        ToolbarDialog(
          "new-from-template",
          text("new-from-template"),
          () => CommandState(available() && templates.nonEmpty),
          () => Right(newForm)
        ),
        ToolbarGallery[String](
          "template-styles",
          text("template-styles"),
          () => entries,
          () => ValueState(available() && templates.nonEmpty, current),
          applyStyles
        )
      )
    )

object TemplateActions:

  /** How the gallery shows a template: its first heading's font, size, colour and weight. */
  def preview(template: DocumentRead): Preview =
    val run = FormatContext
      .of(template)
      .resolver
      .run(
        ParagraphInput(FormatSet.of(ParagraphStyle(DefaultTemplate.heading(1)))),
        RunInput()
      )
    Preview(
      family = run.font.map(_.name),
      size = run.size.map(size => size.toEmu.toDouble / Length.PerPixel),
      color = run.color match
        case Color.Rgb(rgb, _) => Some(rgb)
        case _                 => None
      ,
      bold = run.bold,
      italic = run.italic
    )

/** The labels of the Templates group, in English and German. They go under an editor's
  * [[ActionText]], whose own entries win.
  */
object TemplateLabels:

  private val entries: Vector[(String, String, String)] = Vector(
    ("templates", "Templates", "Vorlagen"),
    ("new-from-template", "New from Template", "Neu aus Vorlage"),
    ("template", "Template", "Vorlage"),
    ("template-styles", "Styles from Template", "Formate aus Vorlage"),
    ("create", "Create", "Erstellen")
  )

  /** The labels in English. */
  val English: Map[String, String] = entries.map((key, english, _) => key -> english).toMap

  /** The labels in German. */
  val German: Map[String, String] = entries.map((key, _, german) => key -> german).toMap

  // The ribbon's lines of help for the two items.
  private val tips: Vector[(String, String, String)] = Vector(
    (
      "tip.new-from-template",
      "Makes a new document from a template.",
      "Erstellt ein neues Dokument aus einer Vorlage."
    ),
    (
      "tip.template-styles",
      "Gives this document the styles of a template.",
      "Gibt diesem Dokument die Formatvorlagen einer Vorlage."
    )
  )

  /** The words a ribbon needs for the group, with the labels. */
  def ribbon(language: String): Map[String, String] =
    val german = language == "de"
    (if german then German else English) ++
      tips.map((key, english, other) => key -> (if german then other else english))

  /** `text` with the labels of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)
