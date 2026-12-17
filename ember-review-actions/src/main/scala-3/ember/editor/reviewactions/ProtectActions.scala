package ember.editor.reviewactions

import ember.editor.actions.{ActionText, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.review.*
import ember.editor.ribbon.RibbonFragment
import ember.editor.toolbar.*

import scala.util.Random

/** Word's Protect group as an editor addition (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL247):
  * Restrict Editing, which starts enforcing a protection with an optional password, and stops it
  * with that password. The document's profile needs the review's profile addition.
  *
  * @param random
  *   where the salt of a new password's hash comes from: any source will do, the salt is no secret
  */
final class ProtectAddition(random: () => Random = () => new Random())
    extends EditorAddition
    with RibbonAddition:

  override def ribbonTexts(language: String): Map[String, String] = ReviewRibbon.texts(language)

  /** Where the item goes in a ribbon: Word's group Protect on the Review tab (docs/RIBBON-PLAN.md,
    * 6.3).
    */
  def ribbon(parts: EditorParts): RibbonFragment = ReviewRibbon.protect(parts)

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new ProtectActions(session, text, available, random).group)

/** The Protect group over one session. */
final class ProtectActions(
    session: EditorSession,
    base: ActionText,
    available: () => Boolean = () => true,
    random: () => Random = () => new Random()
):

  private val text = ReviewText.over(base)

  /** Whether the document enforces a protection. */
  def enforced: Boolean = ProtectionNode.enforced(session.document).isDefined

  /** Start Enforcing Protection: the restriction, a password that may be empty, and the password
    * again.
    */
  def protect(
      restriction: EditingRestriction,
      password: String,
      confirmation: String
  ): Either[EditorError, Unit] =
    if password != confirmation then Left(ToolbarFailure(text("protect-mismatch")))
    else
      dispatch(
        "protect",
        ProtectionCommands.Protect,
        ProtectionRequest.of(restriction, password, random())
      )

  /** Stop Protection with the password; `""` where the protection has none. */
  def unprotect(password: String): Either[EditorError, Unit] =
    dispatch("unprotect", ProtectionCommands.Unprotect, password)

  // Neither step is one undo takes back (D-WL244).
  private def dispatch[A](
      id: String,
      command: EditorCommand[A],
      payload: A
  ): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .dispatch(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Ignore))(command, payload)
        .left
        .map {
          case UpdateError.Rejected(ProtectionError.WrongPassword) =>
            ToolbarFailure(text("protect-wrong-password"))
          case UpdateError.Rejected(ProtectionError.AlreadyProtected) =>
            ToolbarFailure(text("protect-already"))
          case other => other
        }
        .flatMap(outcome =>
          if outcome.wasHandled then Right(()) else Left(ToolbarFailure(text(id)))
        )

  private val restrictions: Vector[(EditingRestriction, String)] = Vector(
    EditingRestriction.ReadOnly       -> "protect-read-only",
    EditingRestriction.TrackedChanges -> "protect-tracked-changes",
    EditingRestriction.Comments       -> "protect-comments",
    EditingRestriction.Forms          -> "protect-forms"
  )

  /** Word's Start Enforcing Protection: the editing restriction and the password twice. A
    * restriction the document kept without enforcing it is offered first.
    */
  def protectForm: DialogForm =
    val kept = ProtectionNode.of(session.document).map(_.restriction)
    DialogForm(
      text("protect-start"),
      Vector(
        FormSection(
          text("protect-restriction"),
          Vector(
            FormField.Choice(
              "restriction",
              text("protect-restriction"),
              restrictions.map((restriction, key) => FormOption(restriction.wordName, text(key))),
              kept.getOrElse(EditingRestriction.ReadOnly).wordName
            )
          )
        ),
        FormSection(
          text("protect-password-section"),
          Vector(
            FormField.Secret("password", text("protect-password")),
            FormField.Secret("confirmation", text("protect-confirmation"))
          )
        )
      ),
      values =>
        val restriction = values
          .get("restriction")
          .flatMap(EditingRestriction.named)
          .getOrElse(EditingRestriction.ReadOnly)
        protect(
          restriction,
          values.getOrElse("password", ""),
          values.getOrElse("confirmation", "")
        )
      ,
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** Word's Unprotect Document: the password, where the protection has one. */
  def unprotectForm: DialogForm =
    val hashed = ProtectionNode.of(session.document).exists(_.password.isDefined)
    DialogForm(
      text("protect-stop"),
      Vector(
        FormSection(
          text("protect-stop"),
          if hashed then Vector(FormField.Secret("password", text("protect-password-only")))
          else Vector.empty
        )
      ),
      values => unprotect(values.getOrElse("password", "")),
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** The group: Restrict Editing, pressed while a protection is enforced; its dialog starts the
    * protection or stops it.
    */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("protect"),
      Vector(
        ToolbarDialog(
          "restrict-editing",
          text("restrict-editing"),
          () => CommandState(available(), Some(enforced.toString)),
          () => Right(if enforced then unprotectForm else protectForm)
        )
      )
    )
