package ember.editor.reviewactions

import ember.editor.actions.ActionText
import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.history.{History, HistoryCommands}
import ember.editor.review.*
import ember.editor.richtext.*
import ember.editor.toolbar.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Word's Protect group (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL247): Restrict Editing starts a
  * protection with a password and stops it with the same, and neither is a step of the history.
  */
final class ProtectActionsSpec extends AnyFlatSpec with Matchers with LoneElement:

  private def open(text: String): (EditorSession, History) =
    val generator = NodeIdGenerator.sequential("g")
    val profile   = new DocumentProfile(additions = Vector(Review.addition()))
    val history   = new History()
    val resolved  = ExtensionResolver
      .resolve(profile.extensions(generator) ++ Vector(new ClipboardExtension(generator), history))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val document = profile
      .emptyDocument(resolved.schema, generator)
      .fold(errors => fail(errors.toString), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val first = session.document.childrenOf(session.document.rootId).head
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session.dispatch(RichText.InsertText, text).fold(e => fail(e.render), identity)
    (session, history)

  private def dialogOf(group: ToolbarGroup): ToolbarDialog =
    group.items.collect { case dialog: ToolbarDialog => dialog }.loneElement

  "The Protect group" should "start a protection with a password and stop it with the same" in {
    val (session, history) = open("Vertrag")
    val group              = new ProtectAddition(() => new Random(9))
      .groups(session, ActionText.German, () => true)
      .loneElement
    group.label shouldBe "Schützen"
    val dialog = dialogOf(group)
    dialog.label shouldBe "Bearbeitung einschränken"
    dialog.state().pressed shouldBe Some("false")
    val start = dialog.form().fold(error => fail(error.message), identity)
    start.title shouldBe "Schutz anwenden"
    start.apply shouldBe "OK"
    start.cancel shouldBe "Abbrechen"
    start.sections
      .flatMap(_.fields)
      .collect { case choice: FormField.Choice =>
        choice.options.map(_.label)
      }
      .loneElement shouldBe Vector(
      "Keine Änderungen (Schreibgeschützt)",
      "Überarbeitungen",
      "Kommentare",
      "Ausfüllen von Formularen"
    )
    start.sections.flatMap(_.fields).collect { case secret: FormField.Secret =>
      secret.key -> secret.value
    } shouldBe Vector("password" -> "", "confirmation" -> "")
    // Two different passwords are refused.
    start
      .submit(Map("restriction" -> "readOnly", "password" -> "geheim", "confirmation" -> "gehiem"))
      .left
      .map(_.message) shouldBe Left("Die Kennwörter stimmen nicht überein.")
    ProtectionNode.enforced(session.document) shouldBe None
    start.submit(
      Map("restriction" -> "comments", "password" -> "geheim", "confirmation" -> "geheim")
    ) shouldBe Right(())
    ProtectionNode.enforced(session.document) shouldBe Some(EditingRestriction.Comments)
    dialog.state().pressed shouldBe Some("true")
    // Typing is refused now, and the protection is no step undo takes back.
    session.dispatch(RichText.InsertText, "x").isLeft shouldBe true
    session.dispatch(HistoryCommands.Undo, ()).isLeft shouldBe true
    val stop = dialog.form().fold(error => fail(error.message), identity)
    stop.title shouldBe "Schutz aufheben"
    stop.sections.flatMap(_.fields).loneElement shouldBe FormField.Secret("password", "Kennwort")
    stop.submit(Map("password" -> "falsch")).left.map(_.message) shouldBe
      Left("Das Kennwort ist falsch.")
    stop.submit(Map("password" -> "geheim")) shouldBe Right(())
    dialog.state().pressed shouldBe Some("false")
    // The restriction is kept, and offered again.
    dialog
      .form()
      .toOption
      .flatMap(_.sections.flatMap(_.fields).collectFirst { case choice: FormField.Choice =>
        choice.value
      }) shouldBe Some("comments")
    // Undo goes on with the typing: the protection was never a step.
    history.canUndo shouldBe true
  }

  it should "protect without a password, and stop without one" in {
    val (session, _) = open("Text")
    val dialog       = dialogOf(new ProtectActions(session, ActionText.English).group)
    dialog
      .form()
      .flatMap(_.submit(Map("restriction" -> "trackedChanges")))
      .shouldBe(Right(()))
    TrackChangesNode.isOn(session.document) shouldBe true
    val stop = dialog.form().fold(error => fail(error.message), identity)
    stop.title shouldBe "Stop Protection"
    stop.sections.flatMap(_.fields) shouldBe empty
    stop.submit(Map.empty) shouldBe Right(())
    ProtectionNode.enforced(session.document) shouldBe None
  }

  it should "be closed where the editor is not available" in {
    val (session, _) = open("Text")
    val dialog       = dialogOf(new ProtectActions(session, ActionText.English, () => false).group)
    dialog.state().enabled shouldBe false
    dialog.form().flatMap(_.submit(Map("restriction" -> "readOnly"))).isLeft shouldBe true
  }
