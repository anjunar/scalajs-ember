package ember.editor.templates

import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.docx.*
import ember.editor.field.{FieldExtension, FieldHtml, FieldJsonCodecs}
import ember.editor.format.*
import ember.editor.history.{History, HistoryCommands}
import ember.editor.note.{NoteExtension, NoteHtml, NoteJsonCodecs}
import ember.editor.odt.{OdtExport, OdtImport}
import ember.editor.richtext.*
import ember.editor.section.{SectionExtension, SectionHtml, SectionJsonCodecs}
import ember.editor.toolbar.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** The template gallery (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL257 to D-WL261): Ember's
  * templates in both languages and both profiles, a document given a template's styles, the
  * Templates group with its steps of the history, and the templates in DOCX and ODT.
  */
final class TemplatesSpec extends AsyncFlatSpec with Matchers with LoneElement:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  private def schemaOf(profile: DocumentProfile, history: Boolean = false): ResolvedExtensions =
    val generator = NodeIdGenerator.sequential("g")
    ExtensionResolver
      .resolve(profile.extensions(generator) ++ Option.when(history)(new History()))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)

  /** The Word profile without pages, and with them and DOCX as the ODT tests have it. */
  private val plain = schemaOf(new DocumentProfile()).schema
  private val paged = schemaOf(
    new DocumentProfile(additions =
      Vector(
        DocxFormat.addition(),
        ProfileAddition(
          "pages",
          generator =>
            Vector(
              SectionExtension(generator),
              NoteExtension(generator),
              FieldExtension(generator)
            ),
          SectionJsonCodecs.json ++ NoteJsonCodecs.json ++ FieldJsonCodecs.json,
          SectionHtml.html ++ NoteHtml.html ++ FieldHtml.html
        )
      )
    )
  ).schema

  private def build(template: DocumentTemplate, schema: Schema = plain): Document =
    template.document(schema, NodeIdGenerator.sequential("t")).fold(e => fail(e.render), identity)

  private def texts(document: DocumentRead): Vector[String] =
    document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .collect { case block: (ParagraphNode | HeadingNode) =>
        block.children.flatMap(document.node).collect { case run: TextNode => run.text }.mkString
      }
      .toVector

  private def styleOf(document: DocumentRead, id: String): StyleNode =
    StyleSheet.of(document).style(StyleId(id)).getOrElse(fail(s"no style $id"))

  private def open(document: Document => Document = identity): EditorSession =
    val resolved = schemaOf(new DocumentProfile(), history = true)
    val made     = new DocumentProfile()
      .emptyDocument(resolved.schema, NodeIdGenerator.sequential("e"))
      .fold(errors => fail(errors.toString), identity)
    val session = EditorSession
      .create(document(made), resolved, resolved.sessionConfig(errorSink = e => fail(e.render)))
      .fold(error => fail(error.toString), identity)
    session.update(_.setSelection(RichText.caretAtStart(session.document)): Unit)
    session.dispatch(RichText.InsertText, "Mein Text").fold(e => fail(e.render), identity)
    session

  private def templates(language: String) = BuiltInTemplates.all(language)

  private def named(language: String, id: String) = templates(language).find(_.id == id).get

  "Ember's templates" should "be documents of the Word profile, with pages and without, in both languages" in {
    for
      language <- Vector("en", "de")
      template <- templates(language)
      schema   <- Vector(plain, paged)
    do
      val document = build(template, schema)
      document.headId shouldBe defined
      StyleSheet.of(document).contains(DefaultTemplate.Normal) shouldBe true
      texts(document) should not be empty
    templates("de").map(_.name) shouldBe Vector("Leeres Dokument", "Brief", "Bericht", "Protokoll")
    templates("en").map(_.id) shouldBe
      Vector(
        BuiltInTemplates.Blank,
        BuiltInTemplates.Letter,
        BuiltInTemplates.Report,
        BuiltInTemplates.Minutes
      )
    texts(build(named("de", BuiltInTemplates.Letter))) should contain("[Betreff]")
    texts(build(named("en", BuiltInTemplates.Report))) should contain("[Report title]")
    // The document defaults speak the template's language.
    StyleSheet
      .of(build(named("de", BuiltInTemplates.Blank)))
      .defaults
      .marks
      .get(Language.markId) shouldBe
      LanguageTag.parse("de-DE").map(Language(_))
  }

  "A template's styles" should "replace the document's of the same id, add the others and keep the document's own" in {
    val hint     = StyleNode.of(StyleId("Hinweis"), StyleKind.Paragraph, name = "Hinweis")
    val original = build(named("en", BuiltInTemplates.Blank))
    val withHint = Templates
      .applyStyles(original, build(named("en", BuiltInTemplates.Blank)))
      .map(_.document)
      .fold(e => fail(e.render), identity)
    val own = Document
      .build(
        withHint.schema,
        withHint.rootId,
        withHint.nodes.toVector.map {
          case sheet: StyleSheetNode => sheet.copy(children = sheet.children :+ hint.id)
          case other                 => other
        } :+ hint,
        withHint.headId
      )
      .fold(e => fail(e.toString), identity)
    val report  = build(named("en", BuiltInTemplates.Report))
    val applied = Templates.applyStyles(own, report).fold(e => fail(e.render), identity)
    val result  = applied.document
    styleOf(result, "Title") shouldBe styleOf(report, "Title")
    styleOf(result, "Heading1") shouldBe styleOf(report, "Heading1")
    styleOf(result, "Hinweis") shouldBe hint
    StyleSheet.of(result).defaults shouldBe StyleSheet.of(report).defaults
    // The body is as it was.
    texts(result) shouldBe texts(own)
    result.subtreeOf(result.rootId).toVector shouldBe own.subtreeOf(own.rootId).toVector
    applied.changed should contain(StyleSheetNode.fixedId)
    applied.changed should contain(StyleNode.nodeIdOf(StyleId("Title")))
    applied.changed should not contain StyleNode.nodeIdOf(StyleId("Quote"))
    Templates.hasStylesOf(result, report) shouldBe true
    Templates.hasStylesOf(own, report) shouldBe false
    // Again: nothing but the sheet changes.
    Templates.applyStyles(result, report).map(_.changed) shouldBe Right(Set(StyleSheetNode.fixedId))
  }

  it should "bring the numbering definitions its styles name that the document lacks" in {
    val numbered = StyleNode.of(
      StyleId("Heading1"),
      StyleKind.Paragraph,
      name = "Heading 1",
      basedOn = Some(DefaultTemplate.Normal),
      format =
        StyleFormat(FormatSet.of(Numbering.Numbered(DefaultTemplate.Headings, 0), OutlineLevel(1)))
    )
    val template     = build(named("en", BuiltInTemplates.Blank))
    val withNumbered = Document
      .build(
        template.schema,
        template.rootId,
        template.nodes.toVector.map {
          case style: StyleNode if style.styleId == numbered.styleId => numbered
          case other                                                 => other
        },
        template.headId
      )
      .fold(e => fail(e.toString), identity)
    // A document whose head has the styles and no numbering at all.
    val bare = Document
      .build(
        template.schema,
        template.rootId,
        template.nodes.toVector
          .filter {
            case _: (NumberingSheetNode | NumberingDefinitionNode) => false
            case _                                                 => true
          }
          .map {
            case head: HeadNode =>
              head.copy(children = head.children.filterNot(_ == NumberingSheetNode.fixedId))
            case other => other
          },
        template.headId
      )
      .fold(e => fail(e.toString), identity)
    val applied = Templates.applyStyles(bare, withNumbered).fold(e => fail(e.render), identity)
    val catalog = NumberingCatalog.of(applied.document)
    catalog.definition(DefaultTemplate.Headings) shouldBe defined
    catalog.definition(DefaultTemplate.Bullets) shouldBe None
    applied.changed should contain(NumberingSheetNode.fixedId)
  }

  "The Templates group" should "make a new document from a template, as one step undo takes back" in {
    val session = open()
    val actions =
      new TemplateActions(session, TemplateGallery.builtIn, NewDocument.replace, ActionText.German)
    actions.group.label shouldBe "Vorlagen"
    val dialog = actions.group.items.collect { case dialog: ToolbarDialog => dialog }.loneElement
    dialog.label shouldBe "Neu aus Vorlage"
    val form = dialog.form().fold(e => fail(e.message), identity)
    form.fields.collect { case choice: FormField.Choice =>
      choice.options.map(_.value)
    }.loneElement shouldBe
      templates("de").map(_.id)
    form.submit(Map("template" -> BuiltInTemplates.Letter)) shouldBe Right(())
    texts(session.document) should contain("[Betreff]")
    styleOf(session.document, "Subject").displayName shouldBe "Betreff"
    session.dispatch(HistoryCommands.Undo, ()).fold(e => fail(e.render), identity)
    texts(session.document) shouldBe Vector("Mein Text")
    actions.newFromTemplate("nothing").isLeft shouldBe true
  }

  it should "show each template's styles in its heading's look and give the document the one chosen" in {
    val session = open()
    val actions =
      new TemplateActions(session, TemplateGallery.builtIn, NewDocument.replace, ActionText.English)
    val gallery = actions.group.items
      .collect { case gallery: ToolbarGallery[?] => gallery }
      .loneElement
      .asInstanceOf[ToolbarGallery[String]]
    gallery.label shouldBe "Styles from Template"
    val entries = gallery.entries()
    entries.map(_.label) shouldBe Vector("Blank document", "Letter", "Report", "Meeting minutes")
    entries.find(_.value == BuiltInTemplates.Report).get.preview.color shouldBe Some(0x17666b)
    entries.find(_.value == BuiltInTemplates.Letter).get.preview.family shouldBe Some("Cambria")
    // The empty document of the profile has the default template's styles: the blank one's.
    gallery.state() shouldBe ValueState(true, Some(BuiltInTemplates.Blank))
    gallery.choose(BuiltInTemplates.Minutes) shouldBe Right(())
    gallery.state().current shouldBe Some(BuiltInTemplates.Minutes)
    texts(session.document) shouldBe Vector("Mein Text")
    styleOf(session.document, "Heading1").format.block.get(Shading) shouldBe Some(
      Shading(Color.rgb(0x404040))
    )
    session.dispatch(HistoryCommands.Undo, ()).fold(e => fail(e.render), identity)
    gallery.state().current shouldBe Some(BuiltInTemplates.Blank)
    // Not while the editor takes no commands.
    new TemplateActions(
      session,
      TemplateGallery.builtIn,
      NewDocument.replace,
      ActionText.English,
      () => false
    )
      .applyStyles(BuiltInTemplates.Report)
      .isLeft shouldBe true
  }

  it should "offer the application's templates after Ember's, a document it read among them" in {
    val session = open()
    val own     = DocumentTemplate.of(
      "own",
      "Hausvorlage",
      "",
      build(named("de", BuiltInTemplates.Report), paged)
    )
    val actions = new TemplateActions(
      session,
      TemplateGallery.withBuiltIn(TemplateGallery.of(own)),
      NewDocument.replace,
      ActionText.German
    )
    actions.templates.map(_.id).last shouldBe "own"
    actions.newFromTemplate("own") shouldBe Right(())
    texts(session.document) should contain("[Titel des Berichts]")
  }

  "Ember's templates in DOCX and ODT" should "be written and read back with their text and styles" in {
    val written = templates("de").map { template =>
      val document = build(template, paged)
      for
        docx <- DocxExport
          .write(document, DocxMediaStore.inMemory())
          .map(_.fold(e => fail(e.kind), identity))
        back <- DocxImport
          .read(docx.bytes, paged, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("d"))
          .map(_.fold(e => fail(e.kind), identity))
        dotx <- DocxTemplates
          .write(document, DocxMediaStore.inMemory())
          .map(_.fold(e => fail(e.kind), identity))
        asDotx <- DocxImport
          .read(dotx.bytes, paged, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("d"))
          .map(_.fold(e => fail(e.kind), identity))
        odt <- OdtExport
          .write(document, DocxMediaStore.inMemory())
          .map(_.fold(e => fail(e.kind), identity))
        fromOdt <- OdtImport
          .read(odt.bytes, paged, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("o"))
          .map(_.fold(e => fail(e.kind), identity))
      yield (
        template.id,
        document,
        docx.losses,
        back.document,
        asDotx.document,
        odt.losses,
        fromOdt.document
      )
    }
    Future.sequence(written).map { results =>
      for (id, document, docxLosses, back, asDotx, odtLosses, fromOdt) <- results do
        withClue(s"$id: ") {
          docxLosses shouldBe empty
          // ODT has no table styles: their effect is written on the cells (D-WL256).
          odtLosses.map(_.what).distinct should (be(empty) or be(
            Vector("a table style, written on its cells and their text")
          ))
          texts(back) shouldBe texts(document)
          texts(fromOdt) shouldBe texts(document)
          styleOf(back, "Heading1").format.marks shouldBe styleOf(document, "Heading1").format.marks
          DocxTemplates.isTemplate(back) shouldBe false
          DocxTemplates.isTemplate(asDotx) shouldBe true
          DocxTemplates.isTemplate(DocxTemplates.asDocument(asDotx)) shouldBe false
        }
      succeed
    }
  }
