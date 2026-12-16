package ember.editor.decoration

import ember.editor.core.*
import ember.editor.richtext.StandardMarks
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.util.Random

/** Decorations stay on their text through edits (WL4's mapping test, docs/WORD-LEVEL-PLAN.md, 9).
  */
final class DecorationMappingSpec extends AnyFlatSpec with Matchers:
  import DecorationFixture.*

  private val style = DecorationStyle.SearchMatch

  private def shown(session: EditorSession, source: ManualDecorations): Vector[String] =
    covered(current(source), session.document)

  private var layers = Map.empty[ManualDecorations, DecorationLayer]

  private def current(source: ManualDecorations): DecorationSet = layers(source).setOf(source)

  private def open(session: EditorSession, decorations: Decoration*): ManualDecorations =
    val source = new ManualDecorations
    val layer  = DecorationLayer.attach(session)
    layer.add(source): Unit
    source.set(DecorationSet.of(id("root"), decorations.toVector))
    layers += source -> layer
    source

  "An inline decoration" should "move with text typed before it" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t0"), 6, 10, style))
    edit(session)(_.spliceText(id("t0"), 0, 0, "the "))
    shown(session, source) shouldBe Vector("beta")
  }

  it should "stay where it is when text is typed after it" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t0"), 6, 10, style))
    edit(session)(_.spliceText(id("t0"), 16, 0, "!"))
    shown(session, source) shouldBe Vector("beta")
  }

  it should "not grow at either end" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t0"), 6, 10, style))
    edit(session)(_.spliceText(id("t0"), 10, 0, "s"))
    edit(session)(_.spliceText(id("t0"), 6, 0, "x"))
    shown(session, source) shouldBe Vector("beta")
    session.document.node(id("t0")).collect { case t: TextNode => t.text } shouldBe
      Some("alpha xbetas gamma")
  }

  it should "take in text typed inside it" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t0"), 6, 10, style))
    edit(session)(_.spliceText(id("t0"), 8, 0, "--"))
    shown(session, source) shouldBe Vector("be--ta")
  }

  it should "shrink when part of it is deleted and go when all of it is" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t0"), 6, 10, style))
    edit(session)(_.spliceText(id("t0"), 4, 4, ""))
    shown(session, source) shouldBe Vector("ta")
    edit(session)(_.spliceText(id("t0"), 3, 4, ""))
    shown(session, source) shouldBe Vector.empty
  }

  it should "span both runs when its run is split, and one again when they merge" in {
    // The normalisation joins equal runs again, so the second half is made strong.
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t0"), 6, 10, style))
    edit(session) { tx =>
      for
        _ <- tx.splitText(id("t0"), 8, id("t0b"))
        _ <- tx.replace(
          id("t0b"),
          TextNode(id("t0b"), "ta gamma", MarkSet.of(StandardMarks.Strong))
        )
      yield ()
    }
    val split = current(source).inline.head
    split.from.node shouldBe id("t0")
    split.to.node shouldBe id("t0b")
    shown(session, source) shouldBe Vector("beta")
    edit(session) { tx =>
      for
        _ <- tx.replace(id("t0b"), TextNode(id("t0b"), "ta gamma"))
        _ <- tx.mergeText(id("t0"), id("t0b"))
      yield ()
    }
    shown(session, source) shouldBe Vector("beta")
    current(source).inline.head.to.node shouldBe id("t0")
  }

  it should "go with its run when the run is removed" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t2"), 0, 3, style))
    edit(session)(_.remove(id("t2")))
    current(source).isEmpty shouldBe true
  }

  "A decoration across runs" should "be cut at the runs" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.inline(id("t1"), 2, id("t2"), 3, style))
    val cut     = current(source).segments(session.document)
    cut(id("t1")).map(segment => segment.start -> segment.end) shouldBe Vector(2 -> 6)
    cut(id("t2")).map(segment => segment.start -> segment.end) shouldBe Vector(0 -> 3)
    shown(session, source) shouldBe Vector("lta eps")
  }

  "A node decoration" should "go with its node" in {
    val session = DecorationFixture.open()
    val source  = open(session, Decoration.Block(id("p1"), style))
    edit(session)(_.spliceText(id("t0"), 0, 0, "x"))
    current(source).blocks.map(_.node) shouldBe Vector(id("p1"))
    edit(session)(_.remove(id("p1")))
    current(source).isEmpty shouldBe true
  }

  "Random edits" should "keep every decoration on exactly the text it covered" in {
    // A model of the run: each character, and whether it is inside the decoration. Text typed at the
    // decoration's edges stays outside, text typed between two of its characters comes inside.
    (1 to 40).foreach { seed =>
      val random  = new Random(seed)
      val session = DecorationFixture.open()
      val text    = "alpha beta gamma"
      val start   = random.nextInt(text.length - 1)
      val end     = start + 1 + random.nextInt(text.length - start - 1)
      val source  = open(session, Decoration.inline(id("t0"), start, end, style))
      var model   = text.indices.map(index => (text(index), index >= start && index < end)).toVector
      (1 to 30).foreach { _ =>
        val length = model.length
        if length > 0 && random.nextBoolean() then
          val from  = random.nextInt(length)
          val count = 1 + random.nextInt(math.min(3, length - from))
          edit(session)(_.spliceText(id("t0"), from, count, ""))
          model = model.patch(from, Nil, count)
        else
          val at       = random.nextInt(length + 1)
          val inserted = random.alphanumeric.take(1 + random.nextInt(3)).mkString
          edit(session)(_.spliceText(id("t0"), at, 0, inserted))
          val inside = at > 0 && at < length && model(at - 1)._2 && model(at)._2
          model = model.patch(at, inserted.map(_ -> inside), 0)
        val expected = model.filter(_._2).map(_._1).mkString
        withClue(s"seed $seed: ") {
          shown(session, source) shouldBe (if expected.isEmpty then Vector.empty
                                           else Vector(expected))
        }
      }
    }
  }
