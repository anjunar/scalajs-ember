package ember.editor.autocorrect

import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.{FormatCommands, Language, LanguageTag, VerticalPosition}
import ember.editor.history.{History, HistoryCommands}
import ember.editor.link.LinkNode
import ember.editor.list.{ListItemNode, ListNode}
import ember.editor.review.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Autocorrect (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL238 to D-WL240): the rules on text, and in
  * a session each correction a step of its own after the typing, which undo takes back alone.
  */
final class AutoCorrectSpec extends AnyFlatSpec with Matchers:

  private val alice = Author("alice", "Alice Example", "AE")

  private def open(
      settings: AutoCorrectSettings = AutoCorrectSettings(),
      review: Boolean = false
  ): EditorSession =
    // With the review, as an application has it: no lists and links while changes are tracked.
    val restructure: DocumentRead => Boolean =
      if review then document => !TrackChangesNode.isOn(document) else _ => true
    openWith(new AutoCorrect(settings, restructure), review)

  private def openWith(autoCorrect: AutoCorrect, review: Boolean = false): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val reviewing =
      if review then
        Vector(
          Review.addition(
            ReviewSettings(
              authors = AuthorProvider.fixed(alice),
              clock = ReviewClock.fixed(Timestamp(1_800_000_000_000L))
            )
          )
        )
      else Vector.empty
    val profile    = new DocumentProfile(additions = reviewing :+ autoCorrect.addition)
    val extensions = profile.extensions(generator) ++ Vector(new History()) ++
      (if review then Vector(new ClipboardExtension(generator)) else Vector.empty)
    val resolved = ExtensionResolver
      .resolve(extensions)
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val document = profile
      .emptyDocument(resolved.schema, generator)
      .fold(errors => fail(errors.toString), identity)
    val session = EditorSession
      .create(document, resolved, resolved.sessionConfig(errorSink = error => fail(error.render)))
      .fold(error => fail(error.toString), identity)
    val first = session.document.childrenOf(session.document.rootId).head
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session

  private def typed(session: EditorSession, text: String): EditorSession =
    text.foreach { character =>
      val outcome =
        if character == '\n' then session.dispatch(RichText.InsertParagraph)
        else session.dispatch(RichText.InsertText, character.toString)
      outcome.fold(error => fail(error.render), identity)
    }
    session

  private def paragraphs(document: DocumentRead): Vector[String] =
    document
      .subtreeOf(document.rootId)
      .flatMap(document.node)
      .collect { case block: (ParagraphNode | HeadingNode) => block.id }
      .map(block =>
        document
          .subtreeOf(block)
          .flatMap(document.node)
          .collect { case run: TextNode => run.text }
          .mkString
      )
      .toVector

  // Text typed from here on is German: the default template's language is English.
  private def german(session: EditorSession): EditorSession =
    session
      .dispatch(FormatCommands.SetMark, Language(LanguageTag("de-DE")))
      .fold(error => fail(error.render), identity)
    session

  private def text(session: EditorSession): String = paragraphs(session.document).mkString("\n")

  private def undo(session: EditorSession): Unit =
    session.dispatch(HistoryCommands.Undo, ()).fold(error => fail(error.render), identity)

  private val words = AutoCorrectSettings(
    entries = AutoCorrectSettings.symbols :+ AutoCorrectEntry("teh", "the")
  )

  "Autocorrect" should "replace a word as it ends, a step that undo takes back alone" in {
    val session = typed(open(words), "I saw teh cat")
    text(session) shouldBe "I saw the cat"
    // Undo takes back the correction and keeps the typing, as Word does.
    val back = open(words)
    typed(back, "I saw teh ")
    text(back) shouldBe "I saw the "
    undo(back)
    text(back) shouldBe "I saw teh "
    // Typing goes on where it was.
    typed(back, "cat")
    text(back) shouldBe "I saw teh cat"
  }

  it should "carry a capital over, and replace symbols as Word does" in {
    text(typed(open(words), "Teh end. TEH END")) shouldBe "The end. THE END"
    text(typed(open(words), "(c) 2026 Moment... a --> b :)")) shouldBe "© 2026 Moment… a → b ☺"
    // An entry with a letter must not follow one: a German gender ending stays.
    text(typed(open(words), "Student(e)n")) shouldBe "Student(e)n"
  }

  it should "capitalize sentences, past abbreviations, initials and numbers" in {
    text(typed(open(), "hallo welt. das ist z.B. gut. am 3. mai sagte J. smith: ok? ja! ")) shouldBe
      "Hallo welt. Das ist z.B. gut. Am 3. mai sagte J. smith: ok? Ja! "
    text(typed(open(), "HAllo IDs und CDs. iPhone ")) shouldBe "Hallo IDs und CDs. iPhone "
    text(typed(open(AutoCorrectSettings(sentenceCapitals = false)), "hallo. welt ")) shouldBe
      "hallo. welt "
  }

  it should "make quotes smart as the language writes them" in {
    text(typed(german(open()), "\"Hallo\", sagte er's 'leise'.")) shouldBe
      "„Hallo“, sagte er’s ‚leise‘."
    text(typed(open(), "\"Hello\", it's 'quiet'.")) shouldBe "“Hello”, it’s ‘quiet’."
    // Undo gives the straight quote back.
    val session = typed(open(), "\"")
    text(session) shouldBe "“"
    undo(session)
    text(session) shouldBe "\""
  }

  it should "set dashes, fractions and English ordinals" in {
    text(typed(open(), "a - b und c -- d und e--f 1/2 ")) shouldBe "A – b und c – d und e—f ½ "
    val session = typed(open(), "the 1st and 22nd, not 11st ")
    text(session) shouldBe "The 1st and 22nd, not 11st "
    val raised = session.document
      .subtreeOf(session.document.rootId)
      .flatMap(session.document.node)
      .collect { case run: TextNode if run.marks.contains(VerticalPosition.markId) => run.text }
    raised.toVector shouldBe Vector("st", "nd")
    val german = typed(this.german(open()), "der 1st ")
    german.document
      .subtreeOf(german.document.rootId)
      .flatMap(german.document.node)
      .exists {
        case run: TextNode => run.marks.contains(VerticalPosition.markId)
        case _             => false
      } shouldBe false
  }

  it should "make a list of a marker and a space at a paragraph's start" in {
    val session = typed(open(), "* erster\nzweiter ")
    text(session) shouldBe "Erster\nZweiter "
    val document = session.document
    val items    = document.subtreeOf(document.rootId).flatMap(document.node).collect {
      case item: ListItemNode => item
    }
    items should have size 2
    // Undo gives the marker back.
    val back = typed(open(), "1. ")
    back.document
      .subtreeOf(back.document.rootId)
      .flatMap(back.document.node)
      .exists(
        _.isInstanceOf[ListNode]
      ) shouldBe true
    undo(back)
    text(back) shouldBe "1. "
  }

  it should "make links of Internet and e-mail addresses" in {
    val session = typed(open(), "Siehe www.example.com, oder an a.b@example.org. Danke ")
    val links   = session.document
      .subtreeOf(session.document.rootId)
      .flatMap(session.document.node)
      .collect { case link: LinkNode => link.target.url.value }
    links.toVector shouldBe Vector("http://www.example.com", "mailto:a.b@example.org")
    text(session) shouldBe "Siehe www.example.com, oder an a.b@example.org. Danke "
  }

  it should "correct at Enter, and leave the caret in the new paragraph" in {
    val session = typed(open(words), "teh\nok")
    text(session) shouldBe "The\nok"
  }

  it should "track its corrections where changes are tracked" in {
    val session = open(words, review = true)
    session.dispatch(ReviewCommands.SetTracking, true).fold(e => fail(e.render), identity)
    typed(session, "Ein teh Satz")
    text(session) shouldBe "Ein the Satz"
    session.dispatch(ReviewCommands.AcceptAll, ()).fold(e => fail(e.render), identity)
    text(session) shouldBe "Ein the Satz"
    // No list and no link while changes are tracked: the review could not record them (D-WL240).
    val more = open(words, review = true)
    more.dispatch(ReviewCommands.SetTracking, true).fold(e => fail(e.render), identity)
    typed(more, "* Punkt mit www.example.com ")
    text(more) shouldBe "* Punkt mit www.example.com "
    more.document.subtreeOf(more.document.rootId).flatMap(more.document.node).exists {
      case _: ListNode | _: LinkNode => true
      case _                         => false
    } shouldBe false
    // Without tracking they come.
    more.dispatch(ReviewCommands.SetTracking, false).fold(e => fail(e.render), identity)
    typed(more, "und www.example.org ")
    more.document
      .subtreeOf(more.document.rootId)
      .flatMap(more.document.node)
      .exists(
        _.isInstanceOf[LinkNode]
      ) shouldBe true
  }

  it should "do nothing that is switched off" in {
    val off = AutoCorrectSettings(
      replace = false,
      twoInitialCapitals = false,
      sentenceCapitals = false,
      cellCapitals = false,
      quotes = false,
      dashes = false,
      fractions = false,
      ordinals = false,
      lists = false,
      links = false
    )
    val input = "* (c) HAllo \"x\" a - b 1/2 www.example.com teh. ende"
    text(typed(open(off), input)) shouldBe input
  }

  "Entries" should "go to lines and back" in {
    val entries =
      Vector(AutoCorrectEntry("(c)", "©"), AutoCorrectEntry("mfg", "Mit freundlichen Grüßen"))
    AutoCorrectSettings.parse(AutoCorrectSettings.render(entries)) shouldBe entries
    AutoCorrectSettings.parse("a b\n\nnone\na c\r\n x  y z ") shouldBe
      Vector(AutoCorrectEntry("a", "c"), AutoCorrectEntry("x", "y z"))
  }

  "The options dialog" should "show the options and set them for every editor" in {
    val autoCorrect = new AutoCorrect(words)
    val session     = openWith(autoCorrect)
    val group       = new AutoCorrectAddition(autoCorrect)
      .groups(session, ember.editor.actions.ActionText.German, () => false)
      .head
    group.label shouldBe "Dokumentprüfung"
    val dialog = group.items.collect { case dialog: ember.editor.toolbar.ToolbarDialog =>
      dialog
    }.head
    dialog.label shouldBe "AutoKorrektur-Optionen"
    // Open in a read-only editor too: the options are the application's.
    dialog.state().enabled shouldBe true
    val form   = dialog.form().fold(error => fail(error.message), identity)
    val fields = form.sections.flatMap(_.fields).map(field => field.key -> field.value).toMap
    fields("smart-quotes") shouldBe "true"
    fields("entries").linesIterator.toVector should contain("teh the")
    form.submit(
      Map("smart-quotes" -> "false", "entries" -> "mfg Mit freundlichen Grüßen", "exceptions" -> "")
    ) shouldBe Right(())
    autoCorrect.settings.quotes shouldBe false
    autoCorrect.settings.entries shouldBe Vector(AutoCorrectEntry("mfg", "Mit freundlichen Grüßen"))
    autoCorrect.settings.exceptions shouldBe empty
    autoCorrect.settings.sentenceCapitals shouldBe true
    // The editor types with the new options.
    text(typed(session, "\"mfg\" ")) shouldBe "\"Mit freundlichen Grüßen\" "
  }
