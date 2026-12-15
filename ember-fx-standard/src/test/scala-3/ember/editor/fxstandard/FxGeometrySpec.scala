package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.list.*
import ember.editor.richtext.*
import javafx.scene.{AccessibleAttribute, AccessibleRole}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The surface in a window: where points are drawn, what a point of the content hits, the caret and
  * selection overlay, the viewport cull with the scroll pane rules of F-FX1-8, and what assistive
  * technology is told.
  */
final class FxGeometrySpec extends AnyFlatSpec with Matchers {

  import FxFixture.*

  private def id(value: String): NodeId = NodeId(value)

  /** `root > [p0 "Hallo Welt", list > item > p1 "Eins", p2 ""]`. */
  private def nested(): FxFixture =
    new FxFixture(
      Vector(
        root("p0", "l", "p2"),
        ListNode(id("l"), Vector(id("i")), ListKind.Unordered),
        ListItemNode(id("i"), Vector(id("p1"))),
        ParagraphNode(id("p2"), Vector.empty)
      ) ++ paragraph("p0", "t0" -> "Hallo Welt") ++ paragraph("p1", "t1" -> "Eins"),
      shown = true
    )

  /** `count` paragraphs of a few lines each. */
  private def long(count: Int, cull: Boolean = true): FxFixture =
    val ids   = (0 until count).map(i => s"p$i")
    val nodes = ids.zipWithIndex.flatMap { (p, i) =>
      paragraph(
        p,
        s"t$i" -> (s"Absatz $i: " + "Ember auf JavaFX zeichnet jeden Block als TextFlow. " * 3)
      )
    }
    new FxFixture(
      root(ids*) +: nodes.toVector,
      shown = true,
      height = 500,
      options = FxViewOptions(cull = cull, blink = false, caretWhenUnfocused = true)
    )

  "The position map" should "locate model points in text blocks and back" in {
    val f = nested()
    try
      val positions = f.view.positions
      f.fx(positions.locate(Point.textBefore(id("t0"), 5))) shouldBe Some(FxLocation(id("p0"), 5))
      f.fx(positions.locate(Point.textBefore(id("t1"), 4))) shouldBe Some(FxLocation(id("p1"), 4))
      f.fx(positions.locate(Point.childrenBefore(id("p2"), 0))) shouldBe Some(
        FxLocation(id("p2"), 0)
      )
      // Between blocks: the start of the next text block, or the end of the last one.
      f.fx(positions.locate(Point.childrenBefore(id("root"), 1))) shouldBe Some(
        FxLocation(id("p1"), 0)
      )
      f.fx(positions.locate(Point.childrenBefore(id("i"), 1))) shouldBe Some(
        FxLocation(id("p1"), 4)
      )
      f.fx(positions.pointAt(FxLocation(id("p0"), 5))) shouldBe Some(Point.textBefore(id("t0"), 5))
      f.fx(positions.pointAt(FxLocation(id("p2"), 0))) shouldBe Some(
        Point.childrenBefore(id("p2"), 0)
      )
      f.fx(positions.textBlockOf(id("t1")).map(_.nodeId)) shouldBe Some(id("p1"))
    finally f.dispose()
  }

  it should "hit the index whose caret is under a point, in nested blocks too" in {
    val f = nested()
    try
      val positions = f.view.positions
      Vector(FxLocation(id("p0"), 3), FxLocation(id("p0"), 10), FxLocation(id("p1"), 2)).foreach {
        location =>
          val (x, top, bottom) =
            f.fx(FxPositionMap.caretBox(positions.caretShape(location, atLineEnd = false))).get
          f.fx(positions.hit(x + 0.5, (top + bottom) / 2)).map(_._1) shouldBe Some(location)
      }
      // Below the last block: its end.
      f.fx(positions.hit(5, 10000)).map(_._1) shouldBe Some(FxLocation(id("p2"), 0))
    finally f.dispose()
  }

  "The overlay" should "draw the caret where the selection's focus is" in {
    val f = nested()
    try
      f.select(Point.textBefore(id("t1"), 2), Point.textBefore(id("t1"), 2))
      f.settle()
      val (x, top, bottom) = f.fx(FxPositionMap.caretBox(f.view.caretElements)).get
      val item             = f.fx(f.view.positions.boundsOf(id("p1")).get)
      x should (be > item.getMinX and be < item.getMaxX)
      top should be >= item.getMinY - 0.5
      bottom should be <= item.getMaxY + 0.5
      f.fx(f.view.selectionElements) shouldBe empty
    finally f.dispose()
  }

  it should "draw an empty block's caret with a line's height" in {
    val f = nested()
    try
      f.select(Point.childrenBefore(id("p2"), 0), Point.childrenBefore(id("p2"), 0))
      f.settle()
      val (_, top, bottom) = f.fx(FxPositionMap.caretBox(f.view.caretElements)).get
      (bottom - top) should be > FxTheme.default.fontSize * 0.8
    finally f.dispose()
  }

  it should "draw a range across blocks of different containers" in {
    val f = nested()
    try
      f.select(Point.textBefore(id("t0"), 6), Point.textBefore(id("t1"), 2))
      f.settle()
      val elements = f.fx(f.view.selectionElements)
      elements should not be empty
      val ys = elements.collect { case move: javafx.scene.shape.MoveTo => move.getY }
      val p1 = f.fx(f.view.positions.boundsOf(id("p1")).get)
      ys.exists(y => y >= p1.getMinY - 1 && y <= p1.getMaxY) shouldBe true
    finally f.dispose()
  }

