package ember.editor.fxpage

import ember.editor.clipboard.*
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.*
import ember.editor.fx.*
import ember.editor.fxdocument.FxDocumentViews
import ember.editor.fxinput.{FxCompositionGate, FxEditorInput, FxInputOptions}
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.history.{History, HistoryConfig}
import ember.editor.layout.Pages
import ember.editor.list.{ListItemNode, ListKind, ListNode}
import ember.editor.richtext.*
import ember.editor.section.{SectionNode, SectionStart}
import ember.editor.table.{TableCellNode, TableNode, TableRowNode}
import javafx.event.Event
import javafx.scene.Scene
import javafx.scene.input.*
import javafx.stage.Stage

import scala.jdk.CollectionConverters.*

/** A clipboard in memory, so that the tests never touch the person's own. */
final class MemoryClipboard extends ClipboardPort:
  var data: Option[ClipboardData]                   = None
  def read(): Either[ClipboardError, ClipboardData] = data.toRight(ClipboardError("empty"))
  def write(value: ClipboardData): Either[ClipboardError, Unit] =
    data = Some(value)
    Right(())

/** A generated document of the Word profile, after spike S-WL2's: sections of about one page, each
  * a heading and seven paragraphs of German prose with strong and emphasised runs; every fourth
  * section has a list, every sixth a table. Seeded, so every run gets the same text. `breaks` puts
  * a section break before every such section, each with its start.
  */
object FxPageDocument:

  private val words = Vector(
    "Ember",
    "setzt",
    "jede",
    "Seite",
    "aus",
    "Fragmenten",
    "zusammen",
    "und",
    "ein",
    "Absatz",
    "der",
    "über",
    "den",
    "Seitenrand",
    "reicht",
    "steht",
    "in",
    "zwei",
    "Elementen",
    "mit",
    "geteiltem",
    "Text",
    "die",
    "Zeilen",
    "bricht",
    "Fluss",
    "selbst",
    "das",
    "Dokument",
    "bleibt",
    "einzige",
    "Wahrheit",
    "Auswahl",
    "Eingabe",
    "Rechtschreibung",
    "Größe",
    "Überschrift",
    "Straße",
    "Äpfel",
    "für",
    "schnell",
    "genau",
    "lange",
    "kurz",
    "Satz",
    "Wort",
    "Taste",
    "Maus",
    "rollen",
    "tippen",
    "löschen",
    "teilen",
    "Fußnote",
    "Kopfzeile",
    "Tabelle",
    "Liste",
    "Formatvorlage",
    "Einzug",
    "Abstand",
    "Blocksatz"
  )

  def generate(
      schema: Schema,
      generator: NodeIdGenerator,
      sections: Int,
      breaks: Map[Int, SectionStart] = Map.empty
  ): Document =
    val random         = new scala.util.Random(42)
    val nodes          = Vector.newBuilder[EditorNode]
    def next(): NodeId = generator.next(_ => false)
    val root           = next()
    val head           = next()

    def sentence(): String =
      val count = 6 + random.nextInt(14)
      val text  = Vector.fill(count)(words(random.nextInt(words.length))).mkString(" ")
      text.head.toUpper.toString + text.tail + "."

    def run(text: String, marks: MarkSet = MarkSet.empty): NodeId =
      val id = next()
      nodes += TextNode(id, text, marks)
      id

    def paragraph(sentences: Int, marked: Int): NodeId =
      val id   = next()
      val text = Vector.fill(sentences)(sentence())
      val runs = marked match
        case 1 if sentences >= 3 =>
          Vector(
            run(text.head + " "),
            run(text(1), MarkSet.of(StandardMarks.Strong)),
            run(" " + text.drop(2).mkString(" "))
          )
        case 2 if sentences >= 2 =>
          Vector(
            run(text.init.mkString(" ") + " "),
            run(text.last, MarkSet.of(StandardMarks.Emphasis))
          )
        case _ => Vector(run(text.mkString(" ")))
      nodes += ParagraphNode(id, runs)
      id

    def heading(index: Int): NodeId =
      val id = next()
      nodes += HeadingNode(
        id,
        Vector(run(s"Abschnitt ${index + 1}: ${sentence().dropRight(1)}")),
        HeadingLevel.H2
      )
      id

    def list(): NodeId =
      val id    = next()
      val items = Vector.fill(4) {
        val item = next()
        nodes += ListItemNode(item, Vector(paragraph(1, 0)))
        item
      }
      nodes += ListNode(id, items, ListKind.Unordered)
      id

    def table(): NodeId =
      val id   = next()
      val rows = Vector.tabulate(4) { row =>
        val rowId = next()
        val cells = Vector.tabulate(3) { column =>
          val cell = next()
          val text = if row == 0 then s"Spalte ${column + 1}" else sentence()
          val para = next()
          nodes += ParagraphNode(para, Vector(run(text)))
          nodes += TableCellNode(cell, Vector(para), header = row == 0)
          cell
        }
        nodes += TableRowNode(rowId, cells)
        rowId
      }
      nodes += TableNode(id, rows, header = true)
      id

    val blocks = Vector.newBuilder[NodeId]
    (0 until sections).foreach { section =>
      breaks.get(section).foreach { start =>
        val marker = next()
        nodes += SectionNode.of(marker, start)
        blocks += marker
      }
      blocks += heading(section)
      (0 until 7).foreach { index =>
        blocks += paragraph(3 + random.nextInt(5), (section + index) % 3)
        if index == 2 && section % 4 == 1 then blocks += list()
        if index == 4 && section % 6 == 2 then blocks += table()
      }
    }
    nodes += RootNode(root, blocks.result())
    nodes += DefaultTemplate.headOf(head)
    nodes ++= DefaultTemplate.nodes
    Document.build(schema, root, nodes.result(), Some(head)) match
      case Right(value)     => value
      case Left(violations) => sys.error(violations.map(_.render).mkString("; "))

