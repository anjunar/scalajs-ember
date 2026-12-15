package ember.editor.fxinput

import ember.editor.core.NodeId
import javafx.scene.{Group, Scene}
import javafx.stage.Stage
import org.scalatest.funsuite.AnyFunSuite

/** The caret geometry of a block split into fragments (XT-WL1): the lines of all its fragments are
  * the block's lines, and a place on a line is found in the fragment that shows it.
  */
final class FxFragmentGeometrySpec extends AnyFunSuite:

  import FxInputFixture.*

  private val long =
    root("p0") +: paragraph("p0", "t0" -> ("Ein Absatz über eine Seitengrenze hinweg. " * 6))

  test("a split block's lines are those of all its fragments, and a place is in its fragment") {
    editing(new FxInputFixture(long, width = 320)) { f =>
      val stage = f.fx(new Stage())
      try
        val parts = f.fx {
          val block  = f.view.textBlock(NodeId("p0")).get
          val parts  = block.split(Vector(2))
          val holder = new Group(parts.drop(1).map(_.flow)*)
          stage.setScene(new Scene(holder, 400, 800))
          parts.drop(1).foreach { part =>
            part.flow.setPrefWidth(block.flow.getWidth)
            part.flow.resize(block.flow.getWidth, part.flow.prefHeight(block.flow.getWidth))
            part.flow.layout()
          }
          parts
        }
        f.fx {
          val geometry = new FxCaretGeometry(f.view)
          val block    = f.view.textBlock(NodeId("p0")).get
          val lines    = geometry.lines(NodeId("p0"))
          assert(lines.map(_.start) == block.fragments.head.allLines.map(_.start))
          val second     = lines(2)
          val place      = geometry.placeAt(NodeId("p0"), second, 5)
          val (from, to) = parts(1).range
          assert(place.index >= from && place.index <= to, (place, from, to))
        }
      finally f.fx(stage.close())
    }
  }
