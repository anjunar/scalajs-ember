package ember.editor.pageactions

import ember.editor.actions.ActionText
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.field.*
import ember.editor.format.DefaultTemplate
import ember.editor.history.{History, HistoryCommands}
import ember.editor.note.{NoteExtension, NoteIndex, NoteKind, NoteNode}
import ember.editor.richtext.*
import ember.editor.section.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The Header & Footer groups and the References group (docs/WORD-LEVEL-PLAN.md, 5.7.6 and 5.12;
  * WL6).
  */
final class StoryActionsSpec extends AnyFunSuite:

  private val addition = ProfileAddition(
    "pages",
    generator =>
      Vector(SectionExtension(generator), NoteExtension(generator), FieldExtension(generator))
  )

  private final class Fixture(text: ActionText = ActionText.German):
    private val root      = NodeId("root")
    private val head      = NodeId("head")
    private val generator = NodeIdGenerator.sequential("g")
    val history           = new History()
    private val resolved  = ExtensionResolver
      .resolve(new DocumentProfile(additions = Vector(addition)).extensions(generator) :+ history)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    private val blocks = Vector("h0", "p1", "p2", "p3")
    private val nodes  = blocks.zipWithIndex.flatMap((name, index) =>
      Vector(
        if index == 0 then HeadingNode(NodeId(name), Vector(NodeId(s"$name-t")), HeadingLevel.H1)
        else ParagraphNode(NodeId(name), Vector(NodeId(s"$name-t"))),
        TextNode(NodeId(s"$name-t"), if index == 0 then "Einleitung" else s"Absatz $index")
      )
    )
    private val template = DefaultTemplate.nodes
    private val document = Document
      .build(
        resolved.schema,
        root,
        (RootNode(root, blocks.map(NodeId(_))) +: nodes) ++
          (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
        Some(head)
      )
      .fold(violations => fail(violations.map(_.render).mkString("; ")), identity)
    val session: EditorSession = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val headers    = new HeaderFooterActions(session, text)
    val references = new ReferenceActions(session, text)

    def caret(run: String, offset: Int): Unit =
      session.update(
        _.select(RangeSelection.caret(Point.textBefore(NodeId(run), offset))): Unit
      ): Unit

    def focus: Point = session.selection.collect { case range: RangeSelection => range.focus }.get

    def storyOfCaret: NodeId = Flow.storyOfPoint(session.document, focus)

    def typed(value: String): Unit =
      assert(session.dispatch(RichText.InsertText, value).isRight)

    def stories: Vector[HeaderFooterNode] =
      session.document.nodes.collect { case story: HeaderFooterNode => story }.toVector

    def fields(in: NodeId): Vector[FieldKind] =
      def visit(id: NodeId): Vector[FieldKind] = session.document.node(id) match
        case Some(field: FieldNode)     => Vector(field.field)
        case Some(element: ElementNode) => element.children.flatMap(visit)
        case _                          => Vector.empty
      visit(in)

    def textOf(id: NodeId): String = FieldValues.textOf(session.document, id)

    def state(group: ToolbarGroup, id: String): CommandState =
      group.items.collectFirst {
        case action: ToolbarAction if action.id == id => action.state()
      }.get

    def undo(): Unit = session.dispatch(HistoryCommands.Undo, ()): Unit

  test("The groups are Word's, labelled in German or English"):
    val f = Fixture()
    assert(f.headers.group.label == "Kopf- und Fußzeile")
    assert(
      f.headers.group.items.map(_.id) == Vector("header", "footer", "page-number", "date-time")
    )
    assert(
      f.headers.tools.items.map(_.id) == Vector(
        "different-first-page",
        "odd-even",
        "link-to-previous",
        "remove-header-footer",
        "close-header-footer"
      )
    )
    assert(f.references.group.label == "Referenzen")
    assert(
      f.references.group.items.map(_.id) == Vector(
        "table-of-contents",
        "insert-footnote",
        "insert-endnote",
        "go-to-note",
        "convert-note",
        "insert-caption",
        "cross-reference"
      )
    )
    val english = Fixture(ActionText.English)
    assert(
      english.headers.group.items.map(_.label).take(3) == Vector("Header", "Footer", "Page Number")
    )
    assert(english.references.group.label == "References")
    assert(
      HeaderFooterActions.groups(f.session, ActionText.German, () => true).map(_.label) ==
        Vector("Kopf- und Fußzeile", "Kopf- und Fußzeilentools")
    )

  test("Header puts the caret into a new header, Close puts it back into the body"):
    val f = Fixture()
    f.caret("p2-t", 3)
    assert(!f.state(f.headers.tools, "close-header-footer").enabled)
    assert(f.headers.edit(HeaderFooterRole.Header) == Right(()))
    val story = f.headers.story.get
    assert(story.role == HeaderFooterRole.Header && story.variant == HeaderFooterVariant.Default)
    assert(f.storyOfCaret == story.id)
    f.typed("Kopf")
    assert(f.textOf(story.id) == "Kopf")
    assert(f.state(f.headers.tools, "close-header-footer").enabled)
    assert(f.headers.close() == Right(()))
    assert(f.focus == Point.textBefore(NodeId("p2-t"), 3))
    assert(f.headers.story.isEmpty)
    // Footer goes to the footer of the same section, made where there is none.
    assert(f.headers.edit(HeaderFooterRole.Footer) == Right(()))
    assert(f.headers.story.map(_.role).contains(HeaderFooterRole.Footer))
    assert(f.stories.length == 2)

  test("The Page Number list puts a page number into the header, the footer or the text"):
    val f = Fixture()
    f.caret("p1-t", 0)
    assert(f.headers.pageNumber(PageNumberPlace.Bottom) == Right(()))
    val footer = f.headers.story.get
    assert(footer.role == HeaderFooterRole.Footer)
    assert(f.fields(footer.id) == Vector(FieldKind.PageNumber))
    assert(f.headers.close() == Right(()))
    assert(f.headers.pageNumber(PageNumberPlace.PageOfPages) == Right(()))
    assert(f.fields(NodeId("p1")) == Vector(FieldKind.PageNumber, FieldKind.PageCount))
    assert(f.textOf(NodeId("p1")) == "Seite  von Absatz 1")
    // One step of the history each.
    f.undo()
    assert(f.fields(NodeId("p1")).isEmpty)
    assert(f.headers.pageNumber(PageNumberPlace.Top) == Right(()))
    assert(f.headers.story.map(_.role).contains(HeaderFooterRole.Header))
    assert(f.headers.dateTime("dd.MM.yyyy") == Right(()))
    assert(
      f.fields(f.headers.story.get.id) ==
        Vector(FieldKind.PageNumber, FieldKind.DateTime("dd.MM.yyyy"))
    )
    assert(
      HeaderFooterActions.datePatterns("de").map(_._2) == Vector(
        "dd.MM.yyyy",
        "d. MMMM yyyy",
        "HH:mm"
      )
    )

  test("The tools set a different first page and different odd and even pages"):
    val f = Fixture()
    f.caret("p1-t", 0)
    assert(!f.state(f.headers.tools, "different-first-page").enabled)
    assert(f.headers.edit(HeaderFooterRole.Header) == Right(()))
    val inHeader = f.session.selection
    assert(f.state(f.headers.tools, "different-first-page") == CommandState(true, Some("false")))
    assert(f.headers.setTitlePage(true) == Right(()))
    assert(Sections.of(f.session.document).head.setup.titlePage)
    assert(f.state(f.headers.tools, "different-first-page").pressed.contains("true"))
    // The caret stays where it was.
    assert(f.session.selection == inHeader)
    assert(f.headers.setOddEven(true) == Right(()))
    assert(HeaderFooters.oddEven(f.session.document))
    assert(f.state(f.headers.tools, "odd-even").pressed.contains("true"))
    f.undo()
    assert(!HeaderFooters.oddEven(f.session.document))
    f.undo()
    assert(!Sections.of(f.session.document).head.setup.titlePage)

  test("Link to Previous acts on the section the header was opened for"):
    val f = Fixture()
    f.caret("p2-t", 0)
    assert(
      f.session
        .dispatch(SectionCommands.InsertSectionBreak, SectionStart.NextPage)
        .exists(_.wasHandled)
    )
    f.caret("p3-t", 0)
    assert(Sections.touchedBy(f.session.document, f.session.selection).head.index == 1)
    assert(f.headers.edit(HeaderFooterRole.Header) == Right(()))
    // The story was made in the first section, which the second is linked to.
    assert(f.headers.target.contains(HeaderFooterTarget(HeaderFooterRole.Header, section = 1)))
    assert(f.headers.linked.contains(true))
    assert(f.state(f.headers.tools, "link-to-previous") == CommandState(true, Some("true")))
    assert(f.headers.link(false) == Right(()))
    assert(
      !HeaderFooters.linked(
        f.session.document,
        HeaderFooterTarget(HeaderFooterRole.Header, section = 1)
      )
    )
    assert(f.stories.length == 2)

  test("Remove deletes the header the caret is in and puts the caret back into the body"):
    val f = Fixture()
    f.caret("p1-t", 2)
    assert(f.headers.edit(HeaderFooterRole.Header) == Right(()))
    f.typed("Weg")
    assert(f.headers.remove() == Right(()))
    assert(f.stories.isEmpty)
    assert(f.focus == Point.textBefore(NodeId("p1-t"), 2))
    assert(f.headers.remove().isLeft)

  test("Footnotes and endnotes go in at the caret; Next Footnote goes from one to the next"):
    val f = Fixture()
    f.caret("p1-t", 3)
    assert(f.state(f.references.group, "insert-footnote").enabled)
    assert(f.references.insertNote(NoteKind.Footnote) == Right(()))
    val first = f.references.note.get
    assert(first.kind == NoteKind.Footnote && f.storyOfCaret == first.id)
    // Not in a note's own text.
    assert(!f.state(f.references.group, "insert-footnote").enabled)
    f.typed("Erste")
    f.caret("p3-t", 2)
    assert(f.references.insertNote(NoteKind.Footnote) == Right(()))
    val second = f.references.note.get
    f.caret("p2-t", 1)
    assert(f.references.insertNote(NoteKind.Endnote) == Right(()))
    val endnote = f.references.note.get
    assert(endnote.kind == NoteKind.Endnote)
    f.caret("h0-t", 0)
    assert(f.references.stepTo(NoteStep.NextFootnote).contains(first.id))
    assert(f.references.goTo(NoteStep.NextFootnote) == Right(()))
    assert(f.references.stepTo(NoteStep.NextFootnote).contains(second.id))
    assert(f.references.stepTo(NoteStep.PreviousFootnote).isEmpty)
    assert(f.references.goTo(NoteStep.NextFootnote) == Right(()))
    assert(f.references.stepTo(NoteStep.NextFootnote).isEmpty)
    assert(f.references.stepTo(NoteStep.PreviousFootnote).contains(first.id))
    assert(f.references.stepTo(NoteStep.PreviousEndnote).contains(endnote.id))
    assert(f.references.goTo(NoteStep.NextEndnote).isLeft)
    // From a note's text, the way goes on from its reference.
    f.session.dispatch(ember.editor.note.NoteCommands.GoToNote, first.id): Unit
    assert(f.references.stepTo(NoteStep.NextFootnote).contains(second.id))
    assert(f.references.convert() == Right(()))
    assert(
      f.session.document
        .node(first.id)
        .collect { case note: NoteNode => note.kind }
        .contains(NoteKind.Endnote)
    )
    assert(NoteIndex.notesOf(f.session.document).count(_.kind == NoteKind.Endnote) == 2)

  test("Table of Contents, Insert Caption and Cross-reference"):
    val f = Fixture()
    f.caret("h0-t", 0)
    assert(f.references.tableOfContents() == Right(()))
    assert(
      f.session.document
        .childrenOf(f.session.document.rootId)
        .flatMap(f.session.document.node)
        .exists {
          case _: TocNode => true
          case _          => false
        }
    )
    f.caret("p2-t", 0)
    val form = f.references.captionForm
    assert(form.initial("caption-label") == "Abbildung")
    assert(form.submit(form.initial ++ Map("caption-text" -> ": Eine Katze")) == Right(()))
    f.caret("p1-t", 0)
    assert(f.references.insertNote(NoteKind.Footnote) == Right(()))
    val note    = f.references.note.get
    val targets = f.references.targets
    assert(
      targets
        .map(_.label) == Vector("Überschrift: Einleitung", "Abbildung 1: Eine Katze", "Fußnote 1")
    )
    f.caret("p3-t", 0)
    val reference = f.references.crossReferenceForm
    assert(reference.initial("reference-target") == "h0")
    val caption = targets(1).node
    assert(
      reference.submit(Map("reference-target" -> caption.value, "reference-show" -> "number")) ==
        Right(())
    )
    assert(
      f.fields(NodeId("p3")) == Vector(FieldKind.CrossReference(caption, ReferenceShow.Number))
    )
    assert(
      reference.submit(
        Map("reference-target" -> note.id.value, "reference-show" -> "page")
      ) == Right(())
    )
    assert(reference.submit(Map("reference-target" -> "gone")).isLeft)