/** A session of the Word profile with pages over [[FxPageDocument]], shown in pages or as one
  * continuous flow, with FX4's input on the view. On the JavaFX application thread.
  */
final class FxPageEditor(
    sections: Int,
    options: FxViewOptions = FxViewOptions(),
    clipboardPort: ClipboardPort = new MemoryClipboard,
    breaks: Map[Int, SectionStart] = Map.empty,
    content: Option[(Schema, NodeIdGenerator) => Document] = None
):

  val profile: DocumentProfile   = Pages.profile()
  val generator: NodeIdGenerator = NodeIdGenerator.sequential("n")
  val history: History           = new History(HistoryConfig.default)
  val gate: FxCompositionGate    = new FxCompositionGate()
  var errors: Vector[String]     = Vector.empty

  private val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(FxPageEditor.extensions(profile, generator, history)) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  val session: EditorSession =
    val config = resolved.sessionConfig(errorSink = error => errors :+= error.render)
    EditorSession.create(
      content.fold(FxPageDocument.generate(resolved.schema, generator, sections, breaks))(
        _(resolved.schema, generator)
      ),
      resolved,
      config.copy(preCommitRules = config.preCommitRules :+ gate.rule)
    ) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  profile.labels.follow(session)

  val views: FxDocumentViews = FxDocumentViews.of(profile)
  val pages: FxPageViews     = FxPageViews.of(profile, "de")

  val codec: ClipboardCodec = new ClipboardCodec(
    "ember.document",
    resolved.schema,
    profile.json,
    profile.html,
    profile.htmlImport,
    htmlPolicy = profile.htmlPolicy
  )

  private var currentView: FxDocumentView = null
  private var following: Subscription     = Subscription.cancelled
  private var currentInput: FxEditorInput = null

  /** Called with the new view after [[show]] swapped the view, so that the host puts it in. */
  var onSwap: FxDocumentView => Unit = _ => ()

  def view: FxDocumentView = currentView

  /** The page root, while the page view is shown. */
  def column: FxPageColumn =
    FxPageViews.column(currentView).getOrElse(sys.error("The flow view is shown: no pages"))

  def paged: Boolean = FxPageViews.column(currentView).isDefined

  def input: FxEditorInput = currentInput

  /** Shows the session in pages or as one continuous flow; the session, its selection and its
    * history stay.
    */
  def show(paged: Boolean): Unit =
    if currentView == null || paged != this.paged then
      if currentView != null then
        following.dispose()
        currentInput.dispose()
        currentView.dispose()
      currentView = FxDocumentView.create(
        session,
        if paged then pages.paged(views.support) else pages.flow(views.support),
        FxDocumentViews.theme,
        options
      )
      val inPages = FxPageViews.attach(currentView)
      val inFlow  = FxPageViews.attachFlow(currentView)
      following = Subscription { () =>
        inPages.dispose()
        inFlow.dispose()
      }
      currentInput = FxEditorInput.attach(
        currentView,
        FxInputOptions(
          history = Some(history),
          clipboard = Some(codec),
          clipboardPort = clipboardPort,
          composition = gate,
          errors = error => errors :+= error
        )
      )
      onSwap(currentView)

  show(paged = true)

  def dispose(): Unit =
    following.dispose()
    currentInput.dispose()
    currentView.dispose()
    profile.labels.unfollow(session)
    session.dispose()

