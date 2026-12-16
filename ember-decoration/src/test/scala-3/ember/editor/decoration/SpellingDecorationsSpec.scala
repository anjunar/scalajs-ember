package ember.editor.decoration

import ember.editor.core.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Spelling as decorations: misspelt words underlined, kept in place, checked again when edited. */
final class SpellingDecorationsSpec extends AnyFlatSpec with Matchers:
  import DecorationFixture.*

  private val english = Set("alpha", "beta", "gamma", "delta", "epsilon", "the", "a", "zeta")
  private val german  = Set("haus", "der", "die")

  private val checker = SpellChecker.ofWords(Map(None -> english, Some("de") -> german))

  private def attach(
      session: EditorSession,
      language: (DocumentRead, NodeId) => Option[String] = (_, _) => None,
      skip: (EditorNode, DocumentRead) => Boolean = (_, _) => false,
      options: SpellingOptions = SpellingOptions(),
      proofed: (DocumentRead, NodeId) => Boolean = (_, _) => true
  ): (DecorationLayer, SpellingDecorations) =
    val layer    = DecorationLayer.attach(session)
    val spelling =
      new SpellingDecorations(checker, language, skip, proofed = proofed, options = options)
    layer.add(spelling): Unit
    (layer, spelling)

  private val misspelt = Vector(
    "p0" -> Vector(TextNode(id("t0"), "alpha betta gamma")),
    "p1" -> Vector(
      TextNode(id("t1"), "delta "),
      TextNode(id("t2"), "epsilonn", MarkSet.of(StandardMarks.Strong))
    )
  )

  "A misspelt word" should "be underlined" in {
    val session    = open(misspelt)
    val (layer, _) = attach(session)
    covered(layer.current, session.document).sorted shouldBe Vector("betta", "epsilonn")
    layer.current.inline.map(_.style).distinct shouldBe Vector(DecorationStyle.Spelling)
  }

  it should "stay underlined in place when text is typed before it" in {
    val session    = open(misspelt)
    val (layer, _) = attach(session)
    edit(session)(_.spliceText(id("t0"), 0, 0, "the "))
    covered(layer.current, session.document).sorted shouldBe Vector("betta", "epsilonn")
  }

  it should "lose its line once it is corrected" in {
    val session    = open(misspelt)
    val (layer, _) = attach(session)
    edit(session)(_.spliceText(id("t0"), 9, 1, ""))
    covered(layer.current, session.document) shouldBe Vector("epsilonn")
  }

  it should "be found at a point, with suggestions" in {
    val session       = open(misspelt)
    val (_, spelling) = attach(session)
    val found         = spelling.misspeltAt(Point.textBefore(id("t0"), 8)).get
    found.word shouldBe "betta"
    spelling.suggestions(found) shouldBe Vector("beta")
    spelling.misspeltAt(Point.textBefore(id("t0"), 2)) shouldBe None
  }

  "A word typed wrong" should "be underlined after the commit" in {
    val session    = open()
    val (layer, _) = attach(session)
    layer.current.isEmpty shouldBe true
    edit(session)(_.spliceText(id("t0"), 16, 0, " omega"))
    covered(layer.current, session.document) shouldBe Vector("omega")
  }

  "A word across two runs" should "be checked as one word" in {
    val session = open(
      Vector(
        "p0" -> Vector(
          TextNode(id("a"), "gam"),
          TextNode(id("b"), "mma", MarkSet.of(StandardMarks.Strong)),
          TextNode(id("c"), " zeta")
        )
      )
    )
    val (layer, _) = attach(session)
    covered(layer.current, session.document) shouldBe Vector("gammma")
  }

  "The language of a run" should "choose the dictionary" in {
    val session    = open(Vector("p0" -> Vector(TextNode(id("t0"), "der haus beta"))))
    val (layer, _) = attach(session, language = (_, run) => Option.when(run == id("t0"))("de-DE"))
    covered(layer.current, session.document) shouldBe Vector("beta")
  }

  "A language without a dictionary" should "mark nothing" in {
    val session    = open(Vector("p0" -> Vector(TextNode(id("t0"), "qwrtz xyzzy"))))
    val (layer, _) = attach(session, language = (_, _) => Some("fr-FR"))
    layer.current.isEmpty shouldBe true
  }

  "Skipped blocks" should "not be checked" in {
    val (layer, _) = attach(open(misspelt), skip = (node, _) => node.id == id("p1"))
    layer.current.inline.map(_.from.node) shouldBe Vector(id("t0"))
  }

  "Ignore All" should "take a word's lines away and keep it unmarked" in {
    val session           = open(misspelt)
    val (layer, spelling) = attach(session)
    spelling.ignore("betta")
    covered(layer.current, session.document) shouldBe Vector("epsilonn")
    edit(session)(_.spliceText(id("t1"), 0, 0, "betta "))
    covered(layer.current, session.document) shouldBe Vector("epsilonn")
    spelling.ignored shouldBe Set("betta")
  }

  "Runs that are not proofed" should "not be marked" in {
    val session    = open(misspelt)
    val (layer, _) = attach(session, proofed = (_, run) => run != id("t2"))
    covered(layer.current, session.document) shouldBe Vector("betta")
  }

  "Words in capitals, with digits and in addresses" should "be left alone by default" in {
    val session =
      open(Vector("p0" -> Vector(TextNode(id("t0"), "NASA B2B example.com mail@hoost betta"))))
    val (layer, _) = attach(session)
    covered(layer.current, session.document) shouldBe Vector("betta")
    val (all, _) = attach(session, options = SpellingOptions(false, false, false))
    covered(all.current, session.document).toSet shouldBe
      Set("NASA", "B2B", "example", "com", "mail", "hoost", "betta")
  }

  "A budget" should "spread the blocks over several flushes" in {
    val session = open(
      (0 until 5).toVector.map(index =>
        s"p$index" -> Vector(TextNode(id(s"t$index"), s"wrong$index x"))
      )
    )
    var queued   = Vector.empty[() => Unit]
    val layer    = DecorationLayer.attach(session)
    val spelling = new SpellingDecorations(
      SpellChecker.ofWords(Map(None -> Set("x"))),
      options = SpellingOptions(ignoreDigits = false),
      schedule = run => queued :+= run,
      budget = 2
    )
    layer.add(spelling): Unit
    layer.current.isEmpty shouldBe true
    var flushes = 0
    while queued.nonEmpty do
      val next = queued.head
      queued = queued.tail
      next()
      flushes += 1
    flushes shouldBe 3
    layer.current.size shouldBe 5
  }

  "Detaching" should "take every line away" in {
    val session           = open(misspelt)
    val (layer, spelling) = attach(session)
    layer.remove(spelling)
    layer.current.isEmpty shouldBe true
    spelling.scheduler shouldBe None
  }
