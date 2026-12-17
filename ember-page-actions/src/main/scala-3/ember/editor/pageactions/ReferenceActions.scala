package ember.editor.pageactions

import ember.editor.actions.{ActionText, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.field.*
import ember.editor.note.{NoteCommands, NoteIndex, NoteKind, NoteLabels, NoteNode}
import ember.editor.ribbon.RibbonFragment
import ember.editor.richtext.Flow
import ember.editor.toolbar.*

/** Word's References group (docs/WORD-LEVEL-PLAN.md, 5.2.4 and 5.6; WL6): the table of contents,
  * footnotes and endnotes with the way from one to the next, captions and cross-references. An
  * application hands it to a document editor that shows pages (`DocumentEditorOptions.additions`),
  * whose profile has the page module's notes and fields.
  */
object ReferenceActions extends EditorAddition with RibbonAddition:

  override def needsPages: Boolean = true

  override def ribbonTexts(language: String): Map[String, String] =
    PageRibbonText.forLanguage(language)

  /** Where the items go in a ribbon (docs/RIBBON-PLAN.md, 5.4). */
  def ribbon(parts: EditorParts): RibbonFragment = PageRibbon.references(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new ReferenceActions(session, text, available).group)

  /** The keys of the caption labels Word offers, in its order. */
  val captionLabels: Vector[String] = Vector("label-figure", "label-table", "label-equation")

/** Where the Next Footnote list goes: to the next or the previous reference of a kind. */
enum NoteStep(val key: String, val kind: NoteKind, val forward: Boolean):
  case NextFootnote     extends NoteStep("next-footnote", NoteKind.Footnote, true)
  case PreviousFootnote extends NoteStep("previous-footnote", NoteKind.Footnote, false)
  case NextEndnote      extends NoteStep("next-endnote", NoteKind.Endnote, true)
  case PreviousEndnote  extends NoteStep("previous-endnote", NoteKind.Endnote, false)

/** Something a cross-reference can point to: a heading, a caption or a note, with the label the
  * Cross-reference dialog lists it under.
  */
final case class ReferenceTarget(node: NodeId, label: String)

/** The References group over one session. */
final class ReferenceActions(
    session: EditorSession,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text = StoryText.over(base)

  private def enabled: Boolean = available() && session.selection.isDefined

  private def focus: Option[Point] = session.selection.collect { case range: RangeSelection =>
    range.focus
  }

  // Whether the caret stands in the body's text, where notes, captions and contents go.
  private def inBody: Boolean =
    enabled && focus.exists(point =>
      Flow.storyOfPoint(session.document, point) == session.document.rootId
    )

  /** The note the caret is in. */
  def note: Option[NoteNode] =
    val document = session.document
    focus.flatMap(point =>
      document.node(Flow.storyOfPoint(document, point)).collect { case note: NoteNode => note }
    )

  private def dispatch[A](
      id: String,
      command: EditorCommand[A],
      payload: A
  ): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .dispatch(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Push))(command, payload)
        .flatMap(outcome =>
          if outcome.wasHandled then Right(()) else Left(ToolbarFailure(text(id)))
        )

  /** Puts a table of contents of three levels before the caret's block. */
  def tableOfContents(): Either[EditorError, Unit] =
    dispatch("table-of-contents", FieldCommands.InsertTableOfContents, TocSpec())

  /** Puts a footnote or an endnote at the caret, the caret into its text. */
  def insertNote(kind: NoteKind): Either[EditorError, Unit] =
    val id = if kind == NoteKind.Footnote then "insert-footnote" else "insert-endnote"
    dispatch(id, NoteCommands.InsertNote, kind)

  // The point after a note's reference, where Word's Next Footnote leaves the caret.
  private def after(document: DocumentRead, note: NodeId): Option[Point] =
    for
      parent <- document.parentOf(note)
      index  <- document.indexOfChild(note)
    yield Point.childrenBefore(parent, index + 1)

  /** The note a step goes to from the caret: the next or the previous reference of its kind, from
    * the caret, or from the reference of the note the caret is in.
    */
  def stepTo(step: NoteStep): Option[NodeId] =
    val document = session.document
    val from     = note.flatMap(note => after(document, note.id)).orElse(focus)
    from.flatMap { from =>
      val notes = NoteIndex
        .notesOf(document)
        .filter(_.kind == step.kind)
        .flatMap(note => after(document, note.id).map(note.id -> _))
      if step.forward then notes.find((_, at) => document.comparePoints(at, from) > 0).map(_._1)
      else notes.findLast((_, at) => document.comparePoints(at, from) < 0).map(_._1)
    }

  /** Puts the caret after the reference a step goes to. */
  def goTo(step: NoteStep): Either[EditorError, Unit] =
    val document = session.document
    stepTo(step).flatMap(after(document, _)) match
      case None        => Left(ToolbarFailure(text(step.key)))
      case Some(point) =>
        if !available() then Left(ToolbarFailure(text("not-available")))
        else
          session
            .update(TransactionMeta.labelled(step.key))(_.select(RangeSelection.caret(point)): Unit)
            .map(_ => ())

  /** Makes the note the caret is in an endnote, or a footnote. */
  def convert(): Either[EditorError, Unit] =
    note.fold(Left(ToolbarFailure(text("convert-note"))))(note =>
      dispatch("convert-note", NoteCommands.ConvertNote, note.id)
    )

  /** What a cross-reference can point to, in the order of the body: headings, captions, notes. */
  def targets: Vector[ReferenceTarget] =
    val document = session.document
    val headings = TocEntries
      .of(document, TocSpec(levels = 9, pageNumbers = false), FieldContext.flow)
      .map(entry =>
        ReferenceTarget(
          entry.target,
          text("target-heading", entry.label.fold(entry.text)(label => s"$label ${entry.text}"))
        )
      )
    val captions = SequenceIndex
      .fieldsOf(document)
      .flatMap((field, _) => document.parentOf(field.id))
      .distinct
      .map(block => ReferenceTarget(block, captionText(document, block)))
    val notes = NoteIndex
      .notesOf(document)
      .map(note =>
        val key =
          if note.kind == NoteKind.Footnote then "target-footnote" else "target-endnote"
        ReferenceTarget(note.id, text(key, NoteLabels.shared.labelOf(document, note.id)))
      )
    headings ++ captions ++ notes

  // A caption's label and number, then its text.
  private def captionText(document: DocumentRead, block: NodeId): String =
    val children = document.childrenOf(block)
    val at       = children.indexWhere(child =>
      document.node(child).exists {
        case FieldNode(_, FieldKind.Sequence(_), _, _) => true
        case _                                         => false
      }
    )
    val rest = children.drop(at + 1).map(FieldValues.textOf(document, _)).mkString
    FieldValues.captionOf(document, block).fold(FieldValues.textOf(document, block))(_ + rest).trim

  /** Word's Insert Caption dialog: the label, the text after the number and where the caption goes.
    */
  def captionForm: DialogForm =
    DialogForm(
      text("insert-caption"),
      Vector(
        FormSection(
          text("insert-caption"),
          Vector(
            FormField.Choice(
              "caption-label",
              text("caption-label"),
              ReferenceActions.captionLabels.map(key => FormOption(text(key), text(key))),
              text(ReferenceActions.captionLabels.head)
            ),
            FormField.Text("caption-text", text("caption-text"), "", columns = 30),
            FormField.Choice(
              "caption-position",
              text("caption-position"),
              Vector(
                FormOption("below", text("caption-below")),
                FormOption("above", text("caption-above"))
              ),
              "below"
            )
          )
        )
      ),
      values =>
        val label = values.getOrElse("caption-label", "").trim
        if label.isEmpty then Left(ToolbarFailure(text("insert-caption")))
        else
          dispatch(
            "insert-caption",
            FieldCommands.InsertCaption,
            CaptionSpec(
              label,
              values.getOrElse("caption-text", ""),
              values.get("caption-position").contains("above")
            )
          )
      ,
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** Word's Cross-reference dialog: what to refer to and what of it to show. */
  def crossReferenceForm: DialogForm =
    val found = targets
    DialogForm(
      text("cross-reference"),
      Vector(
        FormSection(
          text("cross-reference"),
          Vector(
            FormField.Choice(
              "reference-target",
              text("reference-target"),
              found.map(target => FormOption(target.node.value, target.label)),
              found.headOption.fold("")(_.node.value)
            ),
            FormField.Choice(
              "reference-show",
              text("reference-show"),
              Vector(
                FormOption("text", text("show-text")),
                FormOption("number", text("show-number")),
                FormOption("page", text("show-page"))
              ),
              "text"
            )
          )
        )
      ),
      values =>
        found.find(target => values.get("reference-target").contains(target.node.value)) match
          case None         => Left(ToolbarFailure(text("no-reference-target")))
          case Some(target) =>
            val show = values.get("reference-show") match
              case Some("number") => ReferenceShow.Number
              case Some("page")   => ReferenceShow.Page
              case _              => ReferenceShow.Text
            dispatch(
              "cross-reference",
              FieldCommands.InsertField,
              FieldKind.CrossReference(target.node, show)
            )
      ,
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** The group: contents, notes, captions and cross-references. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("references"),
      Vector(
        ToolbarAction(
          "table-of-contents",
          text("table-of-contents"),
          () => CommandState(inBody),
          () => tableOfContents(),
          icon = Some("toc")
        ),
        ToolbarAction(
          "insert-footnote",
          text("insert-footnote"),
          () => CommandState(inBody),
          () => insertNote(NoteKind.Footnote)
        ),
        ToolbarAction(
          "insert-endnote",
          text("insert-endnote"),
          () => CommandState(inBody),
          () => insertNote(NoteKind.Endnote)
        ),
        ToolbarChoice[NoteStep](
          "go-to-note",
          text("go-to-note"),
          NoteStep.values.toVector.map(step => ToolbarOption(step, text(step.key))),
          () => ValueState(enabled && !NoteIndex.notesOf(session.document).isEmpty, None),
          goTo
        ),
        ToolbarAction(
          "convert-note",
          text("convert-note"),
          () => CommandState(enabled && note.isDefined),
          () => convert()
        ),
        ToolbarDialog(
          "insert-caption",
          text("insert-caption"),
          () => CommandState(inBody),
          () => Right(captionForm)
        ),
        ToolbarDialog(
          "cross-reference",
          text("cross-reference"),
          () => CommandState(enabled),
          () => Right(crossReferenceForm)
        )
      )
    )
