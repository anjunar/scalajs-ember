package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import javafx.scene.Parent
import javafx.scene.input.KeyCode
import javafx.scene.layout.Region
import javafx.scene.text.{Text, TextFlow}
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** Lists, quotes and tables across pages (docs/WORD-LEVEL-PLAN.md, 5.7.5, F-WL3-5): the first part
  * shows the container itself, every later part a mirror of it in which the container's text blocks
  * stand as their own mirror flows; a table breaks between rows and repeats its header rows as
  * copies. Caret, hit, typing and selection work in every part, and the pages equal a fresh layout.
  */
final class FxPageContainerSpec extends AnyFunSuite:

  import FxPageContainerSpec.*
  import FxPageFixture.*

  test("a list longer than a page shows itself on the first page and a mirror on the next") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.list(80)))) { f =>
      val list  = f.fx(container(f))
      val parts = f.fx(f.column.layout.pagesOf(list))
      assert(parts.length >= 2, parts)
      f.fx {
        val first  = f.column.boxOf(list, 0).get
        val second = f.column.boxOf(list, 1).get
        assert(first.node eq f.editor.view.viewFor(list).get.node)
        assert(second.node.isInstanceOf[FxContainerMirror])
        // The mirror stands like the list: its markers are there, numbered on.
        val labels = texts(second.node)
        assert(labels.exists(_.matches("""\d+\.""")), labels.take(10))
        assert(linesInBodies(f, list).isEmpty, linesInBodies(f, list))
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("an item on the next page is a mirror flow there: caret, typing and a click find it") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.list(80)))) { f =>
      val list           = f.fx(container(f))
      val (block, page)  = f.fx(laterBlock(f, list))
      val blockFragments = f.fx(f.block(block).fragments)
      assert(blockFragments.head.isEmpty, "the block's own flow shows none of its lines")
      assert(!blockFragments(1).isEmpty)
      f.caretAt(block, 3)
      assert(f.caretPage == page)
      f.typeText("XYZ")
      assert(f.text(block).contains("XYZ"))
      f.fx {
        val shown = f.block(block).fragments.filterNot(_.isEmpty)
        assert(shown.forall(fragment => FxPageCheck.shown(fragment.flow).contains("XYZ")))
      }
      assert(f.sound().isEmpty, f.sound())
      // A click on the mirror puts the caret where it shows.
      f.caretAt(block, 0)
      val at = f.scenePoint(block, 5)
      f.click(at)
      assert(f.caret == Some((block, 5)), f.caret)
      assert(f.caretPage == page)
    }
  }

  test("a list item's paragraph across the edge is split over the list's parts") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.list(80)))) { f =>
      val list = f.fx(container(f))
      f.fx {
        val split = FxPageColumn
          .textBlocksIn(f.editor.view.viewFor(list).get.asInstanceOf[FxContainerView])
          .filter(block => block.fragments.count(!_.isEmpty) > 1)
        // A paragraph lies across the edge or the edge falls between two items: both hold.
        split.foreach { block =>
          val shown = block.fragments.filterNot(_.isEmpty)
          assert(shown.tail.forall(_.fromLine > 0))
          assert(shown.map(_.fromLine) == shown.map(_.fromLine).sorted.distinct)
        }
        assert(split.nonEmpty || f.column.layout.pagesOf(list).length > 1)
      }
      // Enter at the end of the last item before the edge, then Backspace: sound each time.
      val (block, page) = f.fx(laterBlock(f, list))
      val before        = f.fx {
        val document = f.editor.session.document
        val blocks   = FxPageColumn.textBlocksIn(
          f.editor.view.viewFor(list).get.asInstanceOf[FxContainerView]
        )
        blocks(blocks.indexWhere(_.nodeId == block) - 1).nodeId
      }
      f.caretAt(before, f.text(before).length)
      f.key(KeyCode.ENTER)
      assert(f.sound().isEmpty, f.sound())
      f.typeText("Neu")
      assert(f.sound().isEmpty, f.sound())
      f.key(KeyCode.Z, shortcut = true)
      f.key(KeyCode.Z, shortcut = true)
      assert(f.sound().isEmpty, f.sound())
      assert(page >= 1)
    }
  }

  test("a selection across a list's edge is drawn on both pages") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.list(80)))) { f =>
      val list          = f.fx(container(f))
      val (block, page) = f.fx(laterBlock(f, list))
      val first         = f.fx {
        FxPageColumn
          .textBlocksIn(f.editor.view.viewFor(list).get.asInstanceOf[FxContainerView])
          .find(_.fragments.forall(fragment => !fragment.isEmpty || fragment.index > 0))
          .get
          .nodeId
      }
      f.select((first, 2), (block, 4))
      val rows = f.fx(FxPageGeometrySpec.rectangles(f.editor.view.selectionElements))
      val tops = rows.map(r => f.fx(f.column.pageIndexAt((r._2 + r._4) / 2))).distinct
      assert(tops.contains(page) && tops.exists(_ < page), tops)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a table breaks between rows and repeats its header row as a copy on the next page") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.table(60)))) { f =>
      val table = f.fx(container(f))
      val parts = f.fx(f.column.layout.pages.flatMap(_.fragments.filter(_.block == table)))
      assert(parts.length >= 2, parts)
      assert(parts.tail.forall(_.header > 0), parts.map(_.header))
      f.fx {
        val second = f.column.boxOf(table, 1).get
        assert(second.header.isDefined)
        val head = texts(second.header.get)
        assert(head.contains("Spalte 1") && head.contains("Spalte 3"), head)
        // The rows of the part stand where the table puts them: the same column edges.
        val real   = cellLefts(f.editor.view.viewFor(table).get.node)
        val mirror = cellLefts(second.node)
        assert(mirror.nonEmpty && mirror.forall(real.contains), (real, mirror))
        assert(linesInBodies(f, table, 12).isEmpty, linesInBodies(f, table, 12))
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test(
    "a row taller than what is left of a page breaks across it between lines of its cells (WL9)"
  ) {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.table(60)))) { f =>
      val table = f.fx(container(f))
      // The last cell on the table's first page: its row grows by many lines.
      val (block, first) = f.fx {
        val first  = f.column.layout.pagesOf(table).head
        val blocks = FxPageColumn.textBlocksIn(
          f.editor.view.viewFor(table).get.asInstanceOf[FxContainerView]
        )
        // A block of a later part has an empty first fragment.
        (blocks.filter(_.fragments.length == 1).last.nodeId, first)
      }
      f.caretAt(block, f.text(block).length)
      f.dispatch(
        ember.editor.richtext.RichText.InsertText,
        " Ein Satz, der die Zeile wachsen lässt." * 12
      )
      f.settle()
      f.fx {
        val shown = f.block(block).fragments.filterNot(_.isEmpty)
        assert(shown.length == 2, f.block(block).fragments.map(_.lines.length))
        val pages = shown.map { fragment =>
          f.column.pageIndexAt(f.editor.view.positions.origin(fragment).getY + fragment.top + 1)
        }
        assert(pages == Vector(first, first + 1), pages)
        assert(linesInBodies(f, table, 12).isEmpty, linesInBodies(f, table, 12))
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("in a cell a page cuts, the caret keys go on in the cell's text over the cut (F-WL10-1)") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.table(60)))) { f =>
      val table          = f.fx(container(f))
      val (block, first) = f.fx {
        val first  = f.column.layout.pagesOf(table).head
        val blocks = FxPageColumn.textBlocksIn(
          f.editor.view.viewFor(table).get.asInstanceOf[FxContainerView]
        )
        (blocks.filter(_.fragments.length == 1).last.nodeId, first)
      }
      f.caretAt(block, f.text(block).length)
      f.dispatch(
        ember.editor.richtext.RichText.InsertText,
        " Ein Satz, der die Zeile wachsen lässt." * 12
      )
      f.settle()
      val edge = f.range(block, 1)._1
      assert(edge > 40 && edge < f.text(block).length - 40, edge)
      // Right and Left: one character at a time, from the first page to the next and back.
      f.caretAt(block, edge - 1)
      assert(f.caretPage == first)
      f.key(KeyCode.RIGHT)
      f.key(KeyCode.RIGHT)
      assert(f.caret.contains((block, edge + 1)))
      assert(f.caretPage == first + 1)
      f.key(KeyCode.LEFT)
      f.key(KeyCode.LEFT)
      assert(f.caret.contains((block, edge - 1)))
      assert(f.caretPage == first)
      // Down from the cell's lowest line on the first page: its top line on the next; Up back.
      f.caretAt(block, edge - 8)
      f.key(KeyCode.DOWN)
      val down = f.caret.get
      assert(down._1 == block && down._2 >= edge && down._2 < edge + 60, down)
      assert(f.caretPage == first + 1)
      f.key(KeyCode.UP)
      assert(f.caret.exists((at, offset) => at == block && offset < edge && offset > edge - 60))
      assert(f.caretPage == first)
      f.typeText("Q")
      assert(f.text(block).contains("Q"))
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a cell on the next page is typed in there; a click on the header copy goes to the header") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.table(60)))) { f =>
      val table         = f.fx(container(f))
      val (block, page) = f.fx(laterBlock(f, table))
      f.caretAt(block, 2)
      assert(f.caretPage == page)
      f.typeText("Q")
      assert(f.text(block).contains("Q"))
      assert(f.sound().isEmpty, f.sound())
      // The header copy: a click there finds the real header row on the table's first page.
      val (x, y) = f.fx {
        val box    = f.column.boxOf(table, 1).get
        val corner = FxPageColumn.offsetIn(box, f.editor.view.content)
        val scene  = f.editor.view.content.localToScene(corner.getX + 40, corner.getY + 8)
        (scene.getX, scene.getY)
      }
      f.click((x, y))
      val header = f.fx {
        FxPageColumn
          .textBlocksIn(f.editor.view.viewFor(table).get.asInstanceOf[FxContainerView])
          .head
          .nodeId
      }
      assert(f.caret.map(_._1) == Some(header), f.caret)
      assert(f.caretPage == f.fx(f.column.layout.pagesOf(table).head))
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a row on the next page is highlighted there, a selected table on each of its pages") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.table(60)))) { f =>
      val table         = f.fx(container(f))
      val (block, page) = f.fx(laterBlock(f, table))
      val row           = f.fx(
        f.editor.session.document.parentOf(block).flatMap(f.editor.session.document.parentOf).get
      )
      def pagesOfHighlight(): Vector[Int] = f.fx {
        FxPageGeometrySpec
          .rectangles(f.editor.view.highlightElements)
          .map(r => f.column.pageIndexAt((r._2 + r._4) / 2))
          .distinct
      }
      f.fx(f.editor.session.update(_.select(NodeSelection(Set(row))): Unit))
      f.settle()
      assert(pagesOfHighlight() == Vector(page))
      f.fx(f.editor.session.update(_.select(NodeSelection(Set(table))): Unit))
      f.settle()
      assert(pagesOfHighlight() == f.fx(f.column.layout.pagesOf(table)))
    }
  }

  test("a quote across an edge draws its rule on both pages") {
    using(new FxPageFixture(0, content = Some(FxContainerDocument.quote(30)))) { f =>
      val quote = f.fx(container(f))
      f.fx {
        val parts = f.column.layout.pagesOf(quote)
        assert(parts.length >= 2, parts)
        val real   = f.editor.view.viewFor(quote).get.node.asInstanceOf[Region]
        val mirror = f.column.boxOf(quote, 1).get.node.asInstanceOf[Region]
        assert(real.getBorder != null)
        assert(mirror.getBorder == real.getBorder)
        assert(linesInBodies(f, quote).isEmpty, linesInBodies(f, quote))
      }
      val (block, page) = f.fx(laterBlock(f, quote))
      f.caretAt(block, 1)
      assert(f.caretPage == page)
      f.key(KeyCode.ENTER)
      f.key(KeyCode.BACK_SPACE)
      assert(f.sound().isEmpty, f.sound())
    }
  }

