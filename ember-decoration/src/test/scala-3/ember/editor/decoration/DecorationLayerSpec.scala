package ember.editor.decoration

import ember.editor.core.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.collection.mutable

/** The layer asks its sources at every commit with their sets carried, and tells the painters. */
final class DecorationLayerSpec extends AnyFlatSpec with Matchers:
  import DecorationFixture.*

  private val style = DecorationStyle.SearchMatch

  /** Records what it is asked and answers with what it was given, plus a decoration per commit. */
  private final class Recording extends DecorationSource:
    val asked = mutable.ArrayBuffer.empty[(Revision, Option[Revision], DecorationSet)]
    def decorations(
        state: EditorState,
        previous: DecorationSet,
        commit: Option[Commit]
    ): DecorationSet =
      asked += ((state.revision, commit.map(_.current.revision), previous))
      if commit.isEmpty && previous.isEmpty then
        DecorationSet.of(id("root"), Vector(Decoration.inline(id("t0"), 0, 5, style)))
      else previous

  "Adding a source" should "ask it once, outside a commit" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    val source  = new Recording
    layer.add(source): Unit
    source.asked.map(_._2) shouldBe Vector(None)
    covered(layer.current, session.document) shouldBe Vector("alpha")
  }

  "A commit" should "hand every source its set carried through the commit" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    val source  = new Recording
    layer.add(source): Unit
    edit(session)(_.spliceText(id("t0"), 0, 0, ">> "))
    val (revision, commit, previous) = source.asked.last
    commit shouldBe Some(revision)
    covered(previous, session.document) shouldBe Vector("alpha")
    previous.inline.head.from.utf16Offset shouldBe 3
    layer.revision shouldBe session.state.revision
  }

  it should "tell the painters only when a set changed" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    val source  = new Recording
    layer.add(source): Unit
    var told = 0
    layer.onChange(_ => told += 1): Unit
    edit(session)(_.spliceText(id("t0"), 16, 0, "!"))
    told shouldBe 0
    edit(session)(_.spliceText(id("t0"), 0, 0, "!"))
    told shouldBe 1
  }

  "A refresh before the layer heard of a commit" should "carry the sets first, and once" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    val manual  = new ManualDecorations
    // Subscribed before the layer: hears of each commit first, and refreshes the layer.
    var early = Option.empty[DecorationSet]
    session.onCommit(_ =>
      early.foreach(set => manual.set(set))
      early = None
    ): Unit
    val late = DecorationLayer.attach(session)
    late.add(manual): Unit
    manual.set(DecorationSet.of(id("root"), Vector(Decoration.inline(id("t0"), 6, 10, style))))
    edit(session)(_.spliceText(id("t0"), 0, 0, "the "))
    covered(late.setOf(manual), session.document) shouldBe Vector("beta")
    // A set made for the new revision is not carried through the commit again.
    early = Some(DecorationSet.of(id("root"), Vector(Decoration.inline(id("t0"), 0, 3, style))))
    edit(session)(_.spliceText(id("t0"), 0, 0, "x"))
    covered(late.setOf(manual), session.document) shouldBe Vector("xth")
    layer.dispose()
  }

  "Removing a source" should "take its decorations away" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    val source  = new Recording
    val handle  = layer.add(source)
    layer.current.size shouldBe 1
    handle.dispose()
    layer.current.isEmpty shouldBe true
  }

  "Disposing the layer" should "tell the painters once more, with nothing" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    layer.add(new Recording): Unit
    var last = Option.empty[DecorationSet]
    layer.onChange(on => last = Some(on.current)): Unit
    layer.dispose()
    last.map(_.isEmpty) shouldBe Some(true)
    edit(session)(_.spliceText(id("t0"), 0, 0, "x"))
    layer.current.isEmpty shouldBe true
  }

  "Two sources" should "be shown together" in {
    val session = open()
    val layer   = DecorationLayer.attach(session)
    val one     = new ManualDecorations
    val two     = new ManualDecorations
    layer.add(one): Unit
    layer.add(two): Unit
    one.set(DecorationSet.of(id("p0"), Vector(Decoration.inline(id("t0"), 0, 5, style))))
    two.set(DecorationSet.of(id("p0"), Vector(Decoration.inline(id("t0"), 11, 16, style))))
    covered(layer.current, session.document).sorted shouldBe Vector("alpha", "gamma")
  }
