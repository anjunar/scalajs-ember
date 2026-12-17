package ember.editor.fxdecoration

import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.fx.FxPositionMap
import ember.editor.fxstandard.FxFixture
import javafx.scene.shape.Path
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** The JavaFX painter: backgrounds over the range, lines over the underline rectangles, nodes as
  * rectangles, moved with the text and gone when the decorations go.
  */
final class FxDecorationsSpec extends AnyFlatSpec with Matchers:
  import FxFixture.*

  private def id(value: String): NodeId = NodeId(value)

  private def open(): (FxFixture, ManualDecorations, FxDecorations) =
    val fixture = new FxFixture(
      Vector(root("p0", "p1")) ++ paragraph("p0", "t0" -> "alpha beta gamma") ++
        paragraph("p1", "t1" -> "delta"),
      shown = true
    )
    val source  = new ManualDecorations
    val painter = fixture.fx {
      val layer = DecorationLayer.attach(fixture.session)
      layer.add(source): Unit
      FxDecorations.attach(layer, fixture.view)
    }
    fixture.settle()
    (fixture, source, painter)

  private def set(fixture: FxFixture, source: ManualDecorations, decorations: Decoration*): Unit =
    fixture.fx(source.set(DecorationSet.of(id("root"), decorations.toVector)))
    fixture.settle()

  private def paths(fixture: FxFixture, painter: FxDecorations): Vector[Path] =
    fixture.fx(painter.drawn.collect { case path: Path => path })

  private def bounds(fixture: FxFixture, path: Path): (Double, Double, Double, Double) =
    fixture.fx {
      val box = path.getBoundsInParent
      (box.getMinX, box.getMinY, box.getMaxX, box.getMaxY)
    }

  "A background" should "cover the range's shape" in {
    val (fixture, source, painter) = open()
    try
      set(fixture, source, Decoration.inline(id("t0"), 6, 10, DecorationStyle.SearchMatch))
      val drawn = paths(fixture, painter)
      drawn should have size 1
      val expected = fixture.fx {
        val fragment = fixture.block("p0").fragments.head
        val origin   = fixture.view.positions.origin(fragment)
        val shape    =
          new Path(FxPositionMap.translate(fragment.rangeShape(6, 10), origin.getX, origin.getY)*)
        shape.setStroke(null)
        shape.setFill(javafx.scene.paint.Color.BLACK)
        val box = shape.getBoundsInLocal
        (box.getMinX, box.getMinY, box.getMaxX, box.getMaxY)
      }
      bounds(fixture, drawn.head) shouldBe expected
    finally fixture.dispose()
  }

  it should "move with text typed before it" in {
    val (fixture, source, painter) = open()
    try
      set(fixture, source, Decoration.inline(id("t0"), 6, 10, DecorationStyle.SearchMatch))
      val before = bounds(fixture, paths(fixture, painter).head)
      fixture.edit(_.spliceText(id("t0"), 0, 0, "the "): Unit)
      fixture.settle()
      val after = bounds(fixture, paths(fixture, painter).head)
      after._1 should be > before._1
      (after._3 - after._1) shouldBe (before._3 - before._1) +- 0.5
    finally fixture.dispose()
  }

  "A wavy underline" should "be drawn under the word" in {
    val (fixture, source, painter) = open()
    try
      set(fixture, source, Decoration.inline(id("t0"), 6, 10, DecorationStyle.Spelling))
      val drawn = paths(fixture, painter)
      drawn should not be empty
      val (left, top, right, _) = bounds(fixture, drawn.head)
      val word                  = fixture.fx {
        val fragment = fixture.block("p0").fragments.head
        val origin   = fixture.view.positions.origin(fragment)
        val word     = new Path(fragment.rangeShape(6, 10)*)
        word.setStroke(null)
        word.setFill(javafx.scene.paint.Color.BLACK)
        val box = word.getBoundsInLocal
        (box.getMinX + origin.getX, box.getMinY + origin.getY, box.getMaxX + origin.getX)
      }
      // A stroked line reaches half its width beyond its ends.
      left shouldBe word._1 +- 2.0
      right shouldBe word._3 +- 2.0
      top should be > word._2
    finally fixture.dispose()
  }

  "A node decoration" should "be a rectangle over the node" in {
    val (fixture, source, painter) = open()
    try
      set(fixture, source, Decoration.Block(id("p1"), DecorationStyle.TableSelection))
      val drawn = paths(fixture, painter)
      drawn should have size 1
      val expected = fixture.fx {
        val box = fixture.view.positions.boundsOf(id("p1")).get
        (box.getMinX, box.getMinY, box.getMaxX, box.getMaxY)
      }
      bounds(fixture, drawn.head) shouldBe expected
    finally fixture.dispose()
  }

  "A margin item" should "be a bar beside its anchor, or what the application draws for its key" in {
    val (fixture, source, painter) = open()
    try
      set(fixture, source, Decoration.Margin(id("p1"), WidgetKey("bar")))
      val bars = fixture.fx(painter.drawn.collect { case bar: javafx.scene.shape.Rectangle => bar })
      bars should have size 1
      val (anchor, bar) = fixture.fx {
        val box = fixture.view.positions.boundsOf(id("p1")).get
        val got = bars.head.getBoundsInParent
        ((box.getMinX, box.getMinY, box.getMaxY), (got.getMaxX, got.getMinY, got.getMaxY))
      }
      bar._1 should be <= anchor._1
      bar._2 shouldBe anchor._2 +- 0.5
      bar._3 shouldBe anchor._3 +- 0.5
      fixture.fx(
        painter.drawMargins((key, bounds) =>
          Option.when(key.value == "other")(
            new javafx.scene.shape.Circle(bounds.getMinX, bounds.getMinY, 2)
          )
        )
      )
      fixture.settle()
      fixture.fx(painter.drawn) shouldBe empty
      set(fixture, source, Decoration.Margin(id("p0"), WidgetKey("other")))
      fixture.fx(painter.drawn.collect { case circle: javafx.scene.shape.Circle =>
        circle
      }) should have size 1
    finally fixture.dispose()
  }

  "Clearing the decorations" should "take the paths away" in {
    val (fixture, source, painter) = open()
    try
      set(fixture, source, Decoration.inline(id("t0"), 0, 5, DecorationStyle.SearchMatch))
      paths(fixture, painter) should have size 1
      fixture.fx(source.clear())
      fixture.settle()
      paths(fixture, painter) shouldBe empty
      set(fixture, source, Decoration.inline(id("t0"), 0, 5, DecorationStyle.SearchMatch))
      fixture.fx(painter.dispose())
      paths(fixture, painter) shouldBe empty
    finally fixture.dispose()
  }