  it should "put the caret on the line after a trailing line break" in {
    val f = new FxFixture(
      Vector(
        root("p"),
        ParagraphNode(id("p"), Vector(id("a"), id("br"))),
        TextNode(id("a"), "Zeile"),
        BreakNode(id("br"), BreakKind.Hard)
      ),
      shown = true
    )
    try
      val first =
        f.fx(FxPositionMap.caretBox(f.view.positions.caretShape(FxLocation(id("p"), 0), false))).get
      val after =
        f.fx(FxPositionMap.caretBox(f.view.positions.caretShape(FxLocation(id("p"), 6), false))).get
      after._2 should be > first._2 + 5
    finally f.dispose()
  }

  it should "show a composition inline, outside the model" in {
    val f = nested()
    try
      f.select(Point.textBefore(id("t0"), 5), Point.textBefore(id("t0"), 5))
      f.fx(f.view.showComposition(id("p0"), Some(FxComposition(5, "かな", 2))))
      f.settle()
      f.shownText("p0") shouldBe "Halloかな Welt"
      f.fx(f.block("p0").plainText) shouldBe "Hallo Welt"
      f.fx(f.block("p0").pointAt(6)) shouldBe Point.textBefore(id("t0"), 6)
      val withComposition = f.fx(FxPositionMap.caretBox(f.view.caretElements)).get._1
      f.fx(f.view.showComposition(id("p0"), None))
      f.settle()
      f.shownText("p0") shouldBe "Hallo Welt"
      val without = f.fx(FxPositionMap.caretBox(f.view.caretElements)).get._1
      withComposition should be > without
    finally f.dispose()
  }

  "Assistive technology" should "see a text area with the document's text, selection and caret" in {
    val f = nested()
    try
      f.select(Point.textBefore(id("t0"), 6), Point.textBefore(id("t1"), 2))
      val content = f.view.content
      f.fx(content.getAccessibleRole) shouldBe AccessibleRole.TEXT_AREA
      f.fx(content.queryAccessibleAttribute(AccessibleAttribute.TEXT)) shouldBe "Hallo Welt\nEins\n"
      f.fx(content.queryAccessibleAttribute(AccessibleAttribute.SELECTION_START)) shouldBe Integer
        .valueOf(6)
      f.fx(content.queryAccessibleAttribute(AccessibleAttribute.SELECTION_END)) shouldBe Integer
        .valueOf(13)
      f.fx(content.queryAccessibleAttribute(AccessibleAttribute.CARET_OFFSET)) shouldBe Integer
        .valueOf(13)
      // A view without an input shows its session; something else edits it.
      f.fx(
        content.queryAccessibleAttribute(AccessibleAttribute.EDITABLE)
      ) shouldBe java.lang.Boolean.FALSE
      f.edit(_.spliceText(id("t1"), 4, 0, "!"): Unit)
      f.fx(
        content.queryAccessibleAttribute(AccessibleAttribute.TEXT)
      ) shouldBe "Hallo Welt\nEins!\n"
    finally f.dispose()
  }

  "The viewport cull" should "show the blocks in view and hide the far ones, wherever the pane scrolls" in {
    val f = long(2000)
    try
      Vector(0.0, 0.004, 0.37, 1.0, 0.5).foreach { position =>
        f.fx(f.view.scrollPane.setVvalue(position))
        f.settle()
        val (inView, hidden, far) = f.fx {
          val band     = f.view.visibleBand
          val root     = f.view.rootView.get
          val placed   = root.placed
          val near     = f.view.viewportCull.near(band).toSet
          val visible  = placed.filter(view => near.contains(view.nodeId))
          val hiddenIn = visible.count(!_.node.isVisible)
          val farShown = placed.count(view => view.node.isVisible) - visible.length
          (visible.length, hiddenIn, farShown)
        }
        withClue(s"at $position: ") {
          inView should be > 0
          hidden shouldBe 0
          far should be < 200
        }
      }
      // F-FX1-8: the content is exactly as tall as its blocks, not an estimate.
      f.fx(
        math.abs(
          f.view.content.getHeight - f.view.rootView.get.node.prefHeight(f.view.content.getWidth)
        )
      ) should be < 1.0
    finally f.dispose()
  }

  it should "scroll the caret into view when asked" in {
    val f = long(400)
    try
      f.select(Point.textBefore(id("t350"), 3), Point.textBefore(id("t350"), 3))
      f.fx(f.view.revealCaret())
      f.settle()
      val band      = f.fx(f.view.visibleBand)
      val (_, t, b) = f.fx(FxPositionMap.caretBox(f.view.caretElements)).get
      t should be >= band.top
      b should be <= band.bottom
    finally f.dispose()
  }

  it should "leave every block visible when switched off" in {
    val f = long(300, cull = false)
    try
      f.fx(f.view.scrollPane.setVvalue(0.5))
      f.settle()
      f.fx(f.view.rootView.get.placed.forall(_.node.isVisible)) shouldBe true
    finally f.dispose()
  }
}
