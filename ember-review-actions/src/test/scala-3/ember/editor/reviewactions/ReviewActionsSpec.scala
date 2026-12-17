package ember.editor.reviewactions

import ember.editor.actions.ActionText
import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.history.History
import ember.editor.review.*
import ember.editor.richtext.*
import ember.editor.toolbar.*
import org.scalatest.LoneElement
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The Review group and the pane's behaviour (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL202). */
final class ReviewActionsSpec extends AnyFlatSpec with Matchers with LoneElement:

  private val alice = Author("alice", "Alice Example", "AE")

  private def open(): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val profile   = new DocumentProfile(
      additions = Vector(
        Review.addition(
          ReviewSettings(
            authors = AuthorProvider.fixed(alice),
            clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L))
          )
        )
      )
    )
    val resolved = ExtensionResolver
      .resolve(
        profile.extensions(generator) ++ Vector(new ClipboardExtension(generator), new History())
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val document = profile
      .emptyDocument(resolved.schema, generator)
      .fold(errors => fail(errors.toString), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val first = session.document.childrenOf(session.document.rootId).head
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session.dispatch(RichText.InsertText, "Ein Satz hier.").fold(e => fail(e.render), identity)
    session

  private def action(group: ToolbarGroup, id: String): ToolbarAction =
    group.items.collect { case action: ToolbarAction if action.id == id => action }.loneElement

  "The Review group" should "switch tracking, the display and the pane" in {
    val session = open()
    val state   = new ReviewViewState()
    val group = new ReviewAddition(state).groups(session, ActionText.German, () => true).loneElement
    group.label shouldBe "Überprüfen"
    val track = action(group, "track-changes")
    track.state().pressed shouldBe Some("false")
    track.activate() shouldBe Right(())
    track.state().pressed shouldBe Some("true")
    TrackChangesNode.isOn(session.document) shouldBe true
    var heard = 0
    state.onChange(() => heard += 1): Unit
    val display = group.items
      .collect { case choice: ToolbarChoice[?] => choice }
      .loneElement
      .asInstanceOf[ToolbarChoice[ReviewDisplay]]
    display.options.map(_.label) shouldBe
      Vector("Alle Markups", "Einfaches Markup", "Kein Markup", "Original")
    display.choose(ReviewDisplay.Final) shouldBe Right(())
    state.display shouldBe ReviewDisplay.Final
    state.decorations.display shouldBe ReviewDisplay.Final
    display.state().current shouldBe Some(ReviewDisplay.Final)
    action(group, "reviewing-pane").activate() shouldBe Right(())
    state.paneShown shouldBe true
    heard shouldBe 2
  }

  it should "add a comment through its dialog and refuse an empty one" in {
    val session = open()
    val group   = new ReviewAddition().groups(session, ActionText.English, () => true).loneElement
    val dialog  = group.items.collect { case dialog: ToolbarDialog => dialog }.loneElement
    val run     = session.document
      .subtreeOf(session.document.rootId)
      .flatMap(session.document.node)
      .collect { case text: TextNode => text }
      .next()
    session.update(
      _.select(RangeSelection(Point.textBefore(run.id, 4), Point.textBefore(run.id, 8))): Unit
    )
    val form = dialog.form().toOption.get
    form.submit(Map("comment-text" -> " ")).isLeft shouldBe true
    form.submit(Map("comment-text" -> "Warum?")) shouldBe Right(())
    val pane   = new ReviewPane(session)
    val thread = pane.overview.threads.loneElement
    thread.quoted shouldBe "Satz"
    thread.comments.loneElement.text shouldBe "Warum?"
  }

  "The pane" should "list, accept and reject changes, and work a thread" in {
    val session = open()
    val state   = new ReviewViewState()
    val group   =
      new ReviewAddition(state).groups(session, ActionText.English, () => true).loneElement
    action(group, "track-changes").activate() shouldBe Right(())
    session.dispatch(RichText.InsertText, " Mehr.").fold(e => fail(e.render), identity)
    val pane  = new ReviewPane(session)
    val entry = pane.overview.changes.loneElement
    entry.text shouldBe " Mehr."
    pane.describe(entry) shouldBe "Inserted"
    pane.byline(entry.change.author, entry.change.at) shouldBe "Alice Example, 2027-01-15 08:00"
    var changed = 0
    pane.onChange(() => changed += 1): Unit
    pane.goTo(entry) shouldBe Right(())
    session.selection shouldBe Some(RangeSelection(entry.start, entry.end))
    pane.reject(entry) shouldBe Right(())
    pane.overview.changes shouldBe empty
    changed shouldBe 1
    session.dispatch(RichText.InsertText, " Neu.").fold(e => fail(e.render), identity)
    pane.accept(pane.overview.changes.loneElement) shouldBe Right(())
    pane.overview.changes shouldBe empty
    // A thread: reply, resolve, reopen, delete.
    val run = session.document
      .subtreeOf(session.document.rootId)
      .flatMap(session.document.node)
      .collect { case text: TextNode => text }
      .next()
    session.update(
      _.select(RangeSelection(Point.textBefore(run.id, 0), Point.textBefore(run.id, 3))): Unit
    )
    session.dispatch(ReviewCommands.AddComment, "Erster").fold(e => fail(e.render), identity)
    val thread = pane.overview.threads.loneElement
    pane.reply(thread, "").isLeft shouldBe true
    pane.reply(thread, "Zweiter") shouldBe Right(())
    pane.overview.threads.loneElement.comments.map(_.text) shouldBe Vector("Erster", "Zweiter")
    pane.resolve(thread, resolved = true) shouldBe Right(())
    pane.overview.threads.loneElement.resolved shouldBe true
    pane.resolve(thread, resolved = false) shouldBe Right(())
    pane.goTo(pane.overview.threads.loneElement) shouldBe Right(())
    pane.delete(thread) shouldBe Right(())
    pane.overview.isEmpty shouldBe true
  }

  "The group's Accept and Reject" should "leave no empty run with a change behind (WL8)" in {
    val session = open()
    val group   = new ReviewAddition().groups(session, ActionText.English, () => true).loneElement
    action(group, "track-changes").activate() shouldBe Right(())
    def runs = session.document
      .subtreeOf(session.document.rootId)
      .flatMap(session.document.node)
      .collect { case text: TextNode => text }
      .toVector
    def at(offset: Int): Point =
      var left = offset
      val run  = runs
        .find(r =>
          if left <= r.text.length then true
          else
            left -= r.text.length
            false
        )
        .get
      Point.textBefore(run.id, left)
    session.update(_.select(RangeSelection.caret(at(14))): Unit)
    session.dispatch(RichText.InsertText, " Neu.").fold(e => fail(e.render), identity)
    session.update(_.select(RangeSelection(at(4), at(9))): Unit)
    session.dispatch(RichText.DeleteBackward, ()).fold(e => fail(e.render), identity)
    session.update(_.select(RangeSelection.caret(at(0))): Unit)
    action(group, "next-change").activate() shouldBe Right(())
    action(group, "accept").activate() shouldBe Right(())
    action(group, "next-change").activate() shouldBe Right(())
    action(group, "reject").activate() shouldBe Right(())
    runs.map(_.text).mkString shouldBe "Ein hier."
    runs.filter(run => ReviewMarks.changeIds.exists(run.marks.get(_).isDefined)) shouldBe empty
    new ReviewPane(session).overview.isEmpty shouldBe true
  }
