package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.document.{BlockLook, DocumentLook, DocumentSample, EdgeLook, RunLook}
import ember.editor.format.{FormatMarkResolver, TabAlign}
import ember.editor.fx.*
import javafx.scene.layout.{Region, VBox}
import javafx.scene.paint.Color as FxColor
import javafx.scene.text.TextAlignment
import org.scalatest.BeforeAndAfterAll
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters.*

/** JavaFX against [[DocumentLook]], the look both views must show (WL2: a document formatted on one
  * platform shows the same formatting on the other). `document.spec.mjs` in `ember-integration`
  * holds the browser's computed styles against the same look, on the same [[DocumentSample]].
  */
final class FxDocumentLookSpec extends AnyFlatSpec with Matchers with BeforeAndAfterAll:

  private def near(what: String, actual: Double, expected: Double, tolerance: Double = 0.5) =
    withClue(s"$what: $actual against $expected: ") {
      math.abs(actual - expected) should be <= tolerance
    }

  private def rgb(color: FxColor): Int =
    (math.round(color.getRed * 255).toInt << 16) |
      (math.round(color.getGreen * 255).toInt << 8) |
      math.round(color.getBlue * 255).toInt

  private def width(edge: Option[EdgeLook]): Double = edge.fold(0.0)(_.width)

  private var made: Option[FxDocumentFixture] = None

  private lazy val f: FxDocumentFixture =
    val fixture = new FxDocumentFixture(DocumentSample.body)
    made = Some(fixture)
    fixture
  private val resolver = FormatMarkResolver()

  // Only a fixture that was made: where there is no JavaFX toolkit (CI without a display) every
  // test is cancelled, and making one here would abort the suite.
  override def afterAll(): Unit = made.foreach(_.dispose())

  private def document: DocumentRead = f.session.document

  private def blockLook(id: NodeId): BlockLook =
    DocumentLook.block(document, id, resolver.contextOf(document))

  private def runs(block: NodeId): Vector[TextNode] =
    document.childrenOf(block).flatMap(document.node).collect { case run: TextNode => run }

  /** Where the column's text starts, in the scene: the root's padding. */
  private lazy val column: Double = f.fx {
    val center = f.frame("center")
    center.localToScene(0, 0).getX - Option(VBox.getMargin(center)).fold(0.0)(_.getLeft)
  }

  "Every block of the sample" should "stand where the look puts it, with its border and shading" in {
    DocumentSample.blocks.foreach { id =>
      val look  = blockLook(id)
      val name  = id.value
      val frame = f.frame(name).asInstanceOf[Region]
      val flow  = f.flow(name)
      f.fx {
        withClue(s"$name: ") {
          flow.getTextAlignment shouldBe (look.align match
            case "center"  => TextAlignment.CENTER
            case "right"   => TextAlignment.RIGHT
            case "justify" => TextAlignment.JUSTIFY
            case _         => TextAlignment.LEFT)
          val margin = Option(VBox.getMargin(frame)).getOrElse(javafx.geometry.Insets.EMPTY)
          near(s"$name space before", margin.getTop, look.marginTop)
          near(s"$name space after", margin.getBottom, look.marginBottom)
          // The text's edges: margin, border and padding, however JavaFX splits them up.
          val border   = Option(frame.getBorder).map(_.getStrokes.get(0).getWidths)
          val padding  = flow.getPadding
          val textLeft =
            frame.localToScene(0, 0).getX + border.fold(0.0)(_.getLeft) + padding.getLeft - column
          near(
            s"$name text start",
            textLeft,
            look.marginLeft + width(look.borderLeft) + look.paddingLeft
          )
          near(
            s"$name text end",
            margin.getRight + border.fold(0.0)(_.getRight) + padding.getRight,
            look.marginRight + width(look.borderRight) + look.paddingRight
          )
          near(s"$name border top", border.fold(0.0)(_.getTop), width(look.borderTop))
          near(s"$name border bottom", border.fold(0.0)(_.getBottom), width(look.borderBottom))
          near(s"$name border left", border.fold(0.0)(_.getLeft), width(look.borderLeft))
          look.borderTop.foreach { edge =>
            rgb(
              frame.getBorder.getStrokes.get(0).getTopStroke.asInstanceOf[FxColor]
            ) shouldBe edge.color
          }
          look.borderLeft.foreach { edge =>
            rgb(
              frame.getBorder.getStrokes.get(0).getLeftStroke.asInstanceOf[FxColor]
            ) shouldBe edge.color
          }
          Option(frame.getBackground)
            .flatMap(_.getFills.asScala.headOption)
            .map(fill => rgb(fill.getFill.asInstanceOf[FxColor])) shouldBe look.background
          // The first line starts its indent away from the text's edge (where text starts there).
          if look.align == "left" || look.align == "justify" then
            val first = flow.localToScene(f.caretX(name, 0), 0).getX - column
            near(s"$name first line", first - textLeft, look.firstLine)
        }
      }
      val lines = f.lines(name)
      if lines.length > 2 then
        near(s"$name line pitch", lines(2).top - lines(1).top, look.linePitch, 1.0)
    }
  }

  "Every run of the sample" should "show the font, colour, decoration and position the look gives it" in {
    DocumentSample.blocks.foreach { block =>
      runs(block).filter(_.text.nonEmpty).foreach { run =>
        val look: RunLook = DocumentLook.run(document, run, resolver.contextOf(document))
        val name          = s"${block.value}/${run.text.trim}"
        f.fx {
          val shown = f.block(block.value)
          val text  = shown.textOf(run.id).get
          val style = shown.styleOf(run.id).get
          val font  = text.getFont
          withClue(s"$name: ") {
            font.getFamily shouldBe look.family
            val size = look.script match
              case "baseline" => look.size
              case _          => look.size * 2 / 3
            near(s"$name size", font.getSize, size, 0.01)
            (font.getStyle.toLowerCase.contains("bold")) shouldBe look.bold
            (font.getStyle.toLowerCase.contains("italic")) shouldBe look.italic
            rgb(text.getFill.asInstanceOf[FxColor]) shouldBe look.color
            text.isStrikethrough shouldBe look.strike
            style.background.map(rgb) shouldBe look.background
            val underline = style.decoration
              .map(_.stroke.toString.toLowerCase)
              .orElse(Option.when(text.isUnderline)("single"))
            underline shouldBe look.underline
            look.underlineColor.foreach { color =>
              style.decoration.flatMap(_.color).map(rgb) shouldBe Some(color)
            }
            look.script match
              case "super" => text.getTranslateY should be < 0.0
              case "sub"   => text.getTranslateY should be > 0.0
              case _       => text.getTranslateY shouldBe 0.0
            look.caps match
              case "all"   => text.getText shouldBe run.text.toUpperCase
              case "small" => style.caps shouldBe FxCaps.Small
              case _       =>
                // The whole run, or up to its first tab where the block lays out its tabs itself.
                run.text should startWith(text.getText)
                text.getText.length should be >= run.text.takeWhile(_ != '\t').length
          }
        }
      }
    }
  }

  "The look" should "be what the browser's CSS gives too: one sample, one yardstick" in {
    // The browser half is document.spec.mjs; here only that the look is not empty of what it checks.
    val looks = DocumentSample.blocks.map(blockLook)
    looks.map(_.align).toSet shouldBe Set("left", "center", "right", "justify")
    looks.exists(_.borderTop.nonEmpty) shouldBe true
    looks.exists(_.background.nonEmpty) shouldBe true
    looks.exists(_.firstLine < 0) shouldBe true
  }

  "Every tab of the sample" should "end at its stop: start, centre, end, decimal, default, hanging" in {
    DocumentSample.tabChecks.foreach { (block, checks) =>
      val name = block.value
      val text = runs(block).map(_.text).mkString
      val tabs = text.indices.filter(text(_) == '\t').toVector
      withClue(s"$name: ") { tabs.length shouldBe checks.length }
      // In the column's coordinates, as the stops count.
      def x(index: Int): Double = f.fx {
        f.flow(name).localToScene(f.caretX(name, index), 0).getX - column
      }
      checks.zipWithIndex.foreach { (check, k) =>
        val start = tabs(k) + 1
        val end   = tabs.lift(k + 1).getOrElse(text.length)
        val shown = check.align match
          case TabAlign.Center  => (x(start) + x(end)) / 2
          case TabAlign.End     => x(end)
          case TabAlign.Decimal =>
            x(start + text.substring(start, end).indexWhere(c => c == '.' || c == ','))
          case _ => x(start)
        near(s"$name, tab ${k + 1} (${check.align})", shown, check.position, 1.0)
      }
    }
  }
