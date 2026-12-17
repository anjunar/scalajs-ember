package ember.editor.fxribbon

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.*
import ember.editor.autocorrect.{AutoCorrect, AutoCorrectAddition, AutoCorrectSettings}
import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.fxdocumentcontrol.*
import ember.editor.fxpage.FxPageViews
import ember.editor.fxreview.FxReview
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.icons.EmberIcons
import ember.editor.image.*
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.review.Review
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.richtext.{Flow, ParagraphNode, RichText}
import ember.editor.table.{TableCellNode, TableCommands, TableSize}
import ember.editor.templates.TemplateAddition
import javafx.event.Event
import javafx.geometry.Bounds
import javafx.scene.control.ButtonBase
import javafx.scene.input.{KeyCode, KeyEvent, MouseButton, MouseEvent, PickResult}
import javafx.scene.{AccessibleRole, Node, Parent, Scene}
import javafx.stage.{PopupWindow, Stage, Window}

import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

/** The Word profile's editor in a window, with every addition of the demos under the ribbon, over a
  * document of a sentence, a table of two by two and a picture: the same one the browser's tests
  * have.
  */
private[fxribbon] final class FxRibbonFixture(
    width: Double = 1500,
    height: Double = 700,
    options: RibbonOptions = RibbonOptions().withIcons(EmberIcons),
    more: Vector[EditorAddition] = Vector.empty,
    style: String = ""
):

  var stage: Stage             = null
  var root: AbstractComponent  = null
  var editor: FxDocumentEditor = null

  // JavaFX's dialog gives a file, so that a picture can be chosen.
  private val media = MediaUrlPolicy(schemes = Set("https", "data", "file"))

  fx {
    stage = new Stage()
    root = FxRuntime.mountRootStage(stage, "Menüband", width, height, show = false)(new VBox)
    val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
    editor = FxDocumentEditor
      .create(
        None,
        FxDocumentEditorOptions(
          text = ActionText.German,
          view = DocumentViewOption.Page,
          pages = Some(FxPageViews.pages()),
          profile = new DocumentProfile(media = media, additions = Vector(Review.addition())),
          additions = Vector(
            PageActions,
            HeaderFooterActions,
            ReferenceActions,
            MailingsActions,
            new FxReview(),
            new CompareAddition(DocumentVersions.asOpened()),
            new ProtectAddition(),
            new AutoCorrectAddition(new AutoCorrect(AutoCorrectSettings(language = "de-DE"))),
            new TemplateAddition()
          ) ++ more :+ FxEditorRibbon.addition(options)
        )
      )
      .fold(error => throw new AssertionError(error), identity)
    Runtime.mount(editor, box)
    javafx.scene.layout.VBox.setVgrow(editor.node, javafx.scene.layout.Priority.ALWAYS)
    stage.getScene.getRoot.setStyle(style)
    stage.show()
  }
  settle()
  fill()
  settle()

  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  /** The layout as it stands after what was done, and what waits for the next turn of the thread.
    */
  def settle(): Unit =
    fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))
    fx(FxTestRuntime.forceCssAndLayout(stage.getScene.getRoot))

  /** Makes the window's content as wide as `width`: Windows tells the new size a little later. */
  def resize(width: Double): Unit =
    fx(stage.setWidth(width + stage.getWidth - scene.getWidth))
    val until = System.currentTimeMillis + 5000
    while fx(math.abs(scene.getWidth - width)) > 1 && System.currentTimeMillis < until do
      Thread.sleep(10)
    settle()

  def scene: Scene           = stage.getScene
  def ribbon: FxEditorRibbon = FxEditorRibbon.of(editor).get
  def session: EditorSession = editor.session

  // -------------------------------------------------------------------------------------------
  // The document
  // -------------------------------------------------------------------------------------------

  private def firstText: TextNode =
    session.document.inDocumentOrder.collectFirst { case text: TextNode => text }.get

  private def fill(): Unit = fx {
    val body  = session.document.childrenOf(session.document.rootId)
    val first = session.document.inDocumentOrder.collectFirst { case p: ParagraphNode => p.id }.get
    assert(body.nonEmpty)
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session.dispatch(RichText.InsertText, "Ein Satz hier.")
    session.dispatch(RichText.InsertParagraph, ())
    session.dispatch(TableCommands.InsertTable, TableSize(2, 2, header = false))
    val last =
      session.document.inDocumentOrder.collect { case p: ParagraphNode => p.id }.toVector.last
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(last, 0))): Unit)
    session.dispatch(
      ImageCommands.InsertImage,
      ImageNode(
        NodeId("picture"),
        MediaReference(media.parse(FxRibbonFixture.Picture).toOption.get),
        "Ein Bild",
        width = Some(PositivePixels(120)),
        height = Some(PositivePixels(80))
      )
    )
    caret(0)
  }

  /** Puts the caret into the first text, or selects a part of it. */
  def caret(from: Int, to: Int = -1): Unit = fx {
    val text = firstText
    session.update(
      _.select(
        RangeSelection(
          Point.textBefore(text.id, from),
          Point.textBefore(text.id, if to < 0 then from else to)
        )
      ): Unit
    ): Unit
  }

  /** Puts the caret into the table's first cell. */
  def caretInTable(): Unit = fx {
    val cell = session.document.inDocumentOrder.collectFirst { case cell: TableCellNode =>
      cell.id
    }.get
    val block = session.document.childrenOf(cell).head
    session.update(
      _.select(RangeSelection.caret(Flow.firstCaret(session.document, block).get)): Unit
    )
    ()
  }

  def picture: ImageNode =
    session.document.inDocumentOrder.collectFirst { case image: ImageNode => image }.get

  def text: String = fx(session.document.inDocumentOrder.collect { case t: TextNode =>
    t.text
  }.mkString)

  /** Whether a toggle of the ribbon shows as on. */
  def isOn(id: String): Boolean = command(id) match
    case toggle: javafx.scene.control.ToggleButton => fx(toggle.isSelected)
    case other                                     => throw new AssertionError(s"$id: $other")

  def focusDocument(): Unit =
    fx(editor.focus())

  def documentFocused: Boolean = fx(editor.hasFocus)

  // -------------------------------------------------------------------------------------------
  // What is on the screen
  // -------------------------------------------------------------------------------------------

  def all(node: Node): Vector[Node] = node match
    case parent: Parent => node +: parent.getChildrenUnmodifiable.asScala.toVector.flatMap(all)
    case _              => Vector(node)

  def popups: Vector[PopupWindow] = fx(
    Window.getWindows.asScala.toVector.collect {
      case popup: PopupWindow if popup.isShowing && (owner(popup) eq stage) => popup
    }
  )

  private def owner(popup: PopupWindow): Window = popup.getOwnerWindow match
    case other: PopupWindow => owner(other)
    case window             => window

  private def having(key: String, id: String): Option[Node] =
    val scenes = popups.reverse.map(_.getScene.getRoot) :+ ribbon.node
    fx(
      scenes.iterator
        .flatMap(all)
        .find(node => node.getProperties.get(key) == id && node.getParent.isVisible)
    )

  /** The node that runs an item, in the ribbon or in an open popup. */
  def command(id: String): Node =
    having(FxEditorRibbon.CommandKey, id).getOrElse(throw new AssertionError(s"no command $id"))

  def hasCommand(id: String): Boolean = having(FxEditorRibbon.CommandKey, id).isDefined

  /** The node that opens a control's popup. */
  def menu(id: String): Node =
    having(FxEditorRibbon.MenuKey, id).getOrElse(throw new AssertionError(s"no menu $id"))

  private def tabButtons: Vector[(String, Node)] = fx(
    all(ribbon.node).collect {
      case button: ButtonBase if button.getProperties.containsKey(FxEditorRibbon.TabKey) =>
        button.getProperties.get(FxEditorRibbon.TabKey).toString -> button
    }
  )

  def tab(id: String): Node =
    tabButtons.toMap.getOrElse(id, throw new AssertionError(s"no tab $id"))

  def tabs: Vector[String] = tabButtons.map(_._1)

  def focused: Node = fx(scene.getFocusOwner)

  /** The controls of the selected tab as the arrow keys know them, in reading order. */
  def stops: Vector[FxStop] = fx(ribbon.stops)

  /** The control a node belongs to: a step button's is its stepper. */
  def controlOf(node: Node): Option[String] =
    stops.find(stop => fx(FxRibbonNodes.holds(stop.box, node))).map(_.id)

  /** The focus owner of the popup on top. */
  def focusedInPopup: Option[Node] =
    popups.lastOption.flatMap(popup => fx(Option(popup.getScene.getFocusOwner)))

  def onScreen(node: Node): Bounds = fx(node.localToScreen(node.getLayoutBounds))

  // -------------------------------------------------------------------------------------------
  // The mouse and the keyboard
  // -------------------------------------------------------------------------------------------

  private def mouse(
      kind: javafx.event.EventType[MouseEvent],
      target: Node,
      x: Double,
      y: Double,
      clicks: Int
  ): Unit =
    val at     = target.localToScene(x, y)
    val screen = Option(target.localToScreen(x, y))
    val down   = kind == MouseEvent.MOUSE_PRESSED
    Event.fireEvent(
      target,
      // From the scene, so that every handler gets the place in its own coordinates.
      new MouseEvent(
        scene,
        target,
        kind,
        at.getX,
        at.getY,
        screen.fold(at.getX)(_.getX),
        screen.fold(at.getY)(_.getY),
        MouseButton.PRIMARY,
        clicks,
        false,
        false,
        false,
        false,
        down,
        false,
        false,
        true,
        false,
        true,
        new PickResult(target, at.getX, at.getY)
      )
    )

  /** A click in the middle of a node, as JavaFX tells it: in, pressed, released, clicked. */
  def click(node: Node, clicks: Int = 1): Unit =
    val (x, y) = fx {
      val box = node.getLayoutBounds
      (box.getMinX + box.getWidth / 2, box.getMinY + box.getHeight / 2)
    }
    clickAt(node, x, y, clicks)

  def clickAt(node: Node, x: Double, y: Double, clicks: Int = 1): Unit =
    for count <- 1 to clicks do
      fx {
        if count == 1 then mouse(MouseEvent.MOUSE_ENTERED, node, x, y, 0)
        mouse(MouseEvent.MOUSE_PRESSED, node, x, y, count)
      }
      fx {
        mouse(MouseEvent.MOUSE_RELEASED, node, x, y, count)
        mouse(MouseEvent.MOUSE_CLICKED, node, x, y, count)
      }
    settle()

  // Sent to what has the focus in the window; JavaFX hands it to the open popups first, as it does
  // with a key from the keyboard.
  private def send(
      kind: javafx.event.EventType[KeyEvent],
      code: KeyCode,
      text: String,
      shift: Boolean,
      control: Boolean,
      alt: Boolean
  ): Unit = fx(
    Event.fireEvent(
      Option(scene.getFocusOwner).getOrElse(scene.getRoot),
      new KeyEvent(
        kind,
        if kind == KeyEvent.KEY_TYPED then text else "",
        if kind == KeyEvent.KEY_TYPED then "" else text,
        code,
        shift,
        control,
        alt,
        false
      )
    )
  )

  /** A key pressed and released, and what it types between the two. */
  def key(
      code: KeyCode,
      shift: Boolean = false,
      control: Boolean = false,
      alt: Boolean = false
  ): Unit =
    val text =
      if code.isLetterKey || code.isDigitKey then
        if shift then code.getChar else code.getChar.toLowerCase
      else if code == KeyCode.SPACE then " "
      else if code == KeyCode.ENTER then "\r"
      else ""
    send(KeyEvent.KEY_PRESSED, code, text, shift, control, alt)
    if text.nonEmpty && !control && !alt then
      send(KeyEvent.KEY_TYPED, KeyCode.UNDEFINED, text, shift, control, alt)
    send(KeyEvent.KEY_RELEASED, code, text, shift, control, alt)
    settle()

  def press(
      code: KeyCode,
      shift: Boolean = false,
      control: Boolean = false,
      alt: Boolean = false
  ): Unit =
    send(KeyEvent.KEY_PRESSED, code, "", shift, control, alt)

  def release(
      code: KeyCode,
      shift: Boolean = false,
      control: Boolean = false,
      alt: Boolean = false
  ): Unit =
    send(KeyEvent.KEY_RELEASED, code, "", shift, control, alt)
    settle()

  def typeText(text: String): Unit =
    text.foreach { char =>
      val code = Option(KeyCode.getKeyCode(char.toUpper.toString)).getOrElse(KeyCode.UNDEFINED)
      send(KeyEvent.KEY_PRESSED, code, char.toString, false, false, false)
      send(KeyEvent.KEY_TYPED, KeyCode.UNDEFINED, char.toString, false, false, false)
      send(KeyEvent.KEY_RELEASED, code, char.toString, false, false, false)
    }
    settle()

  // -------------------------------------------------------------------------------------------

  /** A control as the golden list names it: what it is, its name, and whether it can be used. */
  def said(node: Node): String = fx {
    val kind = node.getAccessibleRole match
      case AccessibleRole.BUTTON        => "button"
      case AccessibleRole.TOGGLE_BUTTON => "toggle"
      case AccessibleRole.MENU_BUTTON   => "menu button"
      case AccessibleRole.RADIO_BUTTON  => "option"
      case AccessibleRole.CHECK_BOX     => "check"
      case AccessibleRole.COMBO_BOX => if node.isInstanceOf[FxRibbonInput] then "field" else "list"
      case AccessibleRole.SPINNER   => "stepper"
      case AccessibleRole.LIST_VIEW => "gallery"
      case AccessibleRole.TAB_ITEM  => "tab"
      case other                    => s"?$other"
    val off = node match
      case control: FxAvailable if !control.available => " (unavailable)"
      case _                                          => ""
    s"$kind ${node.getAccessibleText}$off"
  }

  def dispose(): Unit = fx {
    if root != null && !root.isDisposed then Runtime.unmount(root)
    stage.close()
  }

private[fxribbon] object FxRibbonFixture:

  /** A grey PNG of one pixel. */
  val Picture: String =
    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYGD4DwABBAEAX+XDSwAAAABJRU5ErkJggg=="

  def apply[A](fixture: => FxRibbonFixture)(body: FxRibbonFixture => A): A =
    val made = fixture
    try body(made)
    finally made.dispose()

  /** The golden list of the Word profile's ribbon, which the browser's tests walk too. */
  lazy val golden: Map[String, Vector[String]] =
    val file = Iterator
      .iterate(Path.of("").toAbsolutePath)(_.getParent)
      .takeWhile(_ != null)
      .map(_.resolve("ember-ribbon-core/src/test/golden/word-ribbon-walk.de.txt"))
      .find(Files.exists(_))
      .getOrElse(throw new AssertionError("no golden list"))
    val lines = Files
      .readAllLines(file)
      .asScala
      .toVector
      .filter(line => line.nonEmpty && !line.startsWith("//"))
    val heads = lines.zipWithIndex.collect { case (s"# $tab", at) => tab -> at }
    heads
      .zip(heads.drop(1).map(_._2) :+ lines.size)
      .map { case ((tab, from), to) => tab -> lines.slice(from + 1, to) }
      .toMap