object FxPageEditor:

  def extensions(
      profile: DocumentProfile,
      generator: NodeIdGenerator,
      history: History = new History(HistoryConfig.default)
  ): Vector[Extension] =
    profile.extensions(generator) ++ Vector(history, new ClipboardExtension(generator))

/** The page view in a window, for the tests. Everything that touches JavaFX runs through [[fx]]. */
final class FxPageFixture(
    sections: Int,
    cull: Boolean = false,
    width: Double = 900,
    height: Double = 900,
    breaks: Map[Int, SectionStart] = Map.empty,
    content: Option[(Schema, NodeIdGenerator) => Document] = None
):

  FxTestRuntime.ensureStarted()

  val clipboard = new MemoryClipboard

  var editor: FxPageEditor = null
  var stage: Stage         = null

  fx {
    editor = new FxPageEditor(
      sections,
      FxViewOptions(cull = cull, blink = false, caretWhenUnfocused = true),
      clipboard,
      breaks,
      content
    )
    stage = new Stage()
    stage.setScene(new Scene(editor.view.node, width, height))
    editor.onSwap = view =>
      stage.getScene.setRoot(view.node)
      view.content.requestFocus()
    stage.show()
    editor.view.content.requestFocus()
  }
  settle()

  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait(60L)(body)

  def settle(): Unit =
    (1 to 3).foreach { _ =>
      fx {
        stage.getScene.getRoot.applyCss()
        stage.getScene.getRoot.layout()
      }
      Thread.sleep(30)
    }

  def dispose(): Unit = fx {
    editor.dispose()
    stage.close()
  }

  def column: FxPageColumn = editor.column

  /** The first thing that is not sound, `None` if the pages are. */
  def sound(): Option[String] = fx(FxPageCheck.problems(editor))

  /** The first paragraph split by a page edge: its block and the page its first part is on. */
  def split: (NodeId, Int) =
    fx(FxPagePlaces.splitParagraphFrom(editor, 0)).getOrElse(sys.error("no split paragraph"))

  def block(id: NodeId): FxTextBlock = fx(editor.view.textBlock(id).get)

  def range(id: NodeId, part: Int): (Int, Int) = fx(FxPagePlaces.partRange(editor, id, part))

  def text(id: NodeId): String = fx(editor.view.textBlock(id).map(_.plainText).getOrElse(""))

  def caretAt(id: NodeId, index: Int): Unit =
    fx(FxPagePlaces.caret(editor, id, index))
    settle()

  def select(from: (NodeId, Int), to: (NodeId, Int)): Unit =
    fx {
      val anchor = FxPagePlaces.point(editor, from._1, from._2)
      val focus  = FxPagePlaces.point(editor, to._1, to._2)
      editor.session
        .update(_.select(RangeSelection(anchor, focus)): Unit)
        .left
        .foreach(e => sys.error(e.render))
    }
    settle()

  /** The selection's anchor and focus as (block, index). */
  def selection: Option[((NodeId, Int), (NodeId, Int))] = fx {
    editor.session.selection.collect { case range: RangeSelection => range }.flatMap { range =>
      for
        a <- editor.view.positions.locate(range.anchor)
        f <- editor.view.positions.locate(range.focus)
      yield ((a.block, a.index), (f.block, f.index))
    }
  }

  def caret: Option[(NodeId, Int)] = selection.collect { case (a, f) if a == f => f }

  /** The page the caret is drawn on. */
  def caretPage: Int = fx {
    FxPositionMap
      .caretBox(editor.view.caretElements)
      .map((_, top, bottom) => column.pageIndexAt((top + bottom) / 2))
      .getOrElse(-1)
  }

  def key(code: KeyCode, shift: Boolean = false, shortcut: Boolean = false): Unit =
    fx(FxPageEvents.key(editor, code, shift, shortcut))
    settle()

  def typeText(value: String): Unit =
    value.foreach(c => fx(FxPageEvents.typed(editor, c.toString)))
    settle()

  def ime(committed: String, composed: String = "", caret: Int = -1): Unit =
    fx(FxPageEvents.ime(editor, committed, composed, caret))
    settle()

  def scenePoint(id: NodeId, index: Int, atLineEnd: Boolean = false): (Double, Double) =
    fx(FxPagePlaces.scenePoint(editor, id, index, atLineEnd))

  def click(at: (Double, Double), shift: Boolean = false): Unit =
    fx(FxPageEvents.click(editor, at, shift))
    settle()

  def drag(from: (Double, Double), to: (Double, Double)): Unit =
    fx {
      FxPageEvents.mouse(editor, MouseEvent.MOUSE_PRESSED, from)
      FxPageEvents.mouse(
        editor,
        MouseEvent.MOUSE_DRAGGED,
        ((from._1 + to._1) / 2, (from._2 + to._2) / 2)
      )
      FxPageEvents.mouse(editor, MouseEvent.MOUSE_DRAGGED, to)
      FxPageEvents.mouse(editor, MouseEvent.MOUSE_RELEASED, to)
    }
    settle()

  /** Scrolls the edge between a page and the next into the viewport's middle. */
  def showEdge(page: Int): Unit =
    fx(FxPagePlaces.scrollToMiddle(editor, column.pageTop(page + 1) - column.options.gap / 2))
    settle()

  /** Shows the session in pages or as one continuous flow. */
  def show(paged: Boolean): Unit =
    fx(editor.show(paged))
    settle()

  /** Scrolls a page into the viewport. */
  def showPage(page: Int): Unit =
    fx(FxPagePlaces.scrollToPage(editor, page))
    settle()

  /** Runs a command on the session. */
  def dispatch[A](command: EditorCommand[A], payload: A): Unit =
    fx(editor.session.dispatch(command, payload)) match
      case Right(_)    => settle()
      case Left(error) => throw new AssertionError(error.render)

