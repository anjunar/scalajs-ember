package ember.editor.integration

import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.core.*
import ember.editor.decoration.SpellChecker
import ember.editor.document.{DocumentProfile, DocumentSample}
import ember.editor.docx.{DocxFormat, DocxImport, DocxMediaStore}
import ember.editor.odt.OdtImport
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.format.*
import ember.editor.input.WriteIntent
import ember.editor.json.DocumentJson
import ember.editor.layout.Pages
import ember.editor.page.{PageView, PageViews}
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.note.{NoteCommands, NoteKind, NoteNode}
import ember.editor.section.SectionStart
import ember.editor.richtext.Flow
import org.scalajs.dom

import scala.concurrent.ExecutionContext.Implicits.global
import scala.scalajs.js
import scala.scalajs.js.JSConverters.*
import scala.scalajs.js.annotation.{JSExport, JSExportTopLevel}

/** The editor of the Word profile (WL2 of docs/WORD-LEVEL-PLAN.md) for `document-editor.spec.mjs`:
  * [[DocumentSample]] or an empty document in a `DocumentEditor`, in German or English, and what
  * the tests read back. Only for tests, never published.
  */
@JSExportTopLevel("documentEditorFixtures")
object DocumentEditorFixtures:

  private var editor: DocumentEditor = null
  private var changes                = 0

  /** Mounts an editor; `sample` puts the document sample in it, else it starts empty. With `words`
    * it checks spelling against that list, in every language, in place of the browser's. With
    * `view` (`flow`, `page` or `flow-only`) it gets the page module's addition and starts as the
    * view says (WL5); `prose` then puts that many sections of about a page of prose in it, with a
    * section break before every third.
    */
  @JSExport
  def mount(
      container: dom.Element,
      language: String,
      sample: Boolean,
      words: js.UndefOr[js.Array[String]] = js.undefined,
      view: js.UndefOr[String] = js.undefined,
      prose: Int = 0
  ): String =
    dispose()
    val start = view.toOption match
      case Some("page")      => DocumentViewOption.Page
      case Some("flow-only") => DocumentViewOption.FlowOnly
      case _                 => DocumentViewOption.Flow
    val options = DocumentEditorOptions(
      text = ActionText.forLanguage(language),
      view = start,
      pages = view.toOption.map(_ => PageViews.pages()),
      additions = view.toOption.fold(Vector.empty)(_ =>
        Vector(PageActions, HeaderFooterActions, ReferenceActions, MailingsActions)
      ),
      name = "Dokument",
      spelling = words.toOption.map { list =>
        val known = list.toSet
        SpellChecker.ofWords(Map(None -> known, Some("en") -> known, Some("de") -> known))
      }
    )
    val source =
      if prose > 0 then
        val profile   = Pages.profile(options.profile)
        val generator = NodeIdGenerator.sequential("s")
        val resolved  = ExtensionResolver.resolve(profile.extensions(generator)) match
          case Right(value) => value
          case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))
        val starts = (1 until prose).collect {
          case at if at % 3 == 0 => at -> SectionStart.NextPage
        }.toMap
        DocumentJson
          .encodeToString(
            PageDocument.generate(resolved.schema, generator, prose, starts),
            profile.json
          )
          .toOption
      else if !sample then None
      else
        val profile  = options.profile
        val resolved = ExtensionResolver.resolve(
          profile.extensions(NodeIdGenerator.sequential("s"))
        ) match
          case Right(value) => value
          case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))
        DocumentJson.encodeToString(DocumentSample.document(resolved.schema), profile.json).toOption
    DocumentEditor.mount(container, source, options) match
      case Right(mounted) =>
        editor = mounted
        changes = 0
        editor.onChange(_ => changes += 1)
        ""
      case Left(error) => error

  // The review of the editor [[mountReview]] mounted last (WL8).
  private var review: ember.editor.reviewactions.ReviewViewState = null
  private val reviewer                                           = new ReviewFixtures.Who()

  /** Mounts the editor with the review (WL8, D-WL202): the review's profile addition, its group and
    * `BrowserReview` over the view. `author` edits until [[actAs]] names another; the clock stands
    * still at 2027-01-15 08:00 UTC.
    */
  @JSExport
  def mountReview(container: dom.Element, language: String, author: String): String =
    dispose()
    reviewer.current = ReviewFixtures.author(author)
    review = new ember.editor.reviewactions.ReviewViewState()
    val options = DocumentEditorOptions(
      text = ActionText.forLanguage(language),
      name = "Dokument",
      profile = new DocumentProfile(additions = Vector(ReviewFixtures.addition(reviewer))),
      additions = Vector(new ember.editor.browserreview.BrowserReview(review))
    )
    DocumentEditor.mount(container, None, options) match
      case Right(mounted) =>
        editor = mounted
        changes = 0
        editor.onChange(_ => changes += 1)
        ""
      case Left(error) => error

  /** Edits as another author from now on. */
  @JSExport
  def actAs(author: String): Unit = reviewer.current = ReviewFixtures.author(author)

  /** Shows the review another way: `all-markup`, `simple-markup`, `final` or `original`. */
  @JSExport
  def reviewDisplay(key: String): Unit =
    ember.editor.review.ReviewDisplay.of(key).foreach(display => review.display = display)

  /** The document's changes and threads, as the pane lists them. */
  @JSExport
  def reviewOverview(): String = ReviewFixtures.overview(editor.session.document)

  /** The pictures of the last file [[mountDocx]] read, by the address the document holds. */
  private var docxStore: DocxMediaStore.InMemory = DocxMediaStore.inMemory()

  /** Mounts the editor with pages over a DOCX file that `ember-docx` reads in the browser, the Word
    * profile with its DOCX addition: Ember's page view of a file beside another program's rendering
    * of it (docs/WORD-LEVEL-PLAN.md, appendix R; `tools/libreoffice`). `base64` is the file. Its
    * pictures stay in memory under relative addresses (`media/1.png`), which [[docxMedia]] gives
    * with their bytes for the page to serve. Resolves to "" or the error.
    */
  @JSExport
  def mountDocx(
      container: dom.Element,
      base64: String,
      language: String = "de"
  ): js.Promise[String] =
    mountWord(container, base64, language)((bytes, schema, store, generator) =>
      DocxImport.read(bytes, schema, store, generator).map(_.map(_.document).left.map(_.kind))
    )

  /** Mounts the editor with pages over an ODT file that `ember-odt` reads in the browser, as
    * [[mountDocx]] does a DOCX file (docs/WORD-LEVEL-PLAN.md, 5.13 and appendix W).
    */
  @JSExport
  def mountOdt(
      container: dom.Element,
      base64: String,
      language: String = "de"
  ): js.Promise[String] =
    mountWord(container, base64, language)((bytes, schema, store, generator) =>
      OdtImport.read(bytes, schema, store, generator).map(_.map(_.document).left.map(_.kind))
    )

  private def mountWord(container: dom.Element, base64: String, language: String)(
      read: (Array[Byte], Schema, DocxMediaStore, NodeIdGenerator) => scala.concurrent.Future[
        Either[String, Document]
      ]
  ): js.Promise[String] =
    dispose()
    val pages   = PageViews.pages()
    val options = DocumentEditorOptions(
      text = ActionText.forLanguage(language),
      view = DocumentViewOption.Page,
      pages = Some(pages),
      additions = Vector(PageActions, HeaderFooterActions, ReferenceActions, MailingsActions),
      name = "Dokument",
      profile = new DocumentProfile(additions = Vector(DocxFormat.addition()))
    )
    val profile   = pages.profile(options.profile)
    val generator = NodeIdGenerator.sequential("d")
    val bytes     = java.util.Base64.getDecoder.decode(base64)
    docxStore = DocxMediaStore.inMemory()
    ExtensionResolver.resolve(profile.extensions(generator)) match
      case Left(errors)    => js.Promise.resolve[String](errors.map(_.render).mkString("; "))
      case Right(resolved) =>
        read(bytes, resolved.schema, docxStore, generator).map {
          case Left(error)     => s"import: $error"
          case Right(imported) =>
            DocumentJson.encodeToString(imported, profile.json) match
              case Left(error) => s"json: $error"
              case Right(json) =>
                DocumentEditor.mount(container, Some(json), options) match
                  case Right(mounted) =>
                    editor = mounted
                    changes = 0
                    editor.onChange(_ => changes += 1)
                    ""
                  case Left(error) => error
        }.toJSPromise

  /** The pictures of the file [[mountDocx]] or [[mountOdt]] read last: address to Base64. */
  @JSExport
  def docxMedia(): js.Dictionary[String] =
    js.Dictionary(
      docxStore.entries.view.mapValues(java.util.Base64.getEncoder.encodeToString).toSeq*
    )

  @JSExport
  def dispose(): Unit =
    if editor != null then editor.dispose()
    editor = null

  @JSExport
  def json(): String = editor.json

  @JSExport
  def changeCount(): Int = changes

  @JSExport
  def focus(): Unit = editor.focus()

  @JSExport
  def setEditable(on: Boolean): Unit = editor.editable = on

  private def runsOf(document: DocumentRead, block: NodeId): Vector[TextNode] =
    Flow.runs(document, block).flatMap(document.node).collect { case run: TextNode => run }.toVector

  private def pointAt(document: DocumentRead, block: NodeId, offset: Int): Option[Point] =
    var left = offset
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

  /** The text of every block of the body, in order. */
  @JSExport
  def texts(): js.Array[String] =
    val document = editor.session.document
    js.Array(
      document
        .childrenOf(document.rootId)
        .map(block => runsOf(document, block).map(_.text).mkString)*
    )

  /** Selects from an offset of one block's text to an offset of another's. */
  @JSExport
  def select(fromBlock: Int, fromOffset: Int, toBlock: Int, toOffset: Int): Boolean =
    val document = editor.session.document
    val blocks   = document.childrenOf(document.rootId)
    (for
      from <- blocks.lift(fromBlock).flatMap(pointAt(document, _, fromOffset))
      to   <- blocks.lift(toBlock).flatMap(pointAt(document, _, toOffset))
    yield editor.session.update(_.select(RangeSelection(from, to)): Unit).isRight &&
      editor.selection.write(editor.session.selection, WriteIntent.Explicit) != null)
      .getOrElse(false)

  /** Inserts a footnote at an offset of a block's text with `text` in it, through the command of
    * the Insert group; the caret stays in the note (WL6).
    */
  @JSExport
  def footnote(block: Int, offset: Int, text: String): Boolean =
    select(block, offset, block, offset) &&
      editor.session.dispatch(NoteCommands.InsertNote, NoteKind.Footnote).isRight &&
      editor.session.dispatch(ember.editor.richtext.RichText.InsertText, text).isRight &&
      editor.selection.write(editor.session.selection, WriteIntent.Explicit) != null

  /** Inserts a picture of 120 by 80 px at an offset of a block's text, in its line, and selects it
    * as a node (WL9).
    */
  @JSExport
  def picture(block: Int, offset: Int): Boolean =
    val image = ember.editor.image.ImageNode(
      NodeId("picture-1"),
      ember.editor.image.MediaReference(
        ember.editor.image.MediaUrlPolicy.default.parse("/media/assets/fixture.png").toOption.get,
        None
      ),
      "Bild",
      None,
      ember.editor.image.PositivePixels.parse(120),
      ember.editor.image.PositivePixels.parse(80)
    )
    select(block, offset, block, offset) &&
    editor.session.dispatch(ember.editor.image.ImageCommands.InsertImage, image).isRight && {
      val document = editor.session.document
      val placed   = document.nodes.collectFirst {
        case inserted: ember.editor.image.ImageNode if inserted.alt == "Bild" => inserted.id
      }
      placed.exists(id =>
        editor.session.update(_.select(NodeSelection(Set(id))): Unit).isRight &&
          editor.selection.write(editor.session.selection, WriteIntent.Explicit) != null
      )
    }

  /** The text of each note of the document, in order. */
  @JSExport
  def noteTexts(): js.Array[String] =
    val document = editor.session.document
    val notes    = document
      .subtreeOf(document.rootId)
      .filter(id => document.node(id).exists(_.isInstanceOf[NoteNode]))
    js.Array(
      notes.toVector.map(note =>
        document
          .subtreeOf(note)
          .flatMap(document.node)
          .collect { case t: TextNode => t.text }
          .mkString
      )*
    )

  /** The resolved format of a block's first run and the block, as JSON. */
  @JSExport
  def formatOf(block: Int): String =
    val document = editor.session.document
    val id       = document.childrenOf(document.rootId)(block)
    val context  = editor.options.profile.resolver.contextOf(document)
    val format   = context.block(document, id)
    val run = document.childrenOf(id).flatMap(document.node).collectFirst { case run: TextNode =>
      context.run(document, run.id)
    }
    js.JSON.stringify(
      js.Dynamic.literal(
        style = format.style.fold("")(_.value),
        align = format.alignment.toString,
        indentStart = format.indentStart.toEmu,
        firstLine = format.firstLineIndent.toEmu,
        indentEnd = format.indentEnd.toEmu,
        tabs = js.Array(format.tabStops.map(stop => s"${stop.align}@${stop.position.toEmu}")*),
        spaceAfter = format.spaceAfter.toEmu,
        lineSpacing = format.lineSpacing.fold("")(_.toString),
        bold = run.exists(_.bold),
        italic = run.exists(_.italic),
        underline = run.flatMap(_.underlineStyle).fold("")(_.kind.toString),
        size = run.flatMap(_.size).fold(0)(_.toEmu),
        font = run.flatMap(_.font).fold("")(_.name),
        color = run.map(_.color).fold("")(_.toString)
      )
    )

  /** Shows pages or the continuous surface; whether pages show afterwards. */
  @JSExport
  def showPages(on: Boolean): Boolean = editor.showPages(on)

  @JSExport
  def showsPages(): Boolean = editor.showsPages

  @JSExport
  def canShowPages(): Boolean = editor.canShowPages

  /** The scale of the pages. */
  @JSExport
  def zoom(): Double = editor.zoom

  @JSExport
  def setZoom(value: Double): Double =
    editor.setZoom(value)
    editor.zoom

  /** The language at the caret as the status bar reads it, or "". */
  @JSExport
  def language(): String = editor.documentStatus.language.getOrElse("")

  /** The text of every text block of the body, lists' and tables' among them. */
  @JSExport
  def textBlocks(): js.Array[String] =
    val document = editor.session.document
    js.Array(
      Flow
        .blocks(document, document.rootId)
        .map(block => runsOf(document, block).map(_.text).mkString)
        .toSeq*
    )

  /** The words of the body as the status bar counts them. */
  @JSExport
  def words(): Int = editor.documentStatus.words

  /** The number of pages, or -1 without pages. */
  @JSExport
  def pageCount(): Int = editor.pages.fold(-1)(_.pageCount)

  /** The selection as block and offset of its anchor and its focus, or empty. */
  @JSExport
  def selection(): js.Array[Int] =
    val document                                = editor.session.document
    val blocks                                  = document.childrenOf(document.rootId)
    def place(point: Point): Option[(Int, Int)] = point match
      case Point.Text(run, offset, _) =>
        blocks.zipWithIndex.collectFirst(Function.unlift { (block, at) =>
          val runs   = runsOf(document, block)
          val before = runs.takeWhile(_.id != run)
          if before.length == runs.length then None
          else Some(at -> (before.map(_.text.length).sum + offset))
        })
      // Between a block's inline children, after a note's reference or a field: the text before.
      case Point.Children(parent, index, _) =>
        blocks.zipWithIndex.collectFirst(Function.unlift { (block, at) =>
          Option.when(block == parent)(
            at -> document
              .childrenOf(parent)
              .take(index)
              .flatMap(document.node)
              .collect { case run: TextNode => run.text.length }
              .sum
          )
        })
    editor.session.selection match
      case Some(range: RangeSelection) =>
        (for
          anchor <- place(range.anchor)
          focus  <- place(range.focus)
        yield js.Array(anchor._1, anchor._2, focus._1, focus._2)).getOrElse(js.Array())
      case _ => js.Array()

  /** The page a block is on, from 0, or -1. */
  @JSExport
  def pageOf(block: Int): Int =
    val document = editor.session.document
    (for
      pages <- editor.pages
      id    <- document.childrenOf(document.rootId).lift(block)
      page  <- pages.pageOfNode(id)
    yield page).getOrElse(-1)

  /** Per block of the body its kind, the first and the last page it stands on, and the length of
    * its text: where the timing run of WL5.6 types.
    */
  @JSExport
  def blockPlaces(): js.Array[js.Dictionary[Any]] =
    val document = editor.session.document
    val onPages  = editor.pages
      .collect { case view: PageView => view.layout }
      .fold(Map.empty[NodeId, Vector[Int]])(layout =>
        layout.pages.zipWithIndex
          .flatMap((page, at) =>
            page.regions.flatMap(_.columns).flatMap(_.fragments).map(_.block -> at)
          )
          .groupMap(_._1)(_._2)
      )
    js.Array(document.childrenOf(document.rootId).map { id =>
      val pages = onPages.getOrElse(id, Vector.empty)
      js.Dictionary[Any](
        "kind"   -> document.node(id).fold("")(_.getClass.getSimpleName.stripSuffix("Node")),
        "first"  -> pages.minOption.getOrElse(-1),
        "last"   -> pages.maxOption.getOrElse(-1),
        "length" -> runsOf(document, id).map(_.text.length).sum
      )
    }*)

  /** How long the page view took over the last commit it laid out, in milliseconds, or -1 without
    * pages: the timing run tells the view's part of a keystroke from the engine's (WL5.6).
    */
  @JSExport
  def projectMillis(): Double =
    editor.pages.collect { case view: PageView => view.lastProjectMillis }.getOrElse(-1.0)

  /** Undoes the last step. */
  @JSExport
  def undo(): Boolean = editor.history.undo().exists(identity)

  /** The words underlined as misspelt, in order. */
  @JSExport
  def misspelt(): js.Array[String] =
    val document = editor.session.document
    js.Array(
      editor.decorations.current
        .segments(document)
        .toVector
        .flatMap { (run, segments) =>
          val text = document.node(run).collect { case t: TextNode => t.text }.getOrElse("")
          segments.map(segment => text.slice(segment.start, segment.end))
        }
        .sorted*
    )
