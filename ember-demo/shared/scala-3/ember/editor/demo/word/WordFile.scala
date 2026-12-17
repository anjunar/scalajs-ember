package ember.editor.demo.word

import ember.editor.actions.{EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.docx.{DocxError, DocxExport, DocxFormat, DocxImport, DocxMediaStore}
import ember.editor.icons.EmberIcons
import ember.editor.image.MediaUrlPolicy
import ember.editor.json.DocumentJson
import ember.editor.ribbon.*
import ember.editor.toolbar.*

import scala.concurrent.{ExecutionContext, Future}

/** The File tab of both demos' Word editor (docs/RIBBON-PLAN.md, 6.5): opening, saving and printing
  * belong to the application, so this is a tab an application adds to the ribbon, with two commands
  * of its own and the editor's own Print. Each demo says where a file comes from and goes to.
  */
object WordFile:

  /** The demos' profile over files: what a DOCX file holds and Ember does not edit stays in the
    * document and is written back.
    */
  def profile(media: MediaUrlPolicy): DocumentProfile =
    val base = WordSample.editorProfileWith(media)
    new DocumentProfile(
      media = media,
      additions = base.additions :+ DocxFormat.addition(media = media)
    )

  /** A DOCX file as Ember JSON of `profile` (the demos' profile with the pages), or why not. Its
    * pictures go into `store`.
    */
  def read(bytes: Array[Byte], profile: DocumentProfile, store: DocxMediaStore)(using
      ExecutionContext
  ): Future[Either[String, String]] =
    val generator = NodeIdGenerator.random("f")
    ExtensionResolver.resolve(profile.extensions(generator)) match
      case Left(errors)    => Future.successful(Left(errors.map(_.render).mkString("; ")))
      case Right(resolved) =>
        DocxImport.read(bytes, resolved.schema, store, generator).map {
          case Left(error)     => Left(said(error))
          case Right(imported) =>
            DocumentJson
              .encodeToString(imported.document, profile.json)
              .left
              .map(_.map(_.message).mkString("; "))
        }

  /** A document as a DOCX file, or why not. */
  def write(document: DocumentRead, store: DocxMediaStore)(using
      ExecutionContext
  ): Future[Either[String, Array[Byte]]] =
    DocxExport.write(document, store).map(_.map(_.bytes).left.map(said))

  private def said(error: DocxError): String = s"Keine lesbare DOCX-Datei (${error.kind})."

  /** The tab, first in the ribbon: "Öffnen", "Speichern" and the editor's "Drucken". */
  def addition(open: () => Unit, save: () => Unit): EditorAddition & RibbonAddition =
    new EditorAddition with RibbonAddition:

      override def ribbonItems(parts: EditorParts): Vector[ToolbarItem] =
        def item(id: String, label: String, run: () => Unit) =
          ToolbarAction(
            id,
            label,
            () => CommandState(true),
            () =>
              run()
              Right(())
          )
        Vector(
          item("open-docx", "DOCX öffnen", open),
          item("save-docx", "Als DOCX speichern", save)
        )

      override def ribbonTexts(language: String): Map[String, String] = Map(
        "tip.open-docx" -> "Öffnet ein Word-Dokument vom eigenen Rechner. Nichts wird hochgeladen.",
        "tip.save-docx" -> "Schreibt das Dokument als Word-Datei: Formatvorlagen, Tabellen, Fußnoten, Kommentare und Änderungen."
      )

      def ribbon(parts: EditorParts): RibbonFragment =
        def large(id: String) = Column.Tall(new Control.Button(id, ControlSize.Large))
        new RibbonFragment()
          .withTabs(
            new RibbonTab(
              "file",
              "Datei",
              Vector(
                new RibbonGroup(
                  "document",
                  "Dokument",
                  Vector(GroupLayout.of(large("open-docx"), large("save-docx"))),
                  icon = Some("description")
                ),
                new RibbonGroup(
                  "output",
                  "Ausgabe",
                  Vector(GroupLayout.of(large("print"))),
                  icon = Some("print")
                )
              )
            ) -> Place.First
          )
          .withIcons(Map("open-docx" -> "demo-open", "save-docx" -> "demo-save"))

  /** The ribbon's drawings, and two of the demo's own: an application draws what the set lacks. */
  val icons: IconSet = EmberIcons.orElse(new IconSet:
    def shape(name: String): Option[IconShape] = name match
      case "demo-open" =>
        Some(
          IconShape(
            "M80-160v-640h300l80 80h380v120h-60v-60H435l-80-80H140v480l88-320h692l-108 420H80Z" +
              "m121-60h565l72-300H275l-74 300Z",
            0,
            -960,
            960
          )
        )
      case "demo-save" =>
        Some(
          IconShape(
            "M480-320 290-510l42-42 118 118v-406h60v406l118-118 42 42-190 190Z" +
              "M160-160v-200h60v140h520v-140h60v200H160Z",
            0,
            -960,
            960
          )
        )
      case _ => None)