object FxPageFixture:

  def using[A](fixture: => FxPageFixture)(body: FxPageFixture => A): A =
    val created = fixture
    try body(created)
    finally created.dispose()

/** Events as the platform delivers them, fired at the editor's content (after FX4's fixture). */
object FxPageEvents:

  private val mac = System.getProperty("os.name", "").toLowerCase.contains("mac")

  def key(
      editor: FxPageEditor,
      code: KeyCode,
      shift: Boolean = false,
      shortcut: Boolean = false
  ): Unit =
    val text = if code.isLetterKey || code.isDigitKey then code.getChar.toLowerCase else ""
    Event.fireEvent(
      editor.view.content,
      new KeyEvent(
        KeyEvent.KEY_PRESSED,
        KeyEvent.CHAR_UNDEFINED,
        text,
        code,
        shift,
        shortcut && !mac,
        false,
        shortcut && mac
      )
    )

  def typed(editor: FxPageEditor, character: String): Unit =
    Event.fireEvent(
      editor.view.content,
      new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, false, false, false)
    )

  def mouse(
      editor: FxPageEditor,
      kind: javafx.event.EventType[MouseEvent],
      at: (Double, Double),
      clicks: Int = 1,
      shift: Boolean = false
  ): Unit =
    val down = kind != MouseEvent.MOUSE_RELEASED
    Event.fireEvent(
      editor.view.content,
      new MouseEvent(
        kind,
        at._1,
        at._2,
        at._1,
        at._2,
        MouseButton.PRIMARY,
        clicks,
        shift,
        false,
        false,
        false,
        down,
        false,
        false,
        false,
        false,
        kind != MouseEvent.MOUSE_DRAGGED,
        null
      )
    )

  def click(editor: FxPageEditor, at: (Double, Double), shift: Boolean = false): Unit =
    mouse(editor, MouseEvent.MOUSE_PRESSED, at, shift = shift)
    mouse(editor, MouseEvent.MOUSE_RELEASED, at, shift = shift)

  def ime(editor: FxPageEditor, committed: String, composed: String = "", caret: Int = -1): Unit =
    Event.fireEvent(
      editor.view.content,
      new InputMethodEvent(
        InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
        (if composed.isEmpty then Nil
         else List(new InputMethodTextRun(composed, InputMethodHighlight.UNSELECTED_RAW))).asJava,
        committed,
        if caret < 0 then composed.length else caret
      )
    )

