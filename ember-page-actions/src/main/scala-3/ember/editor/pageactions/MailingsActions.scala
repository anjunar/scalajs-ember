package ember.editor.pageactions

import ember.editor.actions.{ActionText, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.field.*
import ember.editor.merge.{MailMerge, MergeError, MergeTable}
import ember.editor.ribbon.RibbonFragment
import ember.editor.richtext.RichText
import ember.editor.toolbar.*

/** Word's Mailings group (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL230): the recipients of a mail
  * merge, its merge fields, the preview of a record and Finish & Merge. An application hands it to
  * a document editor that shows pages (`DocumentEditorOptions.additions`), whose profile has the
  * page module's fields.
  */
object MailingsActions extends EditorAddition with RibbonAddition:

  override def needsPages: Boolean = true

  override def ribbonTexts(language: String): Map[String, String] =
    PageRibbonText.forLanguage(language)

  /** Where the items go in a ribbon (docs/RIBBON-PLAN.md, 5.4). */
  def ribbon(parts: EditorParts): RibbonFragment = PageRibbon.mailings(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new MailingsActions(session, text, available).group)

/** Where the record buttons of the preview go. */
enum RecordStep(val key: String):
  case First    extends RecordStep("first-record")
  case Previous extends RecordStep("previous-record")
  case Next     extends RecordStep("next-record")
  case Last     extends RecordStep("last-record")

/** The Mailings group over one session. */
final class MailingsActions(
    session: EditorSession,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text = MailingsText.over(base)

  private def enabled: Boolean = available() && session.selection.isDefined

  /** The document's mail merge, if it is the main document of one. */
  def mailMerge: Option[MailMergeNode] = MailMergeNode.of(session.document)

  private def records: Int = mailMerge.fold(0)(_.data.size)

  /** The record the merge fields show, from 0, while the preview is on. */
  def previewed: Option[Int] = mailMerge.flatMap(_.preview)

  // An edit is a step of the history; the preview is not, as in Word, so undo takes back the last
  // edit and not the last record looked at.
  private def dispatch[A](
      id: String,
      command: EditorCommand[A],
      payload: A,
      history: HistoryPolicy = HistoryPolicy.Push
  ): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .dispatch(TransactionMeta.labelled(id).withHistory(history))(command, payload)
        .flatMap(outcome =>
          if outcome.wasHandled then Right(()) else Left(ToolbarFailure(text(id)))
        )

  /** Gives the document the recipients of a list: its first line names the columns. */
  def selectRecipients(list: String): Either[EditorError, Unit] =
    MergeTable.parse(list) match
      case Left(problem) =>
        Left(ToolbarFailure(text("recipients-line", problem.line.toString) + " " + problem.message))
      case Right(data) => dispatch("select-recipients", FieldCommands.SetMergeData, data)

  /** Word's Select Recipients, with a list typed or pasted as text: the recipients there are, or a
    * header to fill in.
    */
  def recipientsForm: DialogForm =
    val current = mailMerge.fold(text("recipients-example"))(merge => MergeTable.render(merge.data))
    DialogForm(
      text("select-recipients"),
      Vector(
        FormSection(
          text("recipients"),
          Vector(
            FormField.Lines(
              "recipients",
              text("recipients-help"),
              current.stripSuffix("\r\n").replace("\r\n", "\n"),
              rows = 8,
              columns = 48
            )
          )
        )
      ),
      values => selectRecipients(values.getOrElse("recipients", "")),
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** Puts a merge field of a column at the caret. */
  def insertMergeField(column: String): Either[EditorError, Unit] =
    dispatch("insert-merge-field", FieldCommands.InsertField, FieldKind.MergeField(column))

  /** Word's Insert Merge Field: one of the recipients' columns. */
  def mergeFieldForm: Either[EditorError, DialogForm] =
    mailMerge.map(_.data.columns).filter(_.nonEmpty) match
      case None          => Left(ToolbarFailure(text("no-recipients")))
      case Some(columns) =>
        Right(
          DialogForm(
            text("insert-merge-field"),
            Vector(
              FormSection(
                text("insert-merge-field"),
                Vector(
                  FormField.Choice(
                    "merge-field",
                    text("merge-field"),
                    columns.map(column => FormOption(column, column)),
                    columns.head
                  )
                )
              )
            ),
            values =>
              values.get("merge-field").filter(columns.contains) match
                case None         => Left(ToolbarFailure(text("insert-merge-field")))
                case Some(column) => insertMergeField(column)
            ,
            apply = text("ok"),
            cancel = text("cancel")
          )
        )

  /** Turns the preview on at the first record, or off. */
  def togglePreview(): Either[EditorError, Unit] =
    if previewed.isDefined then
      dispatch("preview-results", FieldCommands.PreviewMerge, None, HistoryPolicy.Ignore)
    else if records == 0 then Left(ToolbarFailure(text("no-records")))
    else dispatch("preview-results", FieldCommands.PreviewMerge, Some(0), HistoryPolicy.Ignore)

  /** The record a step goes to from the previewed one, if there is one to go to. */
  def stepTo(step: RecordStep): Option[Int] =
    previewed.flatMap { at =>
      val target = step match
        case RecordStep.First    => 0
        case RecordStep.Previous => at - 1
        case RecordStep.Next     => at + 1
        case RecordStep.Last     => records - 1
      Option.when(target >= 0 && target < records && target != at)(target)
    }

  /** Shows the record a step goes to. */
  def goTo(step: RecordStep): Either[EditorError, Unit] =
    stepTo(step) match
      case None         => Left(ToolbarFailure(text(step.key)))
      case Some(record) =>
        dispatch(step.key, FieldCommands.PreviewMerge, Some(record), HistoryPolicy.Ignore)

  /** Word's Finish & Merge, Edit Individual Documents: the editor's document becomes every record
    * on pages of its own, as one step that undo takes back.
    */
  def finish(): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      MailMerge.merge(session.document) match
        case Left(MergeError.NoRecipients) => Left(ToolbarFailure(text("no-recipients")))
        case Left(MergeError.NoRecords)    => Left(ToolbarFailure(text("no-records")))
        case Left(other)                   => Left(other)
        case Right(merged)                 =>
          session
            .update(TransactionMeta.labelled("finish-merge").withHistory(HistoryPolicy.Push)) {
              tx =>
                tx.restore(merged, RichText.caretAtStart(merged)): Unit
            }
            .map(_ => ())

  /** Ends the mail merge: the document is a normal one again, its merge fields show their names. */
  def endMailMerge(): Either[EditorError, Unit] =
    dispatch("end-mail-merge", FieldCommands.EndMailMerge, ())

  /** The group: recipients, fields, preview and merge. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("mailings"),
      Vector(
        ToolbarDialog(
          "select-recipients",
          text("select-recipients"),
          () => CommandState(available()),
          () => Right(recipientsForm)
        ),
        ToolbarDialog(
          "insert-merge-field",
          text("insert-merge-field"),
          () => CommandState(enabled && mailMerge.exists(_.data.columns.nonEmpty)),
          () => mergeFieldForm
        ),
        ToolbarAction(
          "preview-results",
          text("preview-results"),
          () => CommandState(available() && records > 0, Some(previewed.isDefined.toString)),
          () => togglePreview()
        ),
        ToolbarChoice[RecordStep](
          "go-to-record",
          text("go-to-record"),
          RecordStep.values.toVector.map(step => ToolbarOption(step, text(step.key))),
          () => ValueState(available() && previewed.isDefined && records > 1, None),
          goTo
        ),
        ToolbarAction(
          "finish-merge",
          text("finish-merge"),
          () => CommandState(available() && records > 0),
          () => finish()
        ),
        ToolbarAction(
          "end-mail-merge",
          text("end-mail-merge"),
          () => CommandState(available() && mailMerge.isDefined),
          () => endMailMerge()
        )
      )
    )

/** The labels of the Mailings group, in English and German, as Word names them. */
object MailingsText:

  private val entries: Vector[(String, String, String)] = Vector(
    ("mailings", "Mailings", "Sendungen"),
    ("select-recipients", "Select Recipients", "Empfänger auswählen"),
    ("recipients", "Recipients", "Empfänger"),
    (
      "recipients-help",
      "One recipient per line; the first line names the columns. Commas, semicolons or tabs separate the values.",
      "Ein Empfänger je Zeile; die erste Zeile nennt die Spalten. Kommas, Semikolons oder Tabs trennen die Werte."
    ),
    ("recipients-example", "First Name,Last Name,City", "Vorname;Nachname;Ort"),
    ("recipients-line", "Line %s:", "Zeile %s:"),
    ("insert-merge-field", "Insert Merge Field", "Seriendruckfeld einfügen"),
    ("merge-field", "Field", "Feld"),
    ("preview-results", "Preview Results", "Vorschau Ergebnisse"),
    ("go-to-record", "Record", "Datensatz"),
    ("first-record", "First Record", "Erster Datensatz"),
    ("previous-record", "Previous Record", "Vorheriger Datensatz"),
    ("next-record", "Next Record", "Nächster Datensatz"),
    ("last-record", "Last Record", "Letzter Datensatz"),
    ("finish-merge", "Finish & Merge", "Fertig stellen und zusammenführen"),
    ("end-mail-merge", "Normal Document", "Normales Dokument"),
    ("no-recipients", "Select the recipients first.", "Wählen Sie zuerst die Empfänger aus."),
    (
      "no-records",
      "The list of recipients has no record.",
      "Die Empfängerliste hat keinen Datensatz."
    )
  )

  /** The labels in English. */
  val English: Map[String, String] = entries.map((key, english, _) => key -> english).toMap

  /** The labels in German. */
  val German: Map[String, String] = entries.map((key, _, german) => key -> german).toMap

  /** `text` with the labels of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)
