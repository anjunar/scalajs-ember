package ember.editor.reviewactions

import ember.editor.actions.{ActionText, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.review.*
import ember.editor.ribbon.RibbonFragment
import ember.editor.richtext.RichText
import ember.editor.toolbar.*

/** A version of a document that an application offers to compare (docs/WORD-LEVEL-PLAN.md, 5.13;
  * D-WL237): a file opened before, an earlier version of a store, the document as it was opened.
  *
  * @param label
  *   a key of the toolbar's text, such as `compare-as-opened`, or the words to show
  * @param document
  *   the version, read when the comparison runs: it is a document of the editor's profile and has
  *   no tracked changes, or the comparison says so
  */
final case class DocumentVersion(
    id: String,
    label: String,
    document: () => Either[EditorError, Document]
)

/** Where the versions come from: the application's, for each editor (D-WL237). */
trait DocumentVersions:

  /** The versions offered for `session`'s document, the one to compare with first. */
  def versions(session: EditorSession): Vector[DocumentVersion]

object DocumentVersions:

  /** None: the dialog compares the document with itself, which shows that it has no differences. */
  val none: DocumentVersions = _ => Vector.empty

  /** The same versions for every editor. */
  def of(versions: DocumentVersion*): DocumentVersions = _ => versions.toVector

  /** Each editor's document as it was when its toolbar was made, which is when the editor opened
    * it: the version an editor has without a store. Its label is a key of the toolbar's text, or
    * the words themselves.
    */
  def asOpened(label: String = "compare-as-opened"): DocumentVersions =
    session =>
      val document = session.document
      Vector(DocumentVersion("as-opened", label, () => Right(document)))

/** Word's Compare group as an editor addition (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL237): the
  * Compare dialog, which makes the editor's document the comparison of two versions, as one step
  * that undo takes back. The document's profile needs the review's profile addition.
  *
  * @param author
  *   the author the dialog names the changes after until the user names another
  */
final class CompareAddition(
    versions: DocumentVersions,
    author: () => Author = () => CompareActions.DefaultAuthor
) extends EditorAddition
    with RibbonAddition:

  override def ribbonTexts(language: String): Map[String, String] = ReviewRibbon.texts(language)

  /** Where the items go in a ribbon (docs/RIBBON-PLAN.md, 5.4). */
  def ribbon(parts: EditorParts): RibbonFragment = ReviewRibbon.compare(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new CompareActions(session, versions, author, text, available).group)

/** The Compare group over one session. */
final class CompareActions(
    session: EditorSession,
    versions: DocumentVersions,
    author: () => Author,
    base: ActionText,
    available: () => Boolean = () => true
):

  private val text = ReviewText.over(base)

  /** What the last comparison could not show as tracked changes. */
  var untracked: Vector[Untracked] = Vector.empty

  // Asked once, as the toolbar is made: a provider such as `asOpened` keeps the document then.
  private val offered: Vector[DocumentVersion] = versions.versions(session)

  private def current: DocumentVersion =
    DocumentVersion(CompareActions.Current, "compare-current", () => Right(session.document))

  /** The versions the dialog offers: the application's, then the editor's document as it is. */
  def choices: Vector[DocumentVersion] = offered :+ current

  /** Compares two versions, named by id, and makes the editor's document the comparison. */
  def compare(original: String, revised: String, label: String): Either[EditorError, Unit] =
    def load(id: String) = choices
      .find(_.id == id)
      .toRight(ToolbarFailure(text("compare")))
      .flatMap(_.document())
    if !available() then Left(ToolbarFailure(text("not-available")))
    else if original == revised then Left(ToolbarFailure(text("compare-same")))
    else
      val named = CompareActions.author(label, author())
      for
        left       <- load(original)
        right      <- load(revised)
        comparison <- Compare.documents(left, right, named).left.map(failure)
        document   <- Document
          .build(
            session.document.schema,
            comparison.document.rootId,
            comparison.document.nodes.toVector,
            comparison.document.headId
          )
          .left
          .map(violations => CompareError.Invalid(violations.map(_.render)))
        _ <- session
          .update(TransactionMeta.labelled("compare").withHistory(HistoryPolicy.Push)) { tx =>
            tx.restore(document, RichText.caretAtStart(document)): Unit
          }
      yield untracked = comparison.untracked

  private def failure(error: CompareError): EditorError = error match
    case CompareError.HasChanges(ComparedDocument.Original) =>
      ToolbarFailure(text("compare-original-changes"))
    case CompareError.HasChanges(ComparedDocument.Revised) =>
      ToolbarFailure(text("compare-revised-changes"))
    case other => other

  /** Word's Compare Documents dialog: the original, the revised version, the name the changes are
    * made under.
    */
  def compareForm: DialogForm =
    val options = choices.map(version => FormOption(version.id, text(version.label)))
    DialogForm(
      text("compare-documents"),
      Vector(
        FormSection(
          text("compare-documents"),
          Vector(
            FormField.Choice("original", text("compare-original"), options, choices.head.id),
            FormField.Choice("revised", text("compare-revised"), options, CompareActions.Current),
            FormField.Text("label", text("compare-label"), author().name, columns = 24)
          )
        )
      ),
      values =>
        compare(
          values.getOrElse("original", choices.head.id),
          values.getOrElse("revised", CompareActions.Current),
          values.getOrElse("label", "")
        ),
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** The group: the Compare dialog. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("compare"),
      Vector(
        ToolbarDialog(
          "compare-documents",
          text("compare-documents"),
          () => CommandState(available()),
          () => Right(compareForm)
        )
      )
    )

object CompareActions:

  /** The id of the editor's document as it is, among the versions. */
  val Current: String = "current"

  /** Whom the changes are made by where nobody is named. */
  val DefaultAuthor: Author = Author("compare", "Compare", "C")

  /** The author a label names: `fallback` where it is empty, else one of that name. */
  def author(label: String, fallback: Author): Author =
    val name = label.trim
    if name.isEmpty || name == fallback.name then fallback
    else
      val initials = name.split("\\s+").toVector.filter(_.nonEmpty).take(3).map(_.take(1)).mkString
      Author(s"compare:$name", name, initials.toUpperCase)
