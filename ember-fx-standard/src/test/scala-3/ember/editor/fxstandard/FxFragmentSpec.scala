package ember.editor.fxstandard

import ember.editor.core.*
import ember.editor.fx.*
import javafx.scene.{Group, Scene}
import javafx.scene.text.{Text, TextFlow}
import javafx.stage.Stage
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

/** A text block split into fragments, as a page view will split a paragraph at a page edge (XT-WL1,
  * ported from spike S-WL3): every fragment's flow lays out the whole paragraph alike, and each
  * shows a window on its lines.
  */
final class FxFragmentSpec extends AnyFlatSpec with Matchers:
  import FxFixture.*

  private def id(value: String): NodeId = NodeId(value)

  private val long: Vector[EditorNode] =
    root("p0", "p1") +: (paragraph(
      "p0",
      "t0" -> ("Ein Absatz, der über eine Seitengrenze läuft, wird zwei Fragmente: " * 4)
    ) ++ paragraph("p1", "t1" -> "Danach"))

  /** The fixture, and a stage that lays a block's mirror flows out at the width of its flow: what
    * the page view will do with them.
    */
  private final class Split extends AutoCloseable:
    val f: FxFixture = new FxFixture(long, shown = true, width = 320)
    val stage: Stage = f.fx(new Stage())
    // Far below the block's own flow, as the next page would be: the content coordinates that
    // `FxPositionMap.origin` gives the mirrors put them there.
    private val holder = f.fx {
      val group = new Group()
      group.setTranslateY(2000)
      group
    }
    f.fx(stage.setScene(new Scene(new Group(holder), 400, 800)))

    def block: FxTextBlock = f.view.textBlock(id("p0")).get

    /** Splits the block and lays its mirrors out. */
    def split(starts: Int*): Vector[FxTextFragment] =
      val parts = f.fx {
        val parts = block.split(starts.toVector)
        holder.getChildren.setAll(parts.drop(1).map(_.flow).asJava)
        parts.drop(1).foreach(_.flow.setPrefWidth(block.flow.getWidth))
        parts
      }
      settle()
      parts

    def settle(): Unit =
      f.settle()
      f.fx {
        holder.applyCss()
        holder.layout()
        holder.getChildren.asScala.foreach { case flow: TextFlow =>
          flow.resize(flow.getPrefWidth, flow.prefHeight(flow.getPrefWidth))
          flow.layout()
        }
      }

    def close(): Unit =
      f.fx(stage.close())
      f.dispose()

  private def using[A](body: Split => A): A =
    val split = new Split
    try body(split)
    finally split.close()

  private def texts(flow: TextFlow): String =
    flow.getChildren.asScala.collect { case text: Text => text.getText }.mkString

  "A block" should "be one fragment that shows it whole until it is split" in using { s =>
    s.f.fx {
      val only = s.block.fragments
      only.length shouldBe 1
      only.head.isWhole shouldBe true
      only.head.range shouldBe (0, s.block.length)
      only.head.allLines.length should be >= 4
    }
  }

  "A split block" should "show the same lines in every fragment, each through its own window" in
    using { s =>
      val all   = s.f.fx(s.block.fragments.head.allLines)
      val parts = s.split(2)
      s.f.fx {
        parts.map(_.fromLine) shouldBe Vector(0, 2)
        parts.map(_.toLine) shouldBe Vector(Some(2), None)
        texts(parts(1).flow) shouldBe texts(s.block.flow)
        parts(1).allLines.map(line => (line.start, line.end)) shouldBe
          all.map(line => (line.start, line.end))
        parts(0).lines shouldBe all.take(2)
        parts(1).lines.map(_.start) shouldBe all.drop(2).map(_.start)
        parts(0).range shouldBe (0, all(1).end)
        parts(1).range shouldBe (all(2).start, s.block.length)
        parts(1).top shouldBe all(2).top
      }
    }

  it should "draw an index where two fragments meet in either, by the caret's affinity" in using {
    s =>
      val parts = s.split(2)
      s.f.fx {
        val edge = parts(1).range._1
        s.block.fragmentAt(edge, atLineEnd = true).index shouldBe 0
        s.block.fragmentAt(edge, atLineEnd = false).index shouldBe 1
        s.block.fragmentAt(0).index shouldBe 0
        s.block.fragmentAt(s.block.length).index shouldBe 1
        val location = FxLocation(id("p0"), edge)
        s.f.view.positions.fragmentOf(location, atLineEnd = true).map(_.index) shouldBe Some(0)
        s.f.view.positions.fragmentOf(location).map(_.index) shouldBe Some(1)
      }
  }

  it should "draw a range only where each fragment shows it" in using { s =>
    val parts = s.split(2)
    s.f.fx {
      val edge = parts(1).range._1
      parts(0).rangeShape(0, edge) should not be empty
      parts(1).rangeShape(0, edge) shouldBe empty
      parts(0).rangeShape(edge, s.block.length) shouldBe empty
      parts(1).rangeShape(edge, s.block.length) should not be empty
    }
  }

  it should "hit a point above or below its lines on its first or last line" in using { s =>
    val parts = s.split(2)
    s.f.fx {
      val first      = parts(1).lines.head
      val (index, _) = parts(1).hit(first.left + 1, first.top - 50)
      index should (be >= first.start and be <= first.end)
    }
  }

  it should "keep its mirrors in step with the text, and be one fragment again when asked" in
    using { s =>
      s.split(2)
      s.f.edit(_.spliceText(id("t0"), 0, 0, "Neu: "): Unit)
      s.settle()
      s.f.fx {
        texts(s.block.fragments(1).flow) shouldBe texts(s.block.flow)
        s.block.split(Vector.empty).length shouldBe 1
        s.block.fragments.head.isWhole shouldBe true
      }
    }

  it should "give the fragment nearest to a height" in using { s =>
    val parts = s.split(2)
    s.f.fx {
      val positions = s.f.view.positions
      val origin    = positions.origin(parts(1))
      positions.nearestFragment(s.block, origin.getY + parts(1).top + 1).index shouldBe 1
      positions.nearestFragment(s.block, positions.origin(parts(0)).getY).index shouldBe 0
    }
  }
