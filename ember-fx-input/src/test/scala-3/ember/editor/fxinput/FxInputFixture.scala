package ember.editor.fxinput

import ember.editor.browser.*
import ember.editor.clipboard.*
import ember.editor.code.*
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.fxstandard.FxStandardViews
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.history.History
import ember.editor.image.*
import ember.editor.inputsupport.*
import ember.editor.link.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.standard.{ImageSemantics, StandardHtmlImport, StandardJsonSupport}
import ember.editor.table.*
import javafx.event.{Event, EventHandler}
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.input.*
import javafx.scene.layout.{Priority, VBox}
import javafx.stage.Stage

import scala.jdk.CollectionConverters.*

/** A clipboard in memory, so that the tests never touch the person's own. */
final class MemoryClipboard extends ClipboardPort:

  var data: Option[ClipboardData] = None
  var refuseWrites                = false
  var writes                      = 0

  def read(): Either[ClipboardError, ClipboardData] = data.toRight(ClipboardError("empty"))

  def write(value: ClipboardData): Either[ClipboardError, Unit] =
    if refuseWrites then Left(ClipboardError("refused"))
    else
      writes += 1
      data = Some(value)
      Right(())

/** A session with every standard extension, the history and the clipboard over a document of fixed
  * IDs, shown by a [[FxDocumentView]] in a window with a button after it, and an [[FxEditorInput]]
  * on it. Events are fired at the content as JavaFX would deliver them.
  *
  * Everything that touches JavaFX runs through [[fx]], on the JavaFX application thread.
  */
