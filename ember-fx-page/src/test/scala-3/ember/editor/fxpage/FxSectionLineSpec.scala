package ember.editor.fxpage

import ember.editor.fx.FxLeafView
import ember.editor.section.{SectionNode, SectionStart}
import org.scalatest.funsuite.AnyFunSuite

/** A section break in both views (5.7.1): the flow view draws a dashed line with the break's name,
  * as Word's draft view does; the page view shows no line, since its pages show the break.
  */
final class FxSectionLineSpec extends AnyFunSuite:

  import FxPageFixture.*

  test("the flow view draws a section break's line with its name; the page view none") {
    using(new FxPageFixture(3, breaks = Map(1 -> SectionStart.OddPage))) { f =>
      val marker = f.fx {
        val document = f.editor.session.document
        document
          .childrenOf(document.rootId)
          .find(id => document.node(id).exists(_.isInstanceOf[SectionNode]))
          .get
      }
      f.fx {
        val hidden = f.editor.view.viewFor(marker).get
        assert(!hidden.node.isInstanceOf[FxSectionLine])
        assert(!f.column.layout.pages.exists(_.fragments.exists(_.block == marker)))
      }
      f.show(paged = false)
      f.fx {
        f.editor.view.viewFor(marker).get match
          case leaf: FxLeafView =>
            val line = leaf.node.asInstanceOf[FxSectionLine]
            assert(line.text == "Abschnittsumbruch (Ungerade Seite)")
            assert(
              line.getHeight > 10 && line.getWidth > 300,
              s"${line.getWidth} x ${line.getHeight}"
            )
          case other => fail(s"$other")
      }
      val after = f.fx {
        val document = f.editor.session.document
        document.childrenOf(document.rootId).dropWhile(_ != marker)(1)
      }
      f.caretAt(after, 0)
      f.dispatch(ember.editor.section.SectionCommands.SetSectionStart, SectionStart.Continuous)
      f.fx {
        val line = f.editor.view.viewFor(marker).get.node.asInstanceOf[FxSectionLine]
        assert(line.text == "Abschnittsumbruch (Fortlaufend)")
      }
      f.show(paged = true)
      // A continuous section goes on on the same page, in a region of its own.
      assert(f.fx(f.column.layout.pages.head.regions.map(_.section)) == Vector(0, 1))
      assert(f.sound().isEmpty, f.sound())
    }
  }