object FxPageContainerSpec:

  /** The document's container: the root's second block. */
  def container(f: FxPageFixture): NodeId =
    val document = f.editor.session.document
    document.childrenOf(document.rootId)(1)

  /** A text block of a container whose lines all stand on a later page than the container's first
    * part, and that page.
    */
  def laterBlock(f: FxPageFixture, container: NodeId): (NodeId, Int) =
    val pages = f.column.layout.pagesOf(container)
    FxPageColumn
      .textBlocksIn(f.editor.view.viewFor(container).get.asInstanceOf[FxContainerView])
      .collectFirst {
        case block if block.fragments.length > 1 && block.fragments.head.isEmpty =>
          val part = block.fragments.indexWhere(!_.isEmpty)
          (block.nodeId, pages(math.min(part, pages.length - 1)))
      }
      .getOrElse(sys.error("no block on a later page"))

  /** The texts a node shows: its `Text`s and labels, in order. */
  def texts(node: javafx.scene.Node): Vector[String] = node match
    case label: javafx.scene.control.Labeled => Vector(label.getText)
    case text: Text                          => Vector(text.getText)
    case flow: TextFlow                      =>
      Vector(flow.getChildren.asScala.collect { case t: Text => t.getText }.mkString)
    case parent: Parent => parent.getChildrenUnmodifiable.asScala.toVector.flatMap(texts)
    case _              => Vector.empty

  /** The left edges of the cells of a table's rows, in the table's coordinates. */
  def cellLefts(table: javafx.scene.Node): Set[Double] =
    def rows(node: javafx.scene.Node): Vector[Parent] = node match
      case parent: Parent =>
        parent.getChildrenUnmodifiable.asScala.toVector.collect { case row: Parent => row }
      case _ => Vector.empty
    rows(table).flatMap(row => rows(row).map(_.getLayoutX)).toSet

  /** Every line a container's blocks show in its later parts stands in its page's body below the
    * repeated header; the first of each part at the top of that, or `padding` below it in a cell.
    */
  def linesInBodies(f: FxPageFixture, container: NodeId, padding: Double = 1): Option[String] =
    val column = f.column
    val parts  = column.layout.pages.zipWithIndex.flatMap { (page, index) =>
      page.fragments.filter(p => p.block == container && p.part > 0).map(p => (p, index))
    }
    val blocks = FxPageColumn.textBlocksIn(
      f.editor.view.viewFor(container).get.asInstanceOf[FxContainerView]
    )
    parts.iterator
      .map { (part, index) =>
        val geometry = column.layout.pages(index).geometry
        val top      = column.pageTop(index) + geometry.top + part.top + part.header
        val bottom   = column.pageTop(index) + geometry.top + part.bottom
        val lines    = blocks.flatMap(_.fragments.filterNot(_.isEmpty)).flatMap { fragment =>
          val at = f.editor.view.positions.origin(fragment)
          Option
            .when(column.pageIndexAt(at.getY + fragment.top + 1) == index)(
              fragment.lines.map(line => (at.getY + line.top, at.getY + line.bottom))
            )
            .getOrElse(Vector.empty)
        }
        if lines.isEmpty then Some(s"part ${part.part}: no line on page ${index + 1}")
        else if lines.exists((a, b) => a < top - 1 || b > bottom + 1) then
          Some(s"part ${part.part}: a line outside $top..$bottom: ${lines.take(3)}")
        else if lines.map(_._1).min > top + padding then
          Some(s"part ${part.part}: first line at ${lines.map(_._1).min}, the body begins at $top")
        else None
      }
      .collectFirst { case Some(problem) => problem }