final class FxInputFixture(
    nodes: Vector[EditorNode],
    width: Double = 600,
    height: Double = 400,
    keys: ChordBindings = StandardInput.everythingKeys,
    tabPolicy: TabPolicy = TabPolicy.LeavesEditor,
    mode: EditorMode = EditorMode.Editable,
    files: Option[FxFileDrop => Either[ClipboardError, Unit]] = None
):

  var errors: Vector[String] = Vector.empty

  val generator: NodeIdGenerator = NodeIdGenerator.sequential("g")
  val history: History           = new History()
  val gate: FxCompositionGate    = new FxCompositionGate()

  val session: EditorSession =
    val resolved = ExtensionResolver.resolve(
      Vector(
        RichText(generator),
        history,
        new ClipboardExtension(generator),
        ListExtension(generator),
        LinkExtension(generator),
        ImageExtension(generator),
        CodeExtension(generator),
        TableExtension(generator)
      )
    ) match
      case Right(value)   => value
      case Left(problems) => throw new AssertionError(problems.map(_.render).mkString("; "))
    val config = resolved.sessionConfig(errorSink = error => errors :+= error.render)
    EditorSession.create(
      Document.unsafe(resolved.schema, NodeId("root"), nodes),
      resolved,
      config.copy(preCommitRules = config.preCommitRules :+ gate.rule)
    ) match
      case Right(value)   => value
      case Left(problems) => throw new AssertionError(problems.map(_.render).mkString("; "))

  val codec: ClipboardCodec = new ClipboardCodec(
    "standard/1",
    session.document.schema,
    StandardJsonSupport.everything(),
    ImageSemantics.everything,
    StandardHtmlImport.everything(LinkUrlPolicy.default, MediaUrlPolicy.default)
  )

  val clipboard: MemoryClipboard = new MemoryClipboard

  /** Whether the last key event fired was consumed by the editor. */
  var consumed = false

  var stage: Stage         = null
  var after: Button        = null
  var view: FxDocumentView = null
  var input: FxEditorInput = null

  fx {
    view = FxDocumentView.create(
      session,
      FxStandardViews.support,
      options = FxViewOptions(blink = false, caretWhenUnfocused = true)
    )
    input = FxEditorInput.attach(
      view,
      FxInputOptions(
        keys = keys,
        tabPolicy = tabPolicy,
        history = Some(history),
        clipboard = Some(codec),
        clipboardPort = clipboard,
        composition = gate,
        files = files,
        mode = mode,
        errors = error => errors :+= error
      )
    )
    // Registered after the input's own handlers: it sees whether they consumed the event.
    val record: EventHandler[Event] = event => consumed = event.isConsumed
    view.content.addEventHandler(KeyEvent.ANY, record)
    after = new Button("after")
    val box = new VBox(view.node, after)
    VBox.setVgrow(view.node, Priority.ALWAYS)
    stage = new Stage()
    stage.setScene(new Scene(box, width, height))
    stage.show()
  }
  settle()

  // -----------------------------------------------------------------------------------------

  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  def settle(): Unit =
    (1 to 3).foreach { _ =>
      fx {
        stage.getScene.getRoot.applyCss()
        stage.getScene.getRoot.layout()
      }
      Thread.sleep(30)
    }

  def dispose(): Unit =
    fx {
      input.dispose()
      stage.close()
      view.dispose()
      session.dispose()
    }

  // -----------------------------------------------------------------------------------------
  // The document

  def id(value: String): NodeId = NodeId(value)

  /** A text block's text in model indexes. */
  def text(block: String): String = fx(view.textBlock(id(block)).map(_.plainText).getOrElse(""))

  /** Every text block's text, one per line. */
  def texts: String = fx(
    view.textBlocks.map(b => view.textBlock(b).map(_.plainText).getOrElse("")).mkString("|")
  )

  def point(block: String, index: Int): Point =
    fx(view.positions.pointAt(FxLocation(id(block), index)).get)

  def caretAt(block: String, index: Int): Unit = select(block, index, block, index)

  def select(fromBlock: String, from: Int, toBlock: String, to: Int): Unit =
    val anchor = point(fromBlock, from)
    val focus  = point(toBlock, to)
    fx(
      session
        .update(_.select(RangeSelection(anchor, focus)): Unit)
        .left
        .foreach(e => throw new AssertionError(e.render))
    )
    settle()

  /** The selection's anchor and focus as (block, index). */
  def selection: Option[((String, Int), (String, Int))] =
    fx {
      session.selection.collect { case range: RangeSelection => range }.flatMap { range =>
        for
          a <- view.positions.locate(range.anchor)
          f <- view.positions.locate(range.focus)
        yield ((a.block.value, a.index), (f.block.value, f.index))
      }
    }

  def caret: Option[(String, Int)] = selection.collect { case (a, f) if a == f => f }

  def undoDepth: Int = fx(history.state.undo.length)

  /** The drawn caret: its x and its top and bottom, in the content's coordinates. */
  def caretBox: Option[(Double, Double, Double)] = fx(FxPositionMap.caretBox(view.caretElements))

  // -----------------------------------------------------------------------------------------
  // Events

  private val mac = FxKeyChords.isMac

  /** A key press, as the platform delivers it; `shortcut` is Ctrl, or Cmd on macOS. */
  def key(
      code: KeyCode,
      shift: Boolean = false,
      shortcut: Boolean = false,
      alt: Boolean = false
  ): Boolean =
    val text = if code.isLetterKey || code.isDigitKey then code.getChar.toLowerCase else ""
    fx {
      consumed = false
      Event.fireEvent(
        view.content,
        new KeyEvent(
          KeyEvent.KEY_PRESSED,
          KeyEvent.CHAR_UNDEFINED,
          text,
          code,
          shift,
          shortcut && !mac,
          alt,
          shortcut && mac
        )
      )
    }
    settle()
    consumed

  /** Typed text, one `KEY_TYPED` per code point, as JavaFX delivers it. */
  def typeText(value: String, control: Boolean = false, alt: Boolean = false): Unit =
    val points = value.codePoints.toArray.toVector
    points.foreach { codePoint =>
      fx {
        Event.fireEvent(
          view.content,
          new KeyEvent(
            KeyEvent.KEY_TYPED,
            new String(Character.toChars(codePoint)),
            "",
            KeyCode.UNDEFINED,
            false,
            control,
            alt,
            false
          )
        )
      }
    }
    settle()

  /** Where a model index is drawn, in the scene's coordinates: the middle of its caret. */
  def scenePoint(block: String, index: Int): (Double, Double) =
    fx {
      val shape          = view.positions.caretShape(FxLocation(id(block), index), false)
      val (x, top, bott) = FxPositionMap.caretBox(shape).get
      val scene          = view.content.localToScene(x, (top + bott) / 2)
      (scene.getX, scene.getY)
    }

  private def mouse(
      kind: javafx.event.EventType[MouseEvent],
      at: (Double, Double),
      clicks: Int,
      shift: Boolean,
      down: Boolean
  ): Unit =
    fx {
      Event.fireEvent(
        view.content,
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
    }

  def click(block: String, index: Int, clicks: Int = 1, shift: Boolean = false): Unit =
    val at = scenePoint(block, index)
    mouse(MouseEvent.MOUSE_PRESSED, at, clicks, shift, down = true)
    mouse(MouseEvent.MOUSE_RELEASED, at, clicks, shift, down = false)
    settle()

  def dragSelect(fromBlock: String, from: Int, toBlock: String, to: Int): Unit =
    val start = scenePoint(fromBlock, from)
    val end   = scenePoint(toBlock, to)
    mouse(MouseEvent.MOUSE_PRESSED, start, 1, false, down = true)
    mouse(
      MouseEvent.MOUSE_DRAGGED,
      ((start._1 + end._1) / 2, (start._2 + end._2) / 2),
      1,
      false,
      down = true
    )
    mouse(MouseEvent.MOUSE_DRAGGED, end, 1, false, down = true)
    mouse(MouseEvent.MOUSE_RELEASED, end, 1, false, down = false)
    settle()

  /** An input method's step. */
  def ime(committed: String, composed: String = "", caret: Int = -1): Unit =
    fx {
      Event.fireEvent(
        view.content,
        new InputMethodEvent(
          InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
          (if composed.isEmpty then Nil
           else List(new InputMethodTextRun(composed, InputMethodHighlight.UNSELECTED_RAW))).asJava,
          committed,
          if caret < 0 then composed.length else caret
        )
      )
    }
    settle()

  def undo(): Unit = key(KeyCode.Z, shortcut = true): Unit

  def redo(): Unit = key(KeyCode.Y, shortcut = true): Unit

object FxInputFixture:

  def paragraph(id: String, runs: (String, String)*): Vector[EditorNode] =
    ParagraphNode(NodeId(id), runs.map((runId, _) => NodeId(runId)).toVector) +:
      runs.map((runId, text) => TextNode(NodeId(runId), text): EditorNode).toVector

  def root(children: String*): RootNode = RootNode(NodeId("root"), children.map(NodeId(_)).toVector)

  /** `root > [p0 "Hallo Welt", p1 "Zweiter Absatz"]`. */
  val twoParagraphs: Vector[EditorNode] =
    root("p0", "p1") +: (paragraph("p0", "t0" -> "Hallo Welt") ++ paragraph(
      "p1",
      "t1" -> "Zweiter Absatz"
    ))

  def url(value: String): MediaUrl = MediaUrlPolicy.default.parse(value).toOption.get

  /** `root > [table t: (a b) / (c d)]`, a cell paragraph `<cell>p` with text `<cell>t`, and a
    * paragraph after it.
    */
  val table: Vector[EditorNode] =
    def cell(name: String, text: String): Vector[EditorNode] =
      TableCellNode(NodeId(name), Vector(NodeId(s"${name}p"))) +: paragraph(
        s"${name}p",
        s"${name}t" -> text
      )
    Vector(
      root("t", "after"),
      TableNode(NodeId("t"), Vector(NodeId("r0"), NodeId("r1"))),
      TableRowNode(NodeId("r0"), Vector(NodeId("a"), NodeId("b"))),
      TableRowNode(NodeId("r1"), Vector(NodeId("c"), NodeId("d")))
    ) ++ cell("a", "A") ++ cell("b", "B") ++ cell("c", "1") ++ cell("d", "2") ++
      paragraph("after", "aftert" -> "Danach")

  def editing[A](fixture: => FxInputFixture)(body: FxInputFixture => A): A =
    val created = fixture
    try body(created)
    finally created.dispose()
