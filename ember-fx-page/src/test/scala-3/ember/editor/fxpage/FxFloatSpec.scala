package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.image.{ImageCommands, ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.richtext.ParagraphNode
import ember.editor.section.{FloatAlign, FloatAxis, FloatFrom, FloatWrap, Floating, LineNumbering, PageSetupChange, SectionCommands}
import org.scalatest.funsuite.AnyFunSuite

/** Floating pictures in the JavaFX page view (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9): a picture
  * stands on its page where the composer placed it, its stand-in in the line of no size; a picture
  * the text wraps keeps the text above and below it, one in front of the text or behind it leaves
  * the text where it was.
  */
final class FxFloatSpec extends AnyFunSuite:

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

  private def float(f: FxPageFixture, run: NodeId, wrap: FloatWrap): Unit =
    f.fx(
      f.editor.session.update(_.select(RangeSelection.caret(Point.textBefore(run, 0)))): Unit
    )
    f.settle()
    f.dispatch(
      ImageCommands.InsertImage,
      ImageNode(
        NodeId(s"float-$wrap"),
        MediaReference(MediaUrlPolicy.default.parse("media/a.png").toOption.get, None),
        "Bild",
        None,
        PositivePixels.parse(120),
        PositivePixels.parse(80),
        FormatSet.of(
          Floating(
            FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
            FloatAxis(FloatFrom.Paragraph),
            wrap
          )
        )
      )
    )
    f.settle()

  // The top of a block's first part on its page.
  private def top(f: FxPageFixture, block: NodeId): Double =
    f.fx(f.column.boxOf(block, 0).get.top)

  test("a picture the text wraps stands at the end of the margin; the text keeps below it") {
    using(new FxPageFixture(1)) { f =>
      val (paragraph, run) = firstParagraph(f)
      val before           = top(f, paragraph)
      float(f, run, FloatWrap.TopAndBottom)
      val (low, high) = f.fx(f.column.page(0).pictureNodes)
      assert(low.isEmpty)
      assert(high.length == 1)
      f.fx {
        val page   = f.column.layout.pages.head.geometry
        val bounds = high.head.getBoundsInParent
        assert(math.abs(bounds.getMinX - (page.start + page.bodyWidth - 120)) < 0.5, s"$bounds")
        assert(math.abs(bounds.getMinY - before) < 1, s"$bounds against $before")
        assert(math.abs(bounds.getWidth - 120) < 0.5 && math.abs(bounds.getHeight - 80) < 0.5)
        // The stand-in in the line has no size.
        val standIn = FxPageColumn.floatingIn(f.editor.view.textBlock(paragraph).get.node)
        assert(standIn.map(_.image) == Vector(NodeId("float-TopAndBottom")))
        assert(standIn.head.getLayoutBounds.getWidth == 0)
      }
      assert(top(f, paragraph) >= before + 80 - 0.5, s"${top(f, paragraph)} against $before")
      assert(f.sound().isEmpty, f.sound())
      f.fx(f.editor.history.undo()): Unit
      f.settle()
      assert(f.fx(f.column.page(0).pictureNodes) == (Vector.empty, Vector.empty))
      assert(math.abs(top(f, paragraph) - before) < 0.5)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a picture behind the text or in front of it leaves the text where it was") {
    for wrap <- Vector(FloatWrap.Behind, FloatWrap.InFront) do
      using(new FxPageFixture(1)) { f =>
        val (paragraph, run) = firstParagraph(f)
        val before           = top(f, paragraph)
        float(f, run, wrap)
        val (low, high) = f.fx(f.column.page(0).pictureNodes)
        if wrap == FloatWrap.Behind then assert(low.length == 1 && high.isEmpty)
        else assert(low.isEmpty && high.length == 1)
        assert(math.abs(top(f, paragraph) - before) < 0.5)
        assert(f.sound().isEmpty, f.sound())
      }
  }

  test("the flow view keeps a floating picture in its line") {
    using(new FxPageFixture(1)) { f =>
      val (paragraph, run) = firstParagraph(f)
      float(f, run, FloatWrap.Square)
      f.fx(f.editor.show(paged = false))
      f.settle()
      f.fx {
        assert(FxPageColumn.floatingIn(f.editor.view.textBlock(paragraph).get.node).isEmpty)
      }
    }
  }

  test("a paragraph with a floating picture keeps a line number for each of its lines") {
    using(new FxPageFixture(1)) { f =>
      val (_, run) = firstParagraph(f)
      float(f, run, FloatWrap.Square)
      f.dispatch(SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(LineNumbering())))
      f.settle()
      val tops = f.fx {
        f.column
          .page(0)
          .chromeNodes
          .collect {
            case text: javafx.scene.text.Text
                if text.getStyleClass.contains("ember-fx-line-number") =>
              text.getBoundsInParent.getMinY
          }
          .sorted
      }
      assert(tops.length > 3, s"$tops")
      // One number a line: no step between two numbers is three lines high, as one for many lines
      // would be, but the one over the picture's band of 80 px, which no line stands in.
      val steps = tops.sliding(2).map(p => p(1) - p(0)).toVector
      val usual = steps.sorted.apply(steps.length / 2)
      val over  = steps.filter(_ >= usual * 3)
      assert(over.length <= 1 && over.forall(_ < usual * 3 + 80), s"$steps")
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a picture of a line that loads after the layout moves the blocks below it (F-WL11-2)") {
    // A large picture shown small, so that it loads after the first layout: the line has its
    // stand-in first, the picture's height then.
    val folder = java.nio.file.Files.createTempDirectory("ember-fx-page")
    val file   = folder.resolve("late.png")
    val source =
      new java.awt.image.BufferedImage(2400, 1600, java.awt.image.BufferedImage.TYPE_INT_RGB)
    val pen = source.createGraphics()
    pen.setColor(java.awt.Color.ORANGE)
    pen.fillRect(0, 0, 2400, 1600)
    pen.dispose()
    javax.imageio.ImageIO.write(source, "png", file.toFile)
    val url = file.toUri.toString
    try
      using(new FxPageFixture(1)) { f =>
        val (paragraph, run) = firstParagraph(f)
        val next             = f.fx {
          val body = f.editor.session.document.childrenOf(f.editor.session.document.rootId)
          body(body.indexOf(paragraph) + 1)
        }
        f.fx(
          f.editor.session.update(_.select(RangeSelection.caret(Point.textBefore(run, 0)))): Unit
        )
        f.dispatch(
          ImageCommands.InsertImage,
          ImageNode(
            NodeId("late"),
            MediaReference(MediaUrlPolicy(schemes = Set("file")).parse(url).toOption.get, None),
            "Bild",
            None,
            PositivePixels.parse(240),
            PositivePixels.parse(160)
          )
        )
        f.settle()
        val until = System.currentTimeMillis + 10000
        while !f.fx(f.editor.view.options.images(url).exists(_.getProgress >= 1.0)) &&
          System.currentTimeMillis < until
        do Thread.sleep(20)
        f.settle()
        f.fx {
          def shown(block: NodeId) =
            val box = f.column.boxOf(block, 0).get
            box.localToScene(box.getBoundsInLocal)
          val picture = shown(paragraph)
          val below   = shown(next)
          assert(picture.getHeight >= 160, s"$picture")
          assert(below.getMinY >= picture.getMaxY - 0.5, s"$below against $picture")
        }
        assert(f.sound().isEmpty, f.sound())
      }
    finally
      java.nio.file.Files.deleteIfExists(file)
      java.nio.file.Files.deleteIfExists(folder)
  }
