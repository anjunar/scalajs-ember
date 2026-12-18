package ember.editor.icons

import ember.editor.toolbar.{IconSet, IconShape}
import org.scalatest.funsuite.AnyFunSuite

/** The set that ships (docs/RIBBON-PLAN.md, 5.7). */
final class EmberIconsSpec extends AnyFunSuite:

  test("138 drawings, each one path that draws in its view box") {
    assert(EmberIcons.names.size == 138)
    EmberIcons.names.foreach { name =>
      val shape = EmberIcons.shape(name).getOrElse(fail(name))
      // A first `m` is absolute as well: SVG starts every path there.
      assert(shape.path.toLowerCase.startsWith("m") && shape.path.endsWith("Z"), name)
      assert((shape.minX, shape.minY, shape.size) == (0.0, -960.0, 960.0))
    }
  }

  test("a name it does not have is none, and an application's own set goes over it") {
    assert(EmberIcons.shape("crop_landscape").isEmpty)
    val own = new IconSet:
      def shape(name: String): Option[IconShape] =
        Option.when(name == "save" || name == "undo")(new IconShape("M0 0Z", 0, 0, 24))
    val both = own.orElse(EmberIcons)
    assert(both.shape("save").exists(_.size == 24))
    assert(both.shape("undo").exists(_.size == 24))
    assert(both.shape("redo").exists(_.size == 960))
    assert(IconSet.empty.shape("undo").isEmpty)
  }
