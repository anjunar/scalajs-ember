package ember.editor.integration

import ember.editor.browser.{BrowserInputController, SelectionPort}
import ember.editor.browserdecoration.BrowserDecorations
import ember.editor.browsersupport.{EditorBindings, HistoryBindings, TableBindings, TableSelectionView}
import ember.editor.clipboard.{BrowserClipboardController, ClipboardCodec, ClipboardExtension}
import ember.editor.core.*
import ember.editor.decoration.DecorationLayer
import ember.editor.document.{DocumentLabels, DocumentProfile}
import ember.editor.format.{Align, Alignment, FormatCommands}
import ember.editor.history.{History, HistoryConfig}
import ember.editor.input.WriteIntent
import ember.editor.layout.{PageLayout, Pages}
import ember.editor.page.PageView
import ember.editor.richtext.{Flow, HeadingNode, ParagraphNode, RichText, StandardMarks}
import ember.editor.search.{FindReplace, SearchQuery}
import ember.editor.section.{HeaderFooterNode, HeaderFooterRole, HeaderFooterTarget, HeaderFooterVariant, Hyphenation, LineNumberRestart, LineNumbering, PageSetupChange, SectionCommands, SectionScope, SectionStart}
import ember.editor.field.{FieldCommands, FieldKind, MergePreview, TocNode, TocSpec}
import ember.editor.actions.ActionText
import ember.editor.pageactions.MailingsActions
import ember.editor.format.{PageBreakBefore, SuppressHyphenation}
import ember.editor.image.{ImageCommands, ImageNode, MediaReference, MediaUrlPolicy, PositivePixels}
import ember.editor.section.{FloatAlign, FloatAxis, FloatFrom, FloatWrap, Floating, TextBoxInsert, TextBoxNode}
import ember.editor.note.{NoteCommands, NoteKind, NoteNode}
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.annotation.{JSExport, JSExportTopLevel}

/** The browser page view (WL5.4 of docs/WORD-LEVEL-PLAN.md) for `page-view.spec.mjs`: a session of
  * the Word profile with pages over one of the seeded documents of the JavaFX page view's tests,
  * shown by [[PageView]] with the input on it, and what the tests read back. The check every test
  * ends with is [[fresh]]: the pages after the edits equal the pages a new view lays out for the
  * same document. Only for tests, never published.
  */