/** Places in the pages: split paragraphs, where an index is drawn. */
object FxPagePlaces:

  /** The first paragraph split by a page edge at or after a page: its block and the page its first
    * part is on.
    */
  def splitParagraphFrom(editor: FxPageEditor, page: Int): Option[(NodeId, Int)] =
    val pages = editor.column.layout.pages
    (page until pages.length).iterator
      .flatMap { index =>
        pages(index).fragments
          .find(f => f.part == 0 && f.to.isDefined && isParagraph(editor, f.block))
          .map(f => (f.block, index))
      }
      .nextOption()

  def isParagraph(editor: FxPageEditor, id: NodeId): Boolean =
    editor.session.document.node(id).exists(_.isInstanceOf[ParagraphNode])

  /** The model index range of a split block's part. */
  def partRange(editor: FxPageEditor, block: NodeId, part: Int): (Int, Int) =
    val fragments = editor.view.textBlock(block).get.fragments
    fragments.lift(part).getOrElse(fragments.last).range

  def point(editor: FxPageEditor, block: NodeId, index: Int): Point =
    editor.view.positions.pointAt(FxLocation(block, index)).get

  /** Puts the caret at a location, through the session (no event). */
  def caret(editor: FxPageEditor, block: NodeId, index: Int): Unit =
    val at = point(editor, block, index)
    editor.session
      .update(_.select(RangeSelection(at, at)): Unit)
      .left
      .foreach(e => sys.error(e.render))

  /** Where a location is drawn, in the scene's coordinates: the middle of its caret. */
  def scenePoint(
      editor: FxPageEditor,
      block: NodeId,
      index: Int,
      atLineEnd: Boolean = false
  ): (Double, Double) =
    val shape            = editor.view.positions.caretShape(FxLocation(block, index), atLineEnd)
    val (x, top, bottom) = FxPositionMap.caretBox(shape).get
    val scene            = editor.view.content.localToScene(x, (top + bottom) / 2)
    (scene.getX, scene.getY)

  /** Scrolls the view so that a height of the content is in the viewport's middle. */
  def scrollToMiddle(editor: FxPageEditor, y: Double): Unit =
    val pane    = editor.view.scrollPane
    val content = editor.view.content.getBoundsInLocal.getHeight
    val port    = pane.getViewportBounds.getHeight
    if content > port then
      pane.setVvalue(math.max(0.0, math.min(1.0, (y - port / 2) / (content - port))))

  /** Scrolls the view so that a page's top is at the viewport's top. */
  def scrollToPage(editor: FxPageEditor, page: Int): Unit =
    val pane    = editor.view.scrollPane
    val content = editor.view.content.getBoundsInLocal.getHeight
    val port    = pane.getViewportBounds.getHeight
    val top     = editor.column.pageTop(page) - editor.column.options.gap / 2
    if content > port then pane.setVvalue(math.max(0.0, math.min(1.0, top / (content - port))))

