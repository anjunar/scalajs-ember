package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.field.{DatePattern, FieldCommands, FieldKind, TocNode, TocSpec}
import ember.editor.format.PageBreakBefore
import ember.editor.fx.FxContainerView
import ember.editor.note.{NoteCommands, NoteKind, NoteNode}
import ember.editor.richtext.{HeadingNode, ParagraphNode, RichText}
import ember.editor.section.{HeaderFooterRole, HeaderFooterTarget, HeaderFooterVariant, LineNumbering, PageSetupChange, SectionColumns, SectionCommands, SectionScope}
import javafx.scene.input.{MouseButton, MouseEvent}
import javafx.scene.text.TextFlow
import org.scalatest.funsuite.AnyFunSuite

import scala.jdk.CollectionConverters.*

/** Stories on pages in the JavaFX page view (docs/WORD-LEVEL-PLAN.md, 5.7.6; WL6): a footnote at
  * the foot of the page of its reference, moving with it; a header on every page with each page's
  * number, edited on any page; the notes after the body in the flow view; a table of contents with
  * the pages of its headings.
  */
final class FxStorySpec extends AnyFunSuite:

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

  private def caret(f: FxPageFixture, run: NodeId, offset: Int): Unit =
    f.fx(
      f.editor.session.update(_.select(RangeSelection.caret(Point.textBefore(run, offset))): Unit)
    )
    f.settle()

  private def footnote(f: FxPageFixture, text: String): (NodeId, NodeId, NodeId) =
    val (paragraph, run) = firstParagraph(f)
    caret(f, run, 5)
    f.dispatch(NoteCommands.InsertNote, NoteKind.Footnote)
    f.dispatch(RichText.InsertText, text)
    val (note, block) = f.fx {
      val document = f.editor.session.document
      val note     = document
        .childrenOf(paragraph)
        .find(id => document.node(id).exists(_.isInstanceOf[NoteNode]))
        .get
      (note, document.childrenOf(note).head)
    }
    (paragraph, note, block)

  private def labels(node: javafx.scene.Node): Vector[String] =
    FxPageColumn.atomLabelsIn(node).map(_.value)

  test("a footnote stands at the foot of the page of its reference, with its number") {
    using(new FxPageFixture(3)) { f =>
      val (paragraph, note, block) = footnote(f, "Eine Fußnote")
      f.fx {
        val column = f.column
        val layout = column.layout
        assert(column.notes == Vector(note))
        assert(layout.pagesOf(block) == Vector(layout.pagesOf(paragraph).head))
        val page  = layout.pages(layout.pagesOf(block).head)
        val notes = page.fragments.filter(_.block == block)
        val body  = page.fragments.filterNot(_.block == block)
        assert(notes.head.top > body.map(_.bottom).max, s"$notes under $body")
        assert(f.editor.view.textBlock(block).get.plainText == "Eine Fußnote")
        val box = column.boxOf(block, 0).get
        assert(box.marker.exists(_.asInstanceOf[javafx.scene.text.Text].getText == "1"))
        assert(labels(f.editor.view.textBlock(paragraph).get.flow) == Vector("1"))
        assert(column.page(layout.pagesOf(block).head).chromeNodes.nonEmpty, "no separator")
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a footnote moves to the next page with its reference, and is numbered in order") {
    using(new FxPageFixture(3)) { f =>
      val (paragraph, note, block) = footnote(f, "Erste")
      val before                   = f.fx(f.column.layout.pagesOf(block).head)
      f.fx {
        f.editor.session.update { tx =>
          val node = tx.document.node(paragraph).get.asInstanceOf[ParagraphNode]
          tx.replace(paragraph, node.copy(format = node.format + PageBreakBefore(true))): Unit
        }
      }
      f.settle()
      f.fx {
        val layout = f.column.layout
        assert(layout.pagesOf(block).head == before + 1)
        assert(layout.pagesOf(block).head == layout.pagesOf(paragraph).head)
      }
      // A second note before the first takes number 1; the first becomes 2.
      val (_, run) = firstParagraph(f)
      caret(f, run, 1)
      f.dispatch(NoteCommands.InsertNote, NoteKind.Footnote)
      f.dispatch(RichText.InsertText, "Zweite")
      f.fx {
        assert(labels(f.editor.view.textBlock(paragraph).get.flow) == Vector("1", "2"))
        assert(f.column.notes.last == note)
        val box = f.column.boxOf(block, 0).get
        assert(box.marker.exists(_.asInstanceOf[javafx.scene.text.Text].getText == "2"))
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  // A header with "Seite <page> von <pages>", made through the commands.
  private def pagedHeader(f: FxPageFixture): NodeId =
    val (_, run) = firstParagraph(f)
    caret(f, run, 0)
    f.dispatch(
      SectionCommands.EditHeaderFooter,
      HeaderFooterTarget(HeaderFooterRole.Header, HeaderFooterVariant.Default, 0)
    )
    f.dispatch(RichText.InsertText, "Seite ")
    f.dispatch(FieldCommands.InsertField, FieldKind.PageNumber)
    f.dispatch(RichText.InsertText, " von ")
    f.dispatch(FieldCommands.InsertField, FieldKind.PageCount)
    f.fx {
      val session = f.editor.session
      ember.editor.richtext.Flow.storyOfPoint(
        session.document,
        session.selection.collect { case range: RangeSelection => range.focus }.get
      )
    }

  // What a page's header shows: its live view's or its mirror's labels.
  private def headerLabels(f: FxPageFixture, story: NodeId, page: Int): Vector[String] = f.fx {
    val column = f.column
    val nodes  = column.page(page).chromeNodes
    if column.livePageOf(story).contains(page) then labels(column.storyView(story).get.node)
    else
      nodes
        .collectFirst { case mirror: FxContainerMirror => labels(mirror) }
        .getOrElse(Vector.empty)
  }

  test("a header shows on every page with that page's number") {
    using(new FxPageFixture(3)) { f =>
      val story = pagedHeader(f)
      val count = f.fx(f.column.pageCount)
      assert(count >= 3, s"$count pages")
      assert(f.fx(f.column.livePageOf(story)).contains(0))
      // Assistive technology reads the live header only, not its copies on the other pages.
      f.fx {
        (0 until count).foreach { page =>
          val layer = f.column.page(page).getChildrenUnmodifiable.get(0)
          val read  = layer
            .queryAccessibleAttribute(javafx.scene.AccessibleAttribute.CHILDREN)
            .asInstanceOf[java.util.List[?]]
            .asScala
          assert(read.length == (if page == 0 then 1 else 0), s"page $page: $read")
        }
      }
      (0 until count).foreach { page =>
        assert(
          headerLabels(f, story, page) == Vector((page + 1).toString, count.toString),
          s"page $page"
        )
      }
      // The header stands live while the caret is in it, faint once it is in the body.
      assert(f.fx(f.column.storyView(story).get.node.getOpacity) == 1.0)
      val (_, run) = firstParagraph(f)
      caret(f, run, 0)
      assert(f.fx(f.column.storyView(story).get.node.getOpacity) == 0.5)
      // A page break adds a page: every page shows its number of the new count.
      f.fx {
        val paragraph = firstParagraph(f)._1
        f.editor.session.update { tx =>
          val node = tx.document.node(paragraph).get.asInstanceOf[ParagraphNode]
          tx.replace(paragraph, node.copy(format = node.format + PageBreakBefore(true))): Unit
        }
      }
      f.settle()
      val more = f.fx(f.column.pageCount)
      assert(more == count + 1, s"$more pages after $count")
      (0 until more).foreach { page =>
        assert(
          headerLabels(f, story, page) == Vector((page + 1).toString, more.toString),
          s"page $page"
        )
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a date field in the body shows today's date, not only in a header") {
    using(new FxPageFixture(3)) { f =>
      val (paragraph, run) = firstParagraph(f)
      caret(f, run, 0)
      f.dispatch(FieldCommands.InsertField, FieldKind.DateTime("dd.MM.yyyy"))
      val today = java.time.LocalDate
        .now()
        .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
      assert(f.fx(labels(f.editor.view.textBlock(paragraph).get.flow)) == Vector(today))
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("the fields count the days of the week from Monday, 1, to Sunday, 7") {
    val sunday = FxPageColumn.partsOf(java.time.LocalDateTime.of(2026, 12, 20, 9, 30))
    assert(sunday.weekday == 7)
    assert(
      DatePattern.format(sunday, "dddd, d. MMMM yyyy", "de-DE") == "Sonntag, 20. Dezember 2026"
    )
    val monday = FxPageColumn.partsOf(java.time.LocalDateTime.of(2026, 12, 21, 9, 30))
    assert(DatePattern.format(monday, "dddd", "de-DE") == "Montag")
  }

  test("a double click on another page's header makes it live there; what is typed shows on all") {
    using(new FxPageFixture(3)) { f =>
      val story    = pagedHeader(f)
      val (_, run) = firstParagraph(f)
      caret(f, run, 0)
      // A double click on page 2's header: the live view moves there and takes the caret.
      val at = f.fx {
        val column = f.column
        val page   = column.page(1)
        val mirror = page.chromeNodes.collectFirst { case m: FxContainerMirror => m }.get
        val bounds = mirror.localToScene(mirror.getLayoutBounds)
        (bounds.getMinX + 3, bounds.getMinY + bounds.getHeight / 2)
      }
      f.fx {
        javafx.event.Event.fireEvent(
          f.column.pane,
          new MouseEvent(
            MouseEvent.MOUSE_PRESSED,
            at._1,
            at._2,
            at._1,
            at._2,
            MouseButton.PRIMARY,
            2,
            false,
            false,
            false,
            false,
            true,
            false,
            false,
            false,
            false,
            false,
            null
          )
        )
      }
      f.settle()
      assert(f.fx(f.column.livePageOf(story)).contains(1))
      assert(
        f.fx {
          val session = f.editor.session
          ember.editor.richtext.Flow.storyOfPoint(
            session.document,
            session.selection.collect { case range: RangeSelection => range.focus }.get
          )
        } == story
      )
      f.dispatch(RichText.InsertText, "X")
      val count = f.fx(f.column.pageCount)
      (0 until count).foreach { page =>
        val text = f.fx {
          val column = f.column
          val flows  =
            if column.livePageOf(story).contains(page) then
              column.storyView(story).get.node.lookupAll("*").asScala.collect { case t: TextFlow =>
                t
              }
            else
              column
                .page(page)
                .chromeNodes
                .collect { case m: FxContainerMirror => m }
                .flatMap(_.lookupAll("*").asScala.collect { case t: TextFlow => t })
          flows.map(FxPageCheck.shown).mkString
        }
        assert(text.contains("X"), s"page $page shows $text")
      }
      assert(headerLabels(f, story, 1).head == "2")
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a header taller than the top margin moves the body down") {
    using(new FxPageFixture(3)) { f =>
      val story = pagedHeader(f)
      val top   = f.fx(f.column.layout.pages.head.geometry.top)
      (1 to 8).foreach { _ =>
        f.dispatch(RichText.InsertParagraph, ())
        f.dispatch(RichText.InsertText, "Zeile")
      }
      val (moved, height, distance) = f.fx {
        val page = f.column.layout.pages.head
        (
          page.geometry.top,
          f.column.storyView(story).get.node.getLayoutBounds.getHeight,
          page.geometry.header
        )
      }
      assert(moved > top, s"$moved after $top")
      assert(math.abs(moved - (distance + height)) < 1.5, s"$moved, header $height from $distance")
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("the flow view lists the notes after the body, where they are edited") {
    using(new FxPageFixture(2)) { f =>
      val (_, note, block) = footnote(f, "Notiz")
      f.show(paged = false)
      f.fx {
        val root = f.editor.view.rootView.get.asInstanceOf[FxFlowRoot]
        assert(root.listed == Vector(note))
        val box = f.editor.view.viewFor(note).get.asInstanceOf[FxNoteBox]
        assert(box.labelText == "1")
        assert(box.node.getScene != null)
      }
      caret(f, f.fx(f.editor.session.document.childrenOf(block).head), 5)
      f.typeText("!")
      assert(f.fx(f.editor.view.textBlock(block).get.plainText) == "Notiz!")
      f.show(paged = true)
      assert(f.fx(f.column.notes) == Vector(note))
    }
  }

  test("a table of contents lists the headings with their pages, and follows them") {
    using(new FxPageFixture(4)) { f =>
      val (_, run) = firstParagraph(f)
      caret(f, run, 0)
      f.dispatch(FieldCommands.InsertTableOfContents, TocSpec())
      def shown(): (Vector[String], Vector[String]) = f.fx {
        val document = f.editor.session.document
        val toc      = document
          .childrenOf(document.rootId)
          .find(id => document.node(id).exists(_.isInstanceOf[TocNode]))
          .get
        val box      = f.editor.view.viewFor(toc).get.node.asInstanceOf[FxTocBox]
        val headings = document
          .childrenOf(document.rootId)
          .filter(id => document.node(id).exists(_.isInstanceOf[HeadingNode]))
        val layout = f.column.layout
        (
          box.entries.map(_.page.getOrElse("-")),
          headings.map(id => (layout.pagesOf(id).head + 1).toString)
        )
      }
      val (pages, expected) = shown()
      assert(pages.length == 4 && pages == expected, s"$pages, expected $expected")
      // A page break before the second heading moves it and the ones after it on.
      f.fx {
        val document = f.editor.session.document
        val second   = document
          .childrenOf(document.rootId)
          .filter(id => document.node(id).exists(_.isInstanceOf[HeadingNode]))(1)
        f.editor.session.update { tx =>
          val node = tx.document.node(second).get.asInstanceOf[HeadingNode]
          tx.replace(second, node.copy(format = node.format + PageBreakBefore(true))): Unit
        }
      }
      f.settle()
      val (after, wanted) = shown()
      assert(after == wanted, s"$after, expected $wanted")
      assert(after != pages, s"$after did not change")
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("an endnote follows the last block of the body, after a short line") {
    using(new FxPageFixture(2)) { f =>
      val (paragraph, run) = firstParagraph(f)
      caret(f, run, 3)
      f.dispatch(NoteCommands.InsertNote, NoteKind.Endnote)
      f.dispatch(RichText.InsertText, "Am Ende")
      f.fx {
        val document = f.editor.session.document
        val note     = document
          .childrenOf(paragraph)
          .find(id => document.node(id).exists(_.isInstanceOf[NoteNode]))
          .get
        val block  = document.childrenOf(note).head
        val layout = f.column.layout
        val last   = document.childrenOf(document.rootId).last
        val page   = layout.pagesOf(block).head
        assert(page == layout.pages.length - 1)
        val order = layout.pages(page).fragments.map(_.block)
        assert(order.indexOf(block) > order.indexOf(last), s"$order")
        assert(f.column.boxOf(block, 0).get.marker.isDefined)
        assert(f.column.page(page).chromeNodes.nonEmpty, "no line above the endnotes")
      }
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a line stands in the middle of the gap between columns where the section wants one") {
    using(new FxPageFixture(3)) { f =>
      def lines(): Vector[(Double, Double, Double, Double)] = f.fx {
        val layout = f.column.layout
        layout.pages.indices.toVector.flatMap { at =>
          f.column
            .page(at)
            .chromeNodes
            .collect { case line: javafx.scene.layout.Region => line }
            .filter(_.getStyleClass.contains("ember-fx-column-line"))
            .map(line => (line.getLayoutX, line.getLayoutY, line.getWidth, line.getHeight))
        }
      }
      def columns(separator: Boolean): Unit =
        f.dispatch(
          SectionCommands.ChangePageSetup,
          PageSetupChange(
            FormatSet.of(SectionColumns(2, separator = separator)),
            scope = SectionScope.Whole
          )
        )
      columns(separator = false)
      assert(lines().isEmpty)
      columns(separator = true)
      val drawn = lines()
      assert(drawn.length == f.fx(f.column.layout.pages.length), s"$drawn")
      f.fx {
        val page                  = f.column.layout.pages.head
        val geometry              = page.geometry
        val region                = page.regions.head
        val Vector(left, right)   = region.columns.map(_.box)
        val middle                = geometry.start + (left.x + left.width + right.x) / 2
        val (x, y, width, height) = drawn.head
        assert(math.abs(x - middle) < 0.5, s"$x against $middle")
        assert(math.abs(y - geometry.top - region.top) < 0.5 && width == 1.0)
        assert(math.abs(height - region.height) < 0.5, s"$height against ${region.height}")
      }
      columns(separator = false)
      assert(lines().isEmpty)
      assert(f.sound().isEmpty, f.sound())
    }
  }

  test("a section that numbers its lines shows the numbers left of its body, never in the text") {
    using(new FxPageFixture(1)) { f =>
      def numbers(page: Int): Vector[javafx.scene.text.Text] = f.fx {
        f.column
          .page(page)
          .chromeNodes
          .collect {
            case text: javafx.scene.text.Text
                if text.getStyleClass.contains("ember-fx-line-number") =>
              text
          }
      }
      assert(numbers(0).isEmpty)
      val (paragraph, run) = firstParagraph(f)
      val before           = f.text(paragraph)
      caret(f, run, 0)
      f.dispatch(
        SectionCommands.ChangePageSetup,
        PageSetupChange(FormatSet.of(LineNumbering(countBy = 2)))
      )
      f.settle()
      val shown = numbers(0)
      assert(shown.nonEmpty)
      assert(shown.map(_.getText).take(3) == Vector("2", "4", "6"))
      f.fx {
        val page = f.column.layout.pages.head.geometry
        shown.foreach(text =>
          assert(text.getBoundsInParent.getMaxX <= page.start, s"${text.getBoundsInParent}")
        )
        assert(shown.map(_.getBoundsInParent.getMinY).sliding(2).forall(p => p(0) < p(1)))
        assert(f.editor.view.textBlock(paragraph).get.plainText == before)
      }
      f.dispatch(SectionCommands.ChangePageSetup, PageSetupChange(FormatSet.of(LineNumbering.off)))
      f.settle()
      assert(numbers(0).isEmpty)
      assert(f.sound().isEmpty, f.sound())
    }
  }