@JSExportTopLevel("pageFixtures")
object PageFixtures:

  private var session: EditorSession                = null
  private var view: PageView                        = null
  private var port: SelectionPort                   = null
  private var input: BrowserInputController         = null
  private var labels: DocumentLabels                = null
  private var history: History                      = null
  private var surface: dom.Element                  = null
  private var profile: DocumentProfile              = null
  private var errors                                = Vector.empty[String]
  private var groups                                = Subscription.cancelled
  private var clipboard: BrowserClipboardController = null
  private var decorations: DecorationLayer          = null
  private var painter: BrowserDecorations           = null
  private var find: FindReplace                     = null
  private var searching                             = Subscription.cancelled
  private var cells: TableSelectionView             = null

  /** Mounts the page view in `container` over a document: `prose` with `size` sections of about a
    * page, `list` with `size` items, `table` with `size` rows (`header` of them repeated), `quote`
    * with `size` paragraphs, `empty`. `breaks` puts a section break before every third section of
    * the prose, starting on a new page, and before every fifth, continuous; each of them with
    * `columns` columns.
    */
  @JSExport
  def mount(
      container: dom.Element,
      kind: String,
      size: Int,
      breaks: Boolean = false,
      header: Int = 1,
      columns: Int = 1
  ): String =
    dispose()
    errors = Vector.empty
    profile = Pages.profile()
    val generator = NodeIdGenerator.sequential("n")
    history = new History(HistoryConfig.default)
    val resolved = ExtensionResolver.resolve(
      profile.extensions(generator) ++ Vector(history, new ClipboardExtension(generator))
    ) match
      case Right(value) => value
      case Left(found)  => return found.map(_.render).mkString("; ")
    val schema                         = resolved.schema
    val starts: Map[Int, SectionStart] =
      if !breaks then Map.empty
      else
        (1 until size).collect {
          case at if at % 3 == 0 => at -> SectionStart.NextPage
          case at if at % 5 == 0 => at -> SectionStart.Continuous
        }.toMap
    val document = kind match
      case "prose" => PageDocument.generate(schema, generator, size, starts, columns)
      case "list"  => ContainerDocument.list(size)(schema, generator)
      case "table" => ContainerDocument.table(size, header)(schema, generator)
      case "quote" => ContainerDocument.quote(size)(schema, generator)
      case _       =>
        profile.emptyDocument(schema, generator) match
          case Right(value) => value
          case Left(found)  => return found.map(_.toString).mkString("; ")
    session = EditorSession.create(
      document,
      resolved,
      resolved.sessionConfig(errorSink = error => errors :+= error.render)
    ) match
      case Right(value) => value
      case Left(found)  => return found.map(_.render).mkString("; ")
    surface = container.ownerDocument.createElement("div")
    surface.classList.add("ember-page-surface")
    container.appendChild(surface)
    view = PageView.mount(session, surface, profile)
    labels = DocumentLabels.attach(view, session, profile, surface)
    port = SelectionPort.attachTo(session, view, surface)
    decorations = DecorationLayer.attach(session)
    painter = BrowserDecorations.attach(decorations, view, Some(surface))
    find = new FindReplace(session)
    searching = decorations.add(find)
    cells = TableSelectionView.attach(session, view, port, Some(decorations))
    input = BrowserInputController.attachTo(
      session,
      view,
      port,
      EditorBindings.everything,
      EditorBindings.everythingKeyboard ++ TableBindings.keyboard,
      semantics = Some(profile.html)
    )
    groups = HistoryBindings.groupCompositions(input, history)
    clipboard = new BrowserClipboardController(
      session,
      port,
      input,
      new ClipboardCodec(
        "ember.document",
        resolved.schema,
        profile.json,
        profile.html,
        profile.htmlImport,
        htmlPolicy = profile.htmlPolicy
      ),
      result => result.left.foreach(error => errors :+= s"clipboard: ${error.message}")
    )
    ""

  @JSExport
  def dispose(): Unit =
    if view != null then
      groups.dispose()
      clipboard.dispose()
      input.dispose()
      cells.dispose()
      searching.dispose()
      find.dispose()
      painter.dispose()
      decorations.dispose()
      port.dispose()
      labels.dispose()
      view.dispose()
      session.dispose()
      Option(surface.parentNode).foreach(_.removeChild(surface))
    view = null
    session = null

  @JSExport
  def errorList(): js.Array[String] = js.Array(errors*)

  @JSExport
  def focus(): Unit = surface.asInstanceOf[dom.html.Element].focus()

  @JSExport
  def pageCount(): Int = view.pageCount

  /** The page the first part of the root's `index`th child stands on. */
  @JSExport
  def pageOfBlock(index: Int): Int =
    blocks.lift(index).flatMap(view.pageOfNode).getOrElse(-1)

  /** How many components the root's `index`th child has, one per part. */
  @JSExport
  def partsOf(index: Int): Int =
    blocks.lift(index).map(id => view.componentsFor(id).length).getOrElse(0)

  /** How many components each text block of the document has, in order: more than one where it
    * crosses a page or column edge.
    */
  @JSExport
  def textParts(): js.Array[Int] =
    val document = session.document
    js.Array(blocks.flatMap(textBlocks(document, _)).map(id => view.componentsFor(id).length)*)

  /** The number of the root's children. */
  @JSExport
  def blockCount(): Int = blocks.length

  private def blocks: Vector[NodeId] =
    session.document.childrenOf(session.document.rootId).toVector

  private def runsOf(document: DocumentRead, block: NodeId): Vector[TextNode] =
    Flow.runs(document, block).flatMap(document.node).collect { case run: TextNode => run }.toVector

  // The text blocks under a block, in order, the block itself if it is one.
  private def textBlocks(document: DocumentRead, block: NodeId): Vector[NodeId] =
    val text = document.node(block) match
      case Some(_: ParagraphNode | _: HeadingNode) => true
      case _                                       =>
        document
          .childrenOf(block)
          .exists(child => document.node(child).exists(_.isInstanceOf[TextNode]))
    if text || document.childrenOf(block).isEmpty then Vector(block)
    else
      document.childrenOf(block).toVector.flatMap { child =>
        document.node(child) match
          case Some(_: TextNode) => Vector.empty
          case _                 => textBlocks(document, child)
      }

  /** The text of every text block of the document, in order. */
  @JSExport
  def texts(): js.Array[String] =
    val document = session.document
    js.Array(
      blocks.flatMap(textBlocks(document, _)).map(id => runsOf(document, id).map(_.text).mkString)*
    )

  /** Selects a point in the `paragraph`th text block of the document, at an offset of its text. */
  @JSExport
  def select(paragraph: Int, offset: Int, toParagraph: Int = -1, toOffset: Int = -1): Boolean =
    val document                                    = session.document
    val all                                         = blocks.flatMap(textBlocks(document, _))
    def pointAt(index: Int, at: Int): Option[Point] =
      all.lift(index).flatMap { block =>
        var left = at
        val runs = runsOf(document, block)
        runs
          .find { run =>
            if left <= run.text.length then true
            else
              left -= run.text.length
              false
          }
          .orElse(runs.lastOption)
          .map(run => Point.textBefore(run.id, math.min(left, run.text.length)))
      }
    (for
      from <- pointAt(paragraph, offset)
      to   <- if toParagraph < 0 then Some(from) else pointAt(toParagraph, toOffset)
    yield session.update(_.select(RangeSelection(from, to)): Unit).isRight &&
      port.write(session.selection, WriteIntent.Explicit) != null)
      .getOrElse(false)

  /** The selection of the session as `paragraph:offset`, or `paragraph:offset-paragraph:offset`. */
  @JSExport
  def selection(): String =
    val document = session.document
    val all      = blocks.flatMap(textBlocks(document, _))
    // A point between children is shown as the text place nearest behind it, or, at the end of its
    // parent, the one before it: where a native select-all over the pages puts the selection.
    def place(point: Point): String = point match
      case Point.Children(node, at, _) if !all.contains(node) =>
        val children = document.childrenOf(node).toVector
        children.drop(at).flatMap(textBlocks(document, _)).headOption match
          case Some(next) => s"${all.indexOf(next)}:0"
          case None       =>
            children
              .take(at)
              .flatMap(textBlocks(document, _))
              .lastOption
              .fold(s"-1:0")(last =>
                s"${all.indexOf(last)}:${runsOf(document, last).map(_.text.length).sum}"
              )
      case _ => text(point)
    def text(point: Point): String =
      val run = point match
        case Point.Text(node, _, _)     => node
        case Point.Children(node, _, _) => node
      val block  = all.indexWhere(id => runsOf(document, id).exists(_.id == run))
      val before =
        if block < 0 then 0
        else runsOf(document, all(block)).takeWhile(_.id != run).map(_.text.length).sum
      val offset = point match
        case Point.Text(_, at, _) => at
        case _                    => 0
      s"$block:${before + offset}"
    session.selection match
      case Some(RangeSelection(anchor, focus)) =>
        if anchor == focus then place(anchor) else s"${place(anchor)}-${place(focus)}"
      case Some(other) => other.toString
      case None        => ""

  /** Puts the caret at an offset of the `paragraph`th text block's text. At the edge between two
    * parts, `after` puts it at the start of the second part, else at the end of the first.
    */
  @JSExport
  def caret(paragraph: Int, offset: Int, after: Boolean): Boolean =
    val document = session.document
    textBlockAt(paragraph).fold(false) { block =>
      val runs  = runsOf(document, block)
      var left  = offset
      val found = runs.find { run =>
        val inside = if after then left < run.text.length else left <= run.text.length
        if inside then true
        else
          left -= run.text.length
          false
      }
      found.orElse(runs.lastOption).fold(false) { run =>
        val at    = math.min(left, run.text.length)
        val point = if after then Point.textAfter(run.id, at) else Point.textBefore(run.id, at)
        session.update(_.select(RangeSelection(point, point)): Unit).isRight &&
        port.write(session.selection, WriteIntent.Explicit) != null
      }
    }

  /** The parts of the `paragraph`th text block: per part the page it stands on and the length of
    * the text it shows.
    */
  @JSExport
  def parts(paragraph: Int): js.Array[js.Dictionary[Int]] =
    js.Array(partElements(paragraph).toSeq.map { element =>
      val page =
        (0 until view.pageCount).find(at => view.pageElement(at).exists(_.contains(element)))
      js.Dictionary("page" -> page.getOrElse(-1), "length" -> element.textContent.length)
    }*)

  /** The elements that show the `paragraph`th text block, one per part. */
  @JSExport
  def partElements(paragraph: Int): js.Array[dom.Element] =
    js.Array(textBlockAt(paragraph).toVector.flatMap(view.elementsOf)*)

  /** The elements that show the runs of the `paragraph`th text block, one per part of each run. */
  @JSExport
  def runElements(paragraph: Int): js.Array[dom.Element] =
    val document = session.document
    js.Array(
      textBlockAt(paragraph).toVector
        .flatMap(runsOf(document, _))
        .flatMap(run => view.elementsOf(run.id))*
    )

  /** The lengths of the runs of the `paragraph`th text block, in order. */
  @JSExport
  def runLengths(paragraph: Int): js.Array[Int] =
    val document = session.document
    js.Array(textBlockAt(paragraph).toVector.flatMap(runsOf(document, _)).map(_.text.length)*)

  /** Makes a run boundary at an offset of the `paragraph`th text block: the rest of the run that
    * holds the offset is underlined, through the command the toolbar uses, and the history is
    * forgotten, so that a test's undo goes back no further than its own edits. An underline moves
    * no line, so an edge a test found stays where it was, now between two runs. Where an edge falls
    * is the fonts', and those of the CI's Linux put none at a boundary by chance (F-WL5P-11).
    * Whether the offset is a run boundary now.
    */
  @JSExport
  def splitRunAt(paragraph: Int, offset: Int): Boolean =
    textBlockAt(paragraph).fold(false) { block =>
      def starts = runsOf(session.document, block).scanLeft(0)(_ + _.text.length)
      val before = starts
      before.indices.init.find(at => before(at) < offset && offset < before(at + 1)) match
        case None     => before.contains(offset)
        case Some(at) =>
          select(paragraph, offset, paragraph, before(at + 1)) &&
          session.dispatch(RichText.ToggleMark, StandardMarks.Underline).isRight && {
            history.reset()
            starts.contains(offset)
          }
    }

  /** Searches the document as the find dialog does: the number of matches, painted as decorations,
    * or -1 for a query that is none.
    */
  @JSExport
  def search(text: String): Int = find.search(SearchQuery(text)).getOrElse(-1)

  /** The kind of the session's selection: `RangeSelection`, `TableSelection`, or empty. */
  @JSExport
  def selectionKind(): String = session.selection.fold("")(_.getClass.getSimpleName)

  /** Shows the pages at a scale, 1 for 100 %; the scale they are shown at. */
  @JSExport
  def zoom(value: Double): Double =
    view.setZoom(value)
    view.zoom

  /** The scale the pages are shown at. */
  @JSExport
  def currentZoom(): Double = view.zoom

  /** Whether the view still watches the twins of a zoom. */
  @JSExport
  def settling(): Boolean = view.isSettling

  /** Whether a sweep of the skipped pages' measures waits or runs (F-WL5P-1). */
  @JSExport
  def sweeping(): Boolean = view.isSweeping

  /** Inserts text at the selection through the command typing uses, a tab included. */
  @JSExport
  def insertText(text: String): Boolean =
    val done = session.dispatch(RichText.InsertText, text).isRight
    port.sync(WriteIntent.Explicit): Unit
    done

  /** Justifies every text block of the document, through the command the toolbar uses. */
  @JSExport
  def justify(): Boolean =
    val count = blocks.flatMap(textBlocks(session.document, _)).length
    select(0, 0, count - 1, Int.MaxValue) &&
    session.dispatch(FormatCommands.SetBlockFormat, Alignment(Align.Justify)).isRight &&
    select(0, 0)

  /** The input controller's state: Ready, Composing or Recovering. */
  @JSExport
  def inputState(): String = input.state.toString

  /** Whether the view holds still for a composition. */
  @JSExport
  def composing(): Boolean = view.isComposing

  private def textBlockAt(paragraph: Int): Option[NodeId] =
    val document = session.document
    blocks.flatMap(textBlocks(document, _)).lift(paragraph)

  @JSExport
  def undo(): Boolean = history.undo().isRight

  @JSExport
  def redo(): Boolean = history.redo().isRight

  /** What the last projection did: how often the view composed, the blocks it measured and how many
    * of them in the measuring box, and the milliseconds it took.
    */
  @JSExport
  def stats(): js.Dictionary[Double] =
    js.Dictionary(
      "compositions" -> view.compositions.toDouble,
      "measured"     -> view.lastMeasured.toDouble,
      "boxMeasured"  -> view.lastBoxMeasured.toDouble,
      "millis"       -> view.lastProjectMillis,
      "sweeps"       -> view.sweeps.toDouble,
      "sweptStale"   -> view.sweptStale.toDouble,
      "fontChanges"  -> view.fontChanges.toDouble
    )

  /** What ends each page: the kind of the block of the last part of its last column, and whether
    * that part is the whole block, as `Heading:whole`.
    */
  @JSExport
  def pageEnds(): js.Array[String] =
    val document = session.document
    js.Array(view.layout.pages.flatMap { page =>
      page.regions
        .flatMap(_.columns)
        .filter(_.fragments.nonEmpty)
        .lastOption
        .flatMap(_.fragments.lastOption)
        .map { fragment =>
          val kind =
            document.node(fragment.block).fold("?")(_.getClass.getSimpleName.stripSuffix("Node"))
          s"$kind:${if fragment.isWhole then "whole" else "part"}"
        }
    }*)

  /** The layout as text: per page its number and its parts, `block.part[from,to)`. */
  @JSExport
  def layoutText(): js.Array[String] = js.Array(describe(view.layout)*)

  private def describe(layout: PageLayout): Vector[String] =
    val position = blocks.zipWithIndex.toMap
    layout.pages.map { page =>
      val parts = page.regions.flatMap(_.columns).zipWithIndex.map { (column, c) =>
        column.fragments
          .map(f =>
            s"${position.getOrElse(f.block, -1)}.${f.part}[${f.from},${f.to.fold("")(_.toString)})"
          )
          .mkString(s"c$c:", " ", "")
      }
      s"${page.number}${if page.blank then " blank" else ""} ${parts.mkString(" | ")}"
    }

  /** The text each page shows, header copies left out, white space as one space. */
  @JSExport
  def pageTexts(): js.Array[String] = js.Array(textsOf(view)*)

  private def textsOf(of: PageView): Vector[String] =
    (0 until of.pageCount).toVector.map { at =>
      of.pageElement(at).fold("")(element => shown(element).replaceAll("\\s+", " ").trim)
    }

  private def shown(node: dom.Node): String =
    node match
      case text: dom.Text => text.data
      case element: dom.Element
          if element.hasAttribute("data-ember-header-copy") || element.hasAttribute("hidden") ||
            element.classList.contains("ember-page-story") =>
        ""
      case _ =>
        val children = node.childNodes
        (0 until children.length).map(i => shown(children(i))).mkString
          + (node match
            case element: dom.Element if element.tagName == "P" || element.tagName == "LI" => " "
            case _                                                                         => "")

  // ---------------------------------------------------------------------------------------------
  // Stories on pages (WL6), for page-stories.spec.mjs
  // ---------------------------------------------------------------------------------------------

  /** Inserts a note (`footnote` or `endnote`) at an offset of the `paragraph`th text block with
    * `text` in it, through the commands the Insert group uses; the caret stays in the note.
    */
  @JSExport
  def note(paragraph: Int, offset: Int, text: String, kind: String): Boolean =
    select(paragraph, offset) &&
      session
        .dispatch(
          NoteCommands.InsertNote,
          if kind == "endnote" then NoteKind.Endnote else NoteKind.Footnote
        )
        .isRight && insertText(text)

  /** Makes the first section's header "Seite <page> von <pages>" through the commands, with the
    * caret in it.
    */
  @JSExport
  def pagedHeader(): Boolean =
    val done = select(0, 0) &&
      session
        .dispatch(
          SectionCommands.EditHeaderFooter,
          HeaderFooterTarget(HeaderFooterRole.Header, HeaderFooterVariant.Default, 0)
        )
        .isRight &&
      insertText("Seite ") &&
      session.dispatch(FieldCommands.InsertField, FieldKind.PageNumber).isRight &&
      insertText(" von ") &&
      session.dispatch(FieldCommands.InsertField, FieldKind.PageCount).isRight
    port.sync(WriteIntent.Explicit): Unit
    done

  /** Inserts a new paragraph at the caret, through the command Enter uses. */
  @JSExport
  def newParagraph(): Boolean =
    val done = session.dispatch(RichText.InsertParagraph, ()).isRight
    port.sync(WriteIntent.Explicit): Unit
    done

  // WL10: the mail merge, through the Mailings group as its buttons use it.
  private def mailings = new MailingsActions(session, ActionText.German)

  /** Gives the document the recipients of a list whose first line names the columns. */
  @JSExport
  def recipients(list: String): Boolean = mailings.selectRecipients(list).isRight

  /** Puts a merge field of a column at an offset of the `paragraph`th text block. */
  @JSExport
  def mergeField(paragraph: Int, offset: Int, column: String): Boolean =
    val done = select(paragraph, offset) && mailings.insertMergeField(column).isRight
    port.sync(WriteIntent.Explicit): Unit
    done

  /** Shows a record in the merge fields, from 0, or their names with -1. */
  @JSExport
  def previewRecord(record: Int): Boolean =
    session
      .dispatch(FieldCommands.PreviewMerge, Option.when(record >= 0)(record))
      .exists(_.wasHandled)

  /** What the merge fields show on the pages, in the order of the document. */
  @JSExport
  def mergeFieldTexts(): js.Array[String] =
    js.Array(
      MergePreview
        .fieldsOf(session.document)
        .flatMap(field => view.elementsOf(field.id).map(_.textContent))*
    )

  /** Finish & Merge: every record on pages of its own. */
  @JSExport
  def finishMerge(): Boolean = mailings.finish().isRight

  /** Inserts a table of contents before the first block. */
  @JSExport
  def tableOfContents(): Boolean =
    select(0, 0) && session.dispatch(FieldCommands.InsertTableOfContents, TocSpec()).isRight

  /** Draws a line between the columns of every section, or takes it away (WL6). */
  @JSExport
  def columnLines(on: Boolean): Boolean =
    val change = PageSetupChange(
      scope = SectionScope.Whole,
      each = setup =>
        val after = setup.copy(columns = setup.columns.copy(separator = on)).properties
        FormatSet.from(
          after.properties.filterNot(property =>
            setup.properties.get(property.propertyId).contains(property)
          )
        )
    )
    session.dispatch(SectionCommands.ChangePageSetup, change).exists(_.wasHandled)

  /** The lines between columns, per page: where each stands across the page and how long it is,
    * with the right edge of the column before it and the left edge of the column after it.
    */
  @JSExport
  def columnLineBoxes(): js.Array[js.Array[js.Array[Double]]] =
    js.Array((0 until view.pageCount).map { at =>
      view.pageElement(at).fold(js.Array[js.Array[Double]]()) { sheet =>
        val columns = sheet
          .querySelectorAll(".ember-page-column")
          .toVector
          .map(_.asInstanceOf[dom.HTMLElement])
        js.Array(columns.zipWithIndex.collect {
          case (column, i) if i > 0 && column.hasAttribute("data-ember-column-line") =>
            val line   = dom.window.getComputedStyle(column, "::before")
            val box    = column.getBoundingClientRect()
            val before = columns(i - 1).getBoundingClientRect()
            js.Array(
              box.left + line.left.stripSuffix("px").toDouble,
              line.height.stripSuffix("px").toDouble,
              before.right,
              box.left
            )
        }*)
      }
    }*)

  /** Numbers the lines of every section, every `countBy`th line from 1 on each page, or none for 0
    * (WL9).
    */
  @JSExport
  def lineNumbers(countBy: Int): Boolean =
    val numbering =
      if countBy == 0 then LineNumbering.off
      else LineNumbering(countBy = countBy, restart = LineNumberRestart.EachPage)
    session
      .dispatch(
        SectionCommands.ChangePageSetup,
        PageSetupChange(set = FormatSet.of(numbering), scope = SectionScope.Whole)
      )
      .exists(_.wasHandled)

  /** The line numbers of each page: the number, the right edge of its box, the middle of its box
    * from top to bottom, and the left edge of the page's first column; with whether its layer is
    * never edited and hidden from assistive technology.
    */
  @JSExport
  def lineNumberBoxes(): js.Array[js.Array[js.Array[Any]]] =
    js.Array((0 until view.pageCount).map { at =>
      view.pageElement(at).fold(js.Array[js.Array[Any]]()) { sheet =>
        val column = Option(sheet.querySelector(".ember-page-column"))
          .map(_.getBoundingClientRect().left)
          .getOrElse(0.0)
        val layers = sheet.querySelectorAll(".ember-page-line-numbers").toVector
        js.Array(layers.flatMap { layer =>
          val closed = layer.getAttribute("contenteditable") == "false" &&
            layer.getAttribute("aria-hidden") == "true"
          layer.querySelectorAll("span").toVector.map { number =>
            val box = number.getBoundingClientRect()
            js.Array[Any](number.textContent, box.right, (box.top + box.bottom) / 2, column, closed)
          }
        }*)
      }
    }*)

  /** The middle of each line of the `paragraph`th text block on screen, from top to bottom: of the
    * lines of its text, not of a floating picture in it.
    */
  @JSExport
  def lineMiddles(paragraph: Int): js.Array[Double] =
    textBlockAt(paragraph).fold(js.Array[Double]()) { block =>
      val rects = view.elementsOf(block).flatMap { element =>
        val owner  = surface.ownerDocument
        val walker = owner.createTreeWalker(element, dom.NodeFilter.SHOW_TEXT, null, false)
        val texts  = Iterator.continually(walker.nextNode()).takeWhile(_ != null).toVector
        texts.flatMap { text =>
          val range = owner.createRange()
          range.selectNodeContents(text)
          val all = range.getClientRects()
          (0 until all.length).map(i => all(i))
        }
      }
      // One rectangle per line: the tallest of those that share a top.
      val lines = rects
        .filter(_.height > 0)
        .groupBy(rect => math.round(rect.top))
        .toVector
        .sortBy(_._1)
        .map((_, same) => same.maxBy(_.height))
      js.Array(lines.map(rect => (rect.top + rect.bottom) / 2)*)
    }

  /** Hyphenates the document automatically, or not (WL9). */
  @JSExport
  def hyphenation(on: Boolean): Boolean =
    session
      .dispatch(SectionCommands.SetHyphenation, if on then Hyphenation() else Hyphenation.off)
      .exists(_.wasHandled)

  /** Leaves the `paragraph`th text block out of the document's hyphenation. */
  @JSExport
  def suppressHyphenation(paragraph: Int): Boolean =
    caret(paragraph, 0, after = false) &&
      session.dispatch(FormatCommands.SetBlockFormat, SuppressHyphenation(true)).isRight

  /** What the pages hyphenate: whether their root says so and its language, and the computed
    * `hyphens` of the first part of each of the first `count` text blocks.
    */
  @JSExport
  def hyphens(count: Int): js.Dictionary[Any] =
    val root  = surface.querySelector(".ember-pages")
    val parts = (0 until count).map { at =>
      textBlockAt(at).flatMap(view.elementsOf(_).headOption).fold("") { element =>
        val style = dom.window.getComputedStyle(element)
        Option(style.getPropertyValue("hyphens"))
          .filter(_.nonEmpty)
          .getOrElse(style.getPropertyValue("-webkit-hyphens"))
      }
    }
    js.Dictionary(
      "on"     -> (root != null && root.hasAttribute("data-ember-hyphenate")),
      "lang"   -> (if root == null then "" else Option(root.getAttribute("lang")).getOrElse("")),
      "blocks" -> js.Array(parts*)
    )

  /** Gives the `paragraph`th text block a text that breaks only at soft hyphens: `count` times a
    * word of two syllables.
    */
  @JSExport
  def softHyphens(paragraph: Int, count: Int): Boolean =
    select(paragraph, 0, paragraph, Int.MaxValue) &&
      insertText(("Silben\u00adtrennung\u00ad" * count).stripSuffix("\u00ad"))

  /** The run pieces that show a hyphen at a part's end: the last character of each, and the hyphen
    * the engine draws after it.
    */
  @JSExport
  def hyphenPieces(): js.Array[js.Array[String]] =
    val found = surface.querySelectorAll("[data-ember-hyphen]")
    js.Array((0 until found.length).map { at =>
      val element = found(at).asInstanceOf[dom.Element]
      val text    = element.textContent
      js.Array(
        text.lastOption.fold("")(char => f"${char.toInt}%04x"),
        dom.window.getComputedStyle(element, "::after").getPropertyValue("content")
      )
    }*)

  // The floating pictures the fixture put in, newest last.
  private var floated = Vector.empty[NodeId]

  /** Puts a floating picture of 120 by 80 px at the start of the `paragraph`th text block (WL9): at
    * the end of the margin across, `down` px below the paragraph's top, wrapped as `wrap` names it
    * (topAndBottom, square, tight, through, inFront, behind).
    */
  @JSExport
  def floatPicture(paragraph: Int, down: Int, wrap: String): Boolean =
    FloatWrap.values.find(_.toString.equalsIgnoreCase(wrap)).exists { kind =>
      caret(paragraph, 0, after = false) && {
        val id     = NodeId(s"floating-${floated.length + 1}")
        val source = MediaReference(
          MediaUrlPolicy.default.parse("/media/assets/fixture.png").toOption.get,
          None
        )
        val image = ImageNode(
          id,
          source,
          "Bild",
          None,
          PositivePixels.parse(120),
          PositivePixels.parse(80),
          FormatSet.of(
            Floating(
              FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
              FloatAxis(FloatFrom.Paragraph, Length.emu(down * 9525)),
              kind
            )
          )
        )
        val done = session.dispatch(ImageCommands.InsertImage, image).exists(_.wasHandled)
        if done then floated :+= id
        done
      }
    }

  /** Puts a text box of 200 by 90 px at the start of the `paragraph`th text block, `down` pixels
    * below the paragraph's top at the end of the margin, with a wrap as [[floatPicture]] names it
    * (WL9); the caret goes into it.
    */
  @JSExport
  def textBox(paragraph: Int, down: Int, wrap: String): Boolean =
    FloatWrap.values.find(_.toString.equalsIgnoreCase(wrap)).exists { kind =>
      caret(paragraph, 0, after = false) && session
        .dispatch(
          SectionCommands.InsertTextBox,
          TextBoxInsert(
            Length.pixels(200),
            Length.pixels(90),
            Some(
              Floating(
                FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.End)),
                FloatAxis(FloatFrom.Paragraph, Length.emu(down * 9525)),
                kind
              )
            )
          )
        )
        .exists(_.wasHandled) && {
        port.sync(WriteIntent.Explicit): Unit
        true
      }
    }

  /** The text boxes shown on the pages: each one's page, left, top, width and height from the top
    * start corner of its page, and its text (WL9).
    */
  @JSExport
  def textBoxAreas(): js.Array[js.Array[Any]] =
    val all   = surface.querySelectorAll(".ember-text-box")
    val found = (0 until all.length)
      .map(all(_).asInstanceOf[dom.Element])
      .filter(_.closest(".ember-page-measure") == null)
    js.Array(found.map { element =>
      val (index, sheet) = pageOf(element)
      val box            = element.getBoundingClientRect()
      js.Array[Any](
        index,
        box.left - sheet.left,
        box.top - sheet.top,
        box.width,
        box.height,
        element.textContent
      )
    }*)

  /** Where each floating picture stands, from the top start corner of its page: its page, left,
    * top, width and height, whether the text stands over it, and its computed `z-index`.
    */
  @JSExport
  def floatBoxes(): js.Array[js.Array[Any]] =
    val all   = surface.querySelectorAll("[data-ember-float]")
    val found = (0 until all.length)
      .map(all(_).asInstanceOf[dom.Element])
      .filter(_.closest(".ember-page-measure") == null)
    js.Array(found.map { element =>
      val (index, sheet) = pageOf(element)
      val box            = element.getBoundingClientRect()
      js.Array[Any](
        index,
        box.left - sheet.left,
        box.top - sheet.top,
        box.width,
        box.height,
        element.hasAttribute("data-ember-float-behind"),
        dom.window.getComputedStyle(element).getPropertyValue("z-index")
      )
    }*)

  /** The parts of the `paragraph`th text block on the pages: each one's page, top and bottom, from
    * its page's top.
    */
  @JSExport
  def partBoxes(paragraph: Int): js.Array[js.Array[Double]] =
    js.Array(textBlockAt(paragraph).toVector.flatMap(view.elementsOf).map { element =>
      val (index, sheet) = pageOf(element)
      val box            = element.getBoundingClientRect()
      js.Array[Double](index, box.top - sheet.top, box.bottom - sheet.top)
    }*)

  /** The pages the row of the `paragraph`th text block stands on, in order: one for each part of it
    * (WL9).
    */
  @JSExport
  def rowPages(paragraph: Int): js.Array[Int] =
    val document = session.document
    val row      = textBlockAt(paragraph).flatMap(block =>
      document
        .ancestorsOf(block)
        .find(id => document.node(id).exists(_.isInstanceOf[ember.editor.table.TableRowNode]))
    )
    js.Array(row.toVector.flatMap(view.elementsOf).map(pageOf(_)._1)*)

  /** The body of the `at`th page from its top start corner: left, top, right and bottom. */
  @JSExport
  def bodyBox(at: Int): js.Array[Double] =
    view.pageElement(at).fold(js.Array[Double]()) { sheet =>
      val page = sheet.getBoundingClientRect()
      Option(sheet.querySelector(".ember-page-body")).fold(js.Array[Double]()) { body =>
        val box = body.getBoundingClientRect()
        js.Array(
          box.left - page.left,
          box.top - page.top,
          box.right - page.left,
          box.bottom - page.top
        )
      }
    }

  // The page an element stands on, with the page's box.
  private def pageOf(element: dom.Element): (Int, dom.DOMRect) =
    val sheet = element.closest(".ember-page")
    val index = (0 until view.pageCount).find(at => view.pageElement(at).exists(_ eq sheet))
    (index.getOrElse(-1), sheet.getBoundingClientRect())

  /** Starts the `paragraph`th text block on a new page, or not. */
  @JSExport
  def breakBefore(paragraph: Int, on: Boolean = true): Boolean =
    textBlockAt(paragraph).exists { block =>
      session.update { tx =>
        tx.document.node(block) match
          case Some(node: ParagraphNode) =>
            tx.replace(block, node.copy(format = node.format + PageBreakBefore(on))): Unit
          case Some(node: HeadingNode) =>
            tx.replace(block, node.copy(format = node.format + PageBreakBefore(on))): Unit
          case _ => ()
      }.isRight
    }

  /** Where the selection is: `body`, `header`, `footer`, `note` or empty. */
  @JSExport
  def selectionStory(): String =
    val document = session.document
    session.selection
      .collect { case range: RangeSelection => Flow.storyOfPoint(document, range.focus) }
      .fold("") { story =>
        document.node(story) match
          case Some(node: HeaderFooterNode) => node.role.toString.toLowerCase
          case Some(_: NoteNode)            => "note"
          case Some(_: TextBoxNode)         => "textBox"
          case _                            => "body"
      }

  private def notesOfBody: Vector[NoteNode] =
    val document = session.document
    blocks.flatMap(block =>
      document.subtreeOf(block).flatMap(id => document.node(id).collect { case n: NoteNode => n })
    )

  private def pageIndexOf(element: dom.Element): Int =
    (0 until view.pageCount)
      .find(at => view.pageElement(at).exists(_.contains(element)))
      .getOrElse(-1)

  /** The notes of the document in order: each with its kind, the label of its reference, the label
    * in front of its text, the pages its parts stand on, the page of its reference and its text.
    */
  @JSExport
  def notes(): js.Array[js.Dictionary[Any]] =
    val document = session.document
    val layout   = view.layout
    js.Array(notesOfBody.map { note =>
      val parts     = document.childrenOf(note.id).flatMap(layout.pagesOf).distinct
      val reference = view.elementsOf(note.id).headOption
      val first     = document.childrenOf(note.id).headOption.flatMap(view.elementsOf(_).headOption)
      js.Dictionary[Any](
        "kind"   -> note.kind.toString.toLowerCase,
        "label"  -> reference.fold("")(_.textContent),
        "marker" -> first
          .flatMap(e => Option(e.getAttribute("data-ember-note-label")))
          .getOrElse(""),
        "pages"     -> js.Array(parts*),
        "reference" -> reference.fold(-1)(pageIndexOf),
        "text"      -> document
          .childrenOf(note.id)
          .flatMap(view.elementsOf)
          .map(_.textContent)
          .mkString
      )
    }*)

  /** Whether the footnotes stand below the body of their column, under a separator, in the layout
    * and on screen. Empty when they do, else the first place that does not.
    */
  @JSExport
  def notesBelowBody(): String =
    val document   = session.document
    val noteBlocks = notesOfBody
      .filter(_.kind == NoteKind.Footnote)
      .flatMap(note => document.childrenOf(note.id))
      .toSet
    view.layout.pages.iterator
      .flatMap { page =>
        page.regions.flatMap(_.columns).iterator.flatMap { column =>
          val (notes, body) = column.fragments.partition(fragment => noteBlocks(fragment.block))
          val lowest        = body.map(_.bottom).maxOption.getOrElse(0.0)
          def onPage(fragments: Vector[ember.editor.layout.Fragment]) =
            fragments
              .flatMap(fragment => view.elementsOf(fragment.block))
              .filter(element => pageIndexOf(element) == page.index)
          val bodyBottom = onPage(body).map(_.getBoundingClientRect().bottom).maxOption
          val noteTop    = onPage(notes).map(_.getBoundingClientRect().top).minOption
          val spaced     = view
            .pageElement(page.index)
            .exists(element => element.querySelector(".ember-note-space") != null)
          if notes.exists(_.top < lowest) then Some(s"page ${page.index}: notes above the body")
          else if notes.nonEmpty && !spaced then Some(s"page ${page.index}: no separator")
          else
            (bodyBottom, noteTop) match
              case (Some(bottom), Some(top)) if top < bottom - 0.5 =>
                Some(s"page ${page.index}: note at $top above $bottom")
              case _ => None
        }
      }
      .nextOption()
      .getOrElse("")

  private def headerOf(page: Int): Option[dom.Element] =
    view
      .pageElement(page)
      .flatMap(element =>
        Option(element.querySelector(".ember-page-story[data-ember-story=header]"))
      )

  /** What each page shows as its header: the text of its area, or empty. */
  @JSExport
  def headerTexts(): js.Array[String] =
    js.Array((0 until view.pageCount).map { at =>
      headerOf(at).fold("")(_.textContent.replaceAll("\\s+", " ").trim)
    }*)

  /** The page whose header is the live one, -1 if none. */
  @JSExport
  def liveHeaderPage(): Int =
    (0 until view.pageCount)
      .find(at => headerOf(at).exists(!_.hasAttribute("data-ember-header-copy")))
      .getOrElse(-1)

  /** Whether each page's header is drawn as the one the selection is in. */
  @JSExport
  def headerActive(): js.Array[Boolean] =
    js.Array(
      (0 until view.pageCount).map(at =>
        headerOf(at).exists(_.hasAttribute("data-ember-story-active"))
      )*
    )

  /** The first page's body top and header distance in the layout, and its header's height. */
  @JSExport
  def headerGeometry(): js.Dictionary[Double] =
    val page   = view.layout.pages.head
    val height = headerOf(0).fold(0.0)(_.getBoundingClientRect().height / view.zoom)
    js.Dictionary("top" -> page.geometry.top, "header" -> page.geometry.header, "height" -> height)

  /** The pages a table of contents shows, and the pages of the headings, 1-based. */
  @JSExport
  def tocPages(): js.Dictionary[js.Array[String]] =
    val document = session.document
    val toc      = blocks.find(id => document.node(id).exists(_.isInstanceOf[TocNode]))
    val shown = toc.flatMap(view.elementsOf(_).headOption).fold(Vector.empty[String]) { element =>
      val rows = element.querySelectorAll(".ember-toc-page")
      (0 until rows.length).map(i => rows(i).textContent).toVector
    }
    val headings = blocks
      .filter(id => document.node(id).exists(_.isInstanceOf[HeadingNode]))
      .map(id => view.layout.pagesOf(id).headOption.fold("-")(at => (at + 1).toString))
    js.Dictionary("shown" -> js.Array(shown*), "headings" -> js.Array(headings*))

  /** What this view and a new one measured of the root's `index`th child, for a failing test. */
  @JSExport
  def measures(index: Int): String =
    val other = surface.ownerDocument.createElement("div")
    other.classList.add("ember-page-surface")
    other.setAttribute("style", "position:absolute;left:-20000px;top:0")
    surface.parentNode.appendChild(other)
    val twin = PageView.mount(session, other, profile)
    twin.setZoom(view.zoom)
    try blocks.lift(index).fold("")(id => s"shown ${view.measured(id)} fresh ${twin.measured(id)}")
    finally
      twin.dispose()
      other.parentNode.removeChild(other)

  /** Whether the pages equal the pages a new view lays out for the same document: the same parts on
    * the same pages, the same text on each. Empty when they do, else the first difference.
    */
  @JSExport
  def fresh(): String =
    val other = surface.ownerDocument.createElement("div")
    other.classList.add("ember-page-surface")
    other.setAttribute("style", "position:absolute;left:-20000px;top:0")
    surface.parentNode.appendChild(other)
    val twin = PageView.mount(session, other, profile)
    twin.setZoom(view.zoom)
    try
      val mine   = describe(view.layout)
      val theirs = describe(twin.layout)
      val first  = mine.zipAll(theirs, "-", "-").indexWhere(_ != _)
      if first >= 0 then
        // Heights that differ first: a block measured with other points only is laid out the same.
        val measures = blocks.zipWithIndex
          .flatMap { (id, at) =>
            (view.measured(id), twin.measured(id)) match
              case (Some(a), Some(b))
                  if math.abs(a._1 - b._1) > 0.01 || a._2.length != b._2.length ||
                    a._2.zip(b._2).exists((x, y) => math.abs(x - y) > 0.01) =>
                Some((math.abs(a._1 - b._1) <= 0.01, s"block $at shown $a fresh $b"))
              case _ => None
          }
          .sortBy(_._1)
          .map(_._2)
        s"layout, page ${first + 1}: shown ${mine.lift(first)}, fresh ${theirs.lift(first)}; measures differ: ${measures.take(4).mkString("; ")}"
      else
        val shownTexts = textsOf(view)
        val freshTexts = textsOf(twin)
        val differs    = shownTexts.zipAll(freshTexts, "-", "-").indexWhere(_ != _)
        if differs >= 0 then
          s"text, page ${differs + 1}: shown «${shownTexts.lift(differs).getOrElse("-")}», fresh «${freshTexts.lift(differs).getOrElse("-")}»"
        else ""
    finally
      twin.dispose()
      other.parentNode.removeChild(other)