/** Documents with a list, a table or a quote longer than a page, for the containers across pages:
  * an opening paragraph, the container, a closing paragraph. Seeded.
  */
object FxContainerDocument:

  private val words = Vector(
    "Liste",
    "Tabelle",
    "Zeile",
    "Spalte",
    "Seite",
    "Rand",
    "Absatz",
    "Wort",
    "über",
    "unter",
    "Größe",
    "Straße",
    "schnell",
    "genau",
    "teilen",
    "Kopf",
    "Fuß",
    "Zelle",
    "Punkt",
    "Eintrag"
  )

  private final class Builder(generator: NodeIdGenerator):
    val random                       = new scala.util.Random(7)
    val nodes                        = Vector.newBuilder[EditorNode]
    def next(): NodeId               = generator.next(_ => false)
    def sentence(count: Int): String =
      val text = Vector.fill(count)(words(random.nextInt(words.length))).mkString(" ")
      text.head.toUpper.toString + text.tail + "."
    def paragraph(text: String): NodeId =
      val id  = next()
      val run = next()
      nodes += TextNode(run, text)
      nodes += ParagraphNode(id, Vector(run))
      id
    def done(schema: Schema, blocks: Vector[NodeId]): Document =
      val root = next()
      val head = next()
      nodes += RootNode(root, blocks)
      nodes += DefaultTemplate.headOf(head)
      nodes ++= DefaultTemplate.nodes
      Document.build(schema, root, nodes.result(), Some(head)) match
        case Right(value)     => value
        case Left(violations) => sys.error(violations.map(_.render).mkString("; "))

  /** A list of `items` items, each one paragraph of one or two lines. */
  def list(items: Int)(schema: Schema, generator: NodeIdGenerator): Document =
    val b       = new Builder(generator)
    val open    = b.paragraph(Vector.fill(6)(b.sentence(10)).mkString(" "))
    val id      = b.next()
    val entries = Vector.tabulate(items) { i =>
      val item = b.next()
      b.nodes += ListItemNode(
        item,
        Vector(b.paragraph(s"Eintrag ${i + 1}: " + b.sentence(8 + (i % 3) * 6)))
      )
      item
    }
    b.nodes += ListNode(id, entries, ListKind.Ordered)
    b.done(schema, Vector(open, id, b.paragraph(b.sentence(12))))

  /** A table of `rows` rows of three cells, the first `header` rows repeated on every page. */
  def table(rows: Int, header: Int = 1)(schema: Schema, generator: NodeIdGenerator): Document =
    val b    = new Builder(generator)
    val open = b.paragraph(Vector.fill(4)(b.sentence(10)).mkString(" "))
    val id   = b.next()
    val all  = Vector.tabulate(rows) { r =>
      val row   = b.next()
      val cells = Vector.tabulate(3) { c =>
        val cell = b.next()
        val text = if r < header then s"Spalte ${c + 1}"
        else s"Zeile ${r + 1}: " + b.sentence(3 + (r + c) % 5)
        b.nodes += TableCellNode(cell, Vector(b.paragraph(text)), header = r < header)
        cell
      }
      val format =
        if r < header then FormatSet.of(RepeatHeaderRow(true)) else FormatSet.empty
      b.nodes += TableRowNode(row, cells, format)
      row
    }
    b.nodes += TableNode(id, all, header = header > 0)
    b.done(schema, Vector(open, id, b.paragraph(b.sentence(12))))

  /** A quote of `paragraphs` paragraphs of a few lines each. */
  def quote(paragraphs: Int)(schema: Schema, generator: NodeIdGenerator): Document =
    val b      = new Builder(generator)
    val open   = b.paragraph(Vector.fill(6)(b.sentence(10)).mkString(" "))
    val id     = b.next()
    val inside = Vector.fill(paragraphs)(b.paragraph(Vector.fill(3)(b.sentence(10)).mkString(" ")))
    b.nodes += QuoteNode(id, inside)
    b.done(schema, Vector(open, id, b.paragraph(b.sentence(12))))
