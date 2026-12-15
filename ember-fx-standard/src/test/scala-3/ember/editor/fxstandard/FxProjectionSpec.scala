package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.richtext.*
import javafx.collections.ListChangeListener
import javafx.scene.Node
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.lang.ref.WeakReference
import scala.jdk.CollectionConverters.*

/** Ember's projection test cases (`projection.spec.mjs` in the browser suite) against the JavaFX
  * view, on the JavaFX thread: the same intents, with JavaFX nodes where the browser has DOM nodes.
  */
final class FxProjectionSpec extends AnyFlatSpec with Matchers {

  private def fixture(): FxFixture = new FxFixture(FxFixture.twoParagraphs)

  private def rootChildren(fixture: FxFixture): Vector[Node] =
    fixture.fx(fixture.view.rootView.get.children.asScala.toVector)

  "The JavaFX document view" should "show one TextFlow per paragraph, and no view per run" in {
    val f = fixture()
    try
      rootChildren(f) shouldBe Vector(f.flow("p0"), f.flow("p1"))
      f.shownText("p0") shouldBe "Hallo"
      f.shownText("p1") shouldBe "Welt"
      f.view.size shouldBe 3
      f.view.viewFor(NodeId("t0")) shouldBe None
    finally f.dispose()
  }

  it should "keep model and view in step" in {
    val f = fixture()
    try
      f.edit { tx =>
        tx.spliceText(NodeId("t0"), 5, 0, " du"): Unit
        tx.spliceText(NodeId("t1"), 0, 4, "Erde"): Unit
      }
      f.shownText("p0") shouldBe "Hallo du"
      f.shownText("p1") shouldBe "Erde"
      f.fx(f.view.accessibleText) shouldBe "Hallo du\nErde"
    finally f.dispose()
  }

  "A text edit" should "keep the run's Text node" in {
    val f = fixture()
    try
      val before = f.texts("p0")
      f.edit(_.spliceText(NodeId("t0"), 5, 0, "!"): Unit)
      val after = f.texts("p0")
      after.length shouldBe 1
      (after.head eq before.head) shouldBe true
      after.head.getText shouldBe "Hallo!"
    finally f.dispose()
  }

  it should "write once, into the text, and leave the flow's children alone" in {
    val f = fixture()
    try
      val text    = f.texts("p0").head
      var writes  = 0
      var changes = 0
      f.fx {
        text.textProperty.addListener((_, _, _) => writes += 1)
        f.flow("p0")
          .getChildren
          .addListener((_: ListChangeListener.Change[? <: Node]) => changes += 1)
      }
      f.edit(_.spliceText(NodeId("t0"), 0, 0, ">"): Unit)
      writes shouldBe 1
      changes shouldBe 0
    finally f.dispose()
  }

  it should "leave the neighbour paragraph untouched" in {
    val f = fixture()
    try
      val neighbour = f.block("p1")
      val renders   = neighbour.renderCount
      val text      = f.texts("p1").head
      var writes    = 0
      f.fx(text.textProperty.addListener((_, _, _) => writes += 1))
      f.edit(_.spliceText(NodeId("t0"), 0, 0, ">"): Unit)
      neighbour.renderCount shouldBe renders
      writes shouldBe 0
      (f.block("p1") eq neighbour) shouldBe true
    finally f.dispose()
  }

  it should "write nothing for an equal value" in {
    val f = fixture()
    try
      val text   = f.texts("p0").head
      var writes = 0
      f.fx(text.textProperty.addListener((_, _, _) => writes += 1))
      f.edit(tx => tx.replace(NodeId("t0"), TextNode(NodeId("t0"), "Hallo")): Unit)
      writes shouldBe 0
      f.shownText("p0") shouldBe "Hallo"
    finally f.dispose()
  }

  "Structure" should "move the same TextFlow when a paragraph moves" in {
    val f = fixture()
    try
      val flow = f.flow("p1")
      f.edit { tx =>
        tx.insert(NodeId("root"), 0, QuoteNode(NodeId("q"), Vector.empty)): Unit
        tx.move(NodeId("p1"), NodeId("q"), 0): Unit
      }
      (f.flow("p1") eq flow) shouldBe true
      val quote = f.view.viewFor(NodeId("q")).get.asInstanceOf[FxBlocks]
      f.fx(quote.children.asScala.toVector) shouldBe Vector(flow)
      rootChildren(f) shouldBe Vector(quote.node, f.flow("p0"))
    finally f.dispose()
  }

  it should "take a removed node out of the scene graph" in {
    val f = fixture()
    try
      val flow = f.flow("p1")
      f.edit(_.remove(NodeId("p1")): Unit)
      rootChildren(f) shouldBe Vector(f.flow("p0"))
      f.fx(flow.getParent) shouldBe null
      f.view.viewFor(NodeId("p1")) shouldBe None
    finally f.dispose()
  }

  it should "order siblings in document order" in {
    val f = fixture()
    try
      f.edit(_.move(NodeId("p1"), NodeId("root"), 0): Unit)
      rootChildren(f) shouldBe Vector(f.flow("p1"), f.flow("p0"))
      f.fx(f.view.accessibleText) shouldBe "Welt\nHallo"
    finally f.dispose()
  }

  it should "give each run its own Text, styled by its marks" in {
    val f = fixture()
    try
      f.edit(
        _.insert(
          NodeId("p0"),
          1,
          TextNode(NodeId("t9"), " fett", MarkSet.of(StandardMarks.Strong))
        ): Unit
      )
      val texts = f.texts("p0")
      texts.map(_.getText) shouldBe Vector("Hallo", " fett")
      f.fx(texts(1).getFont.getStyle.toLowerCase) should include("bold")
      f.fx(texts(0).getFont.getStyle.toLowerCase) should not include "bold"
    finally f.dispose()
  }

  "Commit and projection" should "report the projected revision once the views show it" in {
    val f = fixture()
    try
      var seen: Option[(Long, String)] = None
      f.fx(
        f.view.onProjected(revision => seen = Some((revision.value, f.block("p0").plainText))): Unit
      )
      f.edit(_.spliceText(NodeId("t0"), 5, 0, "?"): Unit)
      seen shouldBe Some((f.session.state.revision.value, "Hallo?"))
      f.view.projectedRevision shouldBe f.session.state.revision
    finally f.dispose()
  }

  it should "hold nothing after dispose" in {
    var f    = fixture()
    val view = new WeakReference(f.view)
    val flow = new WeakReference(f.flow("p0"))
    f.dispose()
    f.view.isDisposed shouldBe true
    f = null
    FxTestRuntime.assertCollectable(view, flow)
  }
}
