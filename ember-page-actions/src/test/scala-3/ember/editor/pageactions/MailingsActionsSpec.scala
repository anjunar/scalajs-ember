package ember.editor.pageactions

import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.field.*
import ember.editor.format.DefaultTemplate
import ember.editor.history.{History, HistoryCommands}
import ember.editor.richtext.*
import ember.editor.section.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The Mailings group (docs/WORD-LEVEL-PLAN.md, 5.13; WL10): recipients, merge fields, the preview
  * and Finish & Merge.
  */
final class MailingsActionsSpec extends AnyFunSuite:

  private val addition = ProfileAddition(
    "pages",
    generator => Vector(SectionExtension(generator), FieldExtension(generator))
  )

  private final class Fixture(text: ActionText = ActionText.German):
    private val root      = NodeId("root")
    private val head      = NodeId("head")
    private val generator = NodeIdGenerator.sequential("g")
    val history           = new History()
    private val resolved  = ExtensionResolver
      .resolve(new DocumentProfile(additions = Vector(addition)).extensions(generator) :+ history)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    private val template = DefaultTemplate.nodes
    private val document = Document
      .build(
        resolved.schema,
        root,
        Vector(
          RootNode(root, Vector(NodeId("p0"), NodeId("p1"))),
          ParagraphNode(NodeId("p0"), Vector(NodeId("p0-t"))),
          TextNode(NodeId("p0-t"), "Liebe "),
          ParagraphNode(NodeId("p1"), Vector(NodeId("p1-t"))),
          TextNode(NodeId("p1-t"), "Gruß")
        ) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session: EditorSession = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val mailings = new MailingsActions(session, text)

    def caret(run: String, offset: Int): Unit =
      session.update(
        _.select(RangeSelection.caret(Point.textBefore(NodeId(run), offset))): Unit
      ): Unit

    def item(id: String): ToolbarItem = mailings.group.items.find(_.id == id).get

    def state(id: String): CommandState = item(id) match
      case action: ToolbarAction => action.state()
      case dialog: ToolbarDialog => dialog.state()
      case other                 => fail(s"$id is no action")

    /** The first paragraph as the editor shows it. */
    def shown: String =
      val document = session.document
      document
        .childrenOf(NodeId("p0"))
        .flatMap(document.node)
        .map {
          case text: TextNode   => text.text
          case field: FieldNode => FieldValues.valueOf(document, field, FieldContext.flow)
          case _                => "?"
        }
        .mkString

    def undo(): Unit = session.dispatch(HistoryCommands.Undo, ()): Unit

  private val list = "Vorname;Name\nAda;Lovelace\nGrace;Hopper\nAlan;Turing"

  test("The group is Word's Mailings, labelled in German or English"):
    val f = Fixture()
    assert(f.mailings.group.label == "Sendungen")
    assert(
      f.mailings.group.items.map(_.id) == Vector(
        "select-recipients",
        "insert-merge-field",
        "preview-results",
        "go-to-record",
        "finish-merge",
        "end-mail-merge"
      )
    )
    val english = Fixture(ActionText.English)
    assert(english.mailings.group.label == "Mailings")
    assert(
      english.mailings.group.items.map(_.label).take(3) ==
        Vector("Select Recipients", "Insert Merge Field", "Preview Results")
    )

  test("Without recipients only Select Recipients is offered"):
    val f = Fixture()
    f.caret("p0-t", 6)
    assert(f.state("select-recipients").enabled)
    Vector("insert-merge-field", "preview-results", "finish-merge", "end-mail-merge").foreach(id =>
      assert(!f.state(id).enabled, id)
    )
    assert(f.mailings.mergeFieldForm.isLeft)
    assert(f.mailings.finish().isLeft)

  test("Select Recipients reads the list typed into it, and says which line it cannot read"):
    val f    = Fixture()
    val form = f.mailings.recipientsForm
    assert(form.sections.head.fields.head.isInstanceOf[FormField.Lines])
    assert(form.sections.head.fields.head.value == "Vorname;Nachname;Ort")
    assert(form.submit(Map("recipients" -> list)) == Right(()))
    val data = f.mailings.mailMerge.get.data
    assert(data.columns == Vector("Vorname", "Name"))
    assert(data.size == 3)
    // The dialog shows the recipients there are.
    assert(
      f.mailings.recipientsForm.sections.head.fields.head.value ==
        "Vorname,Name\nAda,Lovelace\nGrace,Hopper\nAlan,Turing"
    )
    val wrong = f.mailings.recipientsForm.submit(
      Map("recipients" -> "Name;Ort\nAda;London\nGrace;New York;USA")
    )
    assert(wrong.left.map(_.message).swap.exists(_.startsWith("Zeile 3:")))
    assert(f.mailings.mailMerge.get.data.size == 3)

  test("Insert Merge Field offers the columns and puts the field at the caret"):
    val f = Fixture()
    f.mailings.selectRecipients(list)
    f.caret("p0-t", 6)
    assert(f.state("insert-merge-field").enabled)
    val form = f.mailings.mergeFieldForm.toOption.get
    assert(form.sections.head.fields.head match
      case FormField.Choice(_, _, options, value) =>
        options.map(_.value) == Vector("Vorname", "Name") && value == "Vorname"
      case _ => false)
    assert(form.submit(Map("merge-field" -> "Name")) == Right(()))
    assert(f.shown == "Liebe «Name»")

  test("Preview Results shows a record, the record buttons go through them"):
    val f = Fixture()
    f.mailings.selectRecipients(list)
    f.caret("p0-t", 6)
    f.mailings.insertMergeField("Vorname")
    assert(f.state("preview-results") == CommandState(true, Some("false")))
    assert(f.mailings.togglePreview() == Right(()))
    assert(f.state("preview-results").pressed.contains("true"))
    assert(f.shown == "Liebe Ada")
    assert(f.mailings.stepTo(RecordStep.Previous).isEmpty)
    assert(f.mailings.goTo(RecordStep.Next) == Right(()))
    assert(f.shown == "Liebe Grace")
    assert(f.mailings.goTo(RecordStep.Last) == Right(()))
    assert(f.shown == "Liebe Alan")
    assert(f.mailings.goTo(RecordStep.Next).isLeft)
    assert(f.mailings.goTo(RecordStep.First) == Right(()))
    assert(f.mailings.previewed.contains(0))
    assert(f.mailings.togglePreview() == Right(()))
    assert(f.shown == "Liebe «Vorname»")
    // Looking at records is no step of the history: undo takes back the field.
    f.mailings.togglePreview()
    f.undo()
    assert(f.shown == "Liebe ")

  test("Finish & Merge makes every letter, on pages of its own, and undo takes it back"):
    val f = Fixture()
    f.mailings.selectRecipients(list)
    f.caret("p0-t", 6)
    f.mailings.insertMergeField("Vorname")
    assert(f.mailings.finish() == Right(()))
    val document = f.session.document
    assert(MailMergeNode.of(document).isEmpty)
    assert(Sections.of(document).length == 3)
    val texts = document.childrenOf(document.rootId).flatMap(document.node).collect {
      case paragraph: ParagraphNode => FieldValues.textOf(document, paragraph.id)
    }
    assert(texts == Vector("Liebe Ada", "Gruß", "Liebe Grace", "Gruß", "Liebe Alan", "Gruß"))
    f.undo()
    assert(f.mailings.mailMerge.exists(_.data.size == 3))
    assert(f.shown == "Liebe «Vorname»")

  test("Normal Document ends the mail merge"):
    val f = Fixture()
    f.mailings.selectRecipients(list)
    assert(f.state("end-mail-merge").enabled)
    assert(f.mailings.endMailMerge() == Right(()))
    assert(f.mailings.mailMerge.isEmpty)
    assert(!f.state("end-mail-merge").enabled)
