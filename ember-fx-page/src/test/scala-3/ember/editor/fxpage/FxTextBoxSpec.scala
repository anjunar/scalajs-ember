package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.richtext.{ParagraphNode, RichText}
import ember.editor.section.*
import javafx.scene.{Node, Parent}
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** Text boxes in the JavaFX page view (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9; D-WL226): a floating
  * text box stands on its page where the composer placed it, its story in it, edited there; its
  * stand-in in the line has no size. The flow view shows it as a framed box of its text.
  */
final class FxTextBoxSpec extends AnyFunSuite:

  import FxPageFixture.*

  // The first paragraph of the body and its first run.
  private def firstParagraph(f: FxPageFixture): (NodeId, NodeId) = f.fx {
    val document = f.editor.session.document
    val id       = document
      .childrenOf(document.rootId)
      .find(id => document.node(id).exists(_.isInstanceOf[ParagraphNode]))
      .get
    (id, document.childrenOf(id).head)
  }

  private def box(f: FxPageFixture, run: NodeId, wrap: FloatWrap): Unit =
    f.fx(
      f.editor.session.update(_.select(RangeSelection.caret(Point.textBefore(run, 0)))): Unit
    )
    f.settle()
    f.dispatch(
      SectionCommands.InsertTextBox,
      TextBoxInsert(
        Length.pixels(200),
        Length.pixels(90),
        Some(
          Floating(
            FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
            FloatAxis(FloatFrom.Paragraph),
            wrap
          )
        )
      )
    )
    f.settle()

  private def top(f: FxPageFixture, block: NodeId): Double =
    f.fx(f.column.boxOf(block, 0).get.top)

  private def under(node: Node, ancestor: Node): Boolean =
    Iterator.iterate(node)(_.getParent).takeWhile(_ != null).exists(_ eq ancestor)

  private def all(node: Node): Iterator[Node] = Iterator.single(node) ++ (node match
    case parent: Parent => parent.getChildrenUnmodifiable.asScala.iterator.flatMap(all)
    case _              => Iterator.empty)

  test(
    "a text box stands at the end of the margin with its text, the text below it, and a point in it is in its text"
  ) {
    using(new FxPageFixture(1)) { f =>
      val (paragraph, run) = firstParagraph(f)
      val before           = top(f, paragraph)
      box(f, run, FloatWrap.TopAndBottom)
      f.dispatch(RichText.InsertText, "Im Kasten")
      f.settle()
      f.fx {
        val document = f.editor.session.document
        val shown    = f.column.textBoxes
        assert(shown.length == 1, shown)
        val (id, at, placed) = shown.head
        assert(at == 0)
        val page = f.column.layout.pages.head.geometry
        assert(math.abs(placed.x - (page.start + page.bodyWidth - 200)) < 0.5, s"$placed")
        assert(math.abs(placed.y - before) < 1, s"$placed against $before")
        val (low, high) = f.column.page(0).pictureNodes
        assert(low.isEmpty && high.length == 1)
        val bounds = high.head.getBoundsInParent
        assert(
          math.abs(bounds.getWidth - 200) < 1 && math.abs(bounds.getHeight - 90) < 1,
          s"$bounds"
        )
        val inner = document.childrenOf(id).head
        assert(FxTextBoxes.textOf(document, id) == "Im Kasten")
        assert(under(f.editor.view.textBlock(inner).get.node, high.head))
        // The stand-in in the line has no size.
        val anchors = all(f.editor.view.textBlock(paragraph).get.node).collect {
          case a: FxTextBoxAnchor => a
        }.toVector
        assert(anchors.map(_.box) == Vector(id))
        assert(anchors.head.getLayoutBounds.getWidth == 0)
        // A point in the box is in its text.
        val sheet    = f.column.page(0)
        val fragment =
          f.column.fragmentNear(sheet.getLayoutX + placed.x + 30, sheet.getLayoutY + placed.y + 12)
        assert(fragment.map(_.block.nodeId).contains(inner), fragment)
      }
      assert(top(f, paragraph) >= before + 90 - 0.5, s"${top(f, paragraph)} against $before")
      assert(f.sound().isEmpty, f.sound())
      f.fx(f.editor.history.undo()): Unit
      f.fx(f.editor.history.undo()): Unit
      f.settle()
      assert(f.fx(f.column.textBoxes).isEmpty)
      assert(f.fx(f.column.page(0).pictureNodes) == (Vector.empty, Vector.empty))
      assert(math.abs(top(f, paragraph) - before) < 0.5)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("the flow view shows a text box as a framed box of its text in its line") {
    using(new FxPageFixture(1)) { f =>
      val (paragraph, run) = firstParagraph(f)
      box(f, run, FloatWrap.Square)
      f.dispatch(RichText.InsertText, "Im Kasten")
      f.settle()
      f.fx(f.editor.show(paged = false))
      f.settle()
      f.fx {
        val labels = all(f.editor.view.textBlock(paragraph).get.node).collect {
          case l: FxTextBoxLabel => l
        }.toVector
        assert(labels.map(_.value) == Vector("Im Kasten"))
        assert(math.abs(labels.head.getWidth - 200) < 1)
      }
    }
  }
