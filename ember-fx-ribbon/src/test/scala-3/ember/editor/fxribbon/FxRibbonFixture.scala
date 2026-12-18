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
import ember.editor.fxtoolbar.FxFormDialog
import ember.editor.icons.EmberIcons
import ember.editor.image.*
import ember.editor.link.LinkNode
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.review.Review
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.ribbon.RibbonMode
import ember.editor.richtext.{Flow, ParagraphNode, RichText}
import ember.editor.section.HeaderFooterNode
import ember.editor.table.{TableCellNode, TableCommands, TableNode, TableSize, Tables}
import ember.editor.templates.TemplateAddition
import ember.editor.toolbar.FormOption
import javafx.event.Event
import javafx.geometry.Bounds
import javafx.scene.control.{ButtonBase, CheckBox, ComboBox, TextInputControl}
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
    style: String = "",
    mail: Boolean = false
):

  var stage: Stage             = null
  var root: AbstractComponent  = null
  var editor: FxDocumentEditor = null

  // JavaFX's dialog gives a file, so that a picture can be chosen.
  private val media = MediaUrlPolicy(schemes = Set("https", "data", "file"))

  // A mail composer: the text alone, no pages, and the ribbon of one tab (6.4).
  private def composer: FxDocumentEditorOptions = FxDocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.FlowOnly,
    profile = new DocumentProfile(media = media),
    additions = Vector(FxEditorRibbon.addition(options.withBase(DocumentRibbon.mail)))
  )

  fx {
    stage = new Stage()
    root = FxRuntime.mountRootStage(stage, "Menüband", width, height, show = false)(new VBox)
    val box = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
    editor = FxDocumentEditor
      .create(
        None,
        if mail then composer
        else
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

  /** The id of the selected tab. */
  def selectedTab: String = fx(ribbon.model.selected.fold("")(_.id))

  /** Whether the caret is in a header or a footer. */
  def inHeader: Boolean = fx(session.selection.exists {
    case range: RangeSelection =>
      val document = session.document
      document
        .node(Flow.storyOfPoint(document, range.focus))
        .exists(_.isInstanceOf[HeaderFooterNode])
    case _ => false
  })

  /** A table of two by two at the caret, which is in its first cell then. */
  def insertTable(): Unit = fx {
    assert(
      session
        .dispatch(TableCommands.InsertTable, TableSize(2, 2, header = false))
        .exists(_.result == CommandResult.Handled)
    )
  }

  /** The links: the address, the screen tip and the text of each. */
  def links: Vector[String] = fx {
    val document = session.document
    document.inDocumentOrder.collect { case link: LinkNode =>
      val shown = link.children.flatMap(document.node).collect { case run: TextNode => run.text }
      s"${link.url.value}|${link.title.getOrElse("")}|${shown.mkString}"
    }.toVector
  }

  /** The pictures: the alternative text and the address of each. */
  def pictureTexts: Vector[String] = fx(
    session.document.inDocumentOrder.collect { case image: ImageNode =>
      s"${image.alt}|${image.src.value}"
    }.toVector
  )

  /** The tables, each as its rows by its columns: the body's, then those of headers and footers. */
  def shapes: Vector[String] = fx {
    val document = session.document
    (document.inDocumentOrder ++ document.inHeadOrder)
      .collect { case table: TableNode => Tables.grid(document, table.id) }
      .flatten
      .map(grid => s"${grid.rowCount}x${grid.columns}")
      .toVector
  }

  /** A click on the sentence in the body. */
  def clickBody(): Unit =
    val place = fx {
      val document = session.document
      val text     = document.inDocumentOrder.collectFirst {
        case run: TextNode if run.text.startsWith("Ein Satz") => run
      }.get
      editor.editor.view.positions.shownBoundsOf(document.parentOf(text.id).get).head
    }
    clickOn(place.getMinX + 30, place.getMinY + place.getHeight / 2)

  /** A click on the header the caret is in. */
  def clickHeader(): Unit =
    val place = fx {
      val document = session.document
      val story    = session.selection.collect { case range: RangeSelection =>
        Flow.storyOfPoint(document, range.focus)
      }.get
      editor.editor.view.positions.shownBoundsOf(document.childrenOf(story).head).head
    }
    clickOn(place.getMinX + 5, place.getMinY + place.getHeight / 2)

  /** A click at a point of the document's content on what stands there, as the mouse makes it: the
    * press goes down to the node under the pointer, past the page view's own filters.
    */
  def clickOn(x: Double, y: Double): Unit =
    val (target, localX, localY) = fx {
      val at                              = editor.editor.view.content.localToScene(x, y)
      def under(node: Node): Option[Node] =
        if !node.isVisible || node.isMouseTransparent then None
        else
          val inside = node.contains(node.sceneToLocal(at))
          node match
            case parent: Parent =>
              parent.getChildrenUnmodifiable.asScala.reverseIterator
                .flatMap(under)
                .nextOption()
                .orElse(Option.when(inside)(node))
            case _ => Option.when(inside)(node)
      val node  = under(scene.getRoot).getOrElse(editor.editor.view.content)
      val local = node.sceneToLocal(at)
      (node, local.getX, local.getY)
    }
    clickAt(target, localX, localY)

  // -------------------------------------------------------------------------------------------
  // The dialogs
  // -------------------------------------------------------------------------------------------

  /** The dialog that is open. */
  def dialog: FxFormDialog =
    settle()
    fx(editor.openDialog).getOrElse(throw new AssertionError("no dialog is open"))

  def dialogOpen: Boolean =
    settle()
    fx(editor.openDialog).isDefined

  /** Whether a field of the open dialog has the focus in it. */
  def dialogFocusOn(key: String): Boolean =
    val form = dialog
    fx(form.control(key).exists(_ eq form.native.getDialogPane.getScene.getFocusOwner))

  /** Types a field's value, chooses a list's entry by its key, or sets a check ("true", "false").
    */
  def fill(key: String, value: String): Unit =
    val form = dialog
    fx {
      form.control(key).getOrElse(throw new AssertionError(s"no field $key")) match
        case text: TextInputControl                 => text.setText(value)
        case combo: ComboBox[?] if combo.isEditable => combo.getEditor.setText(value)
        case combo: ComboBox[?]                     =>
          val options = combo.asInstanceOf[ComboBox[FormOption]]
          options.setValue(
            options.getItems.asScala
              .find(_.value == value)
              .getOrElse(throw new AssertionError(s"$key has no $value"))
          )
        case box: CheckBox =>
          box.setIndeterminate(false)
          box.setSelected(value == "true")
        case other => throw new AssertionError(s"$key: $other")
    }

  /** A key in the open dialog, sent to what has the focus in it. */
  def keyInDialog(code: KeyCode): Unit =
    val form = dialog
    fx {
      val scene  = form.native.getDialogPane.getScene
      val target = Option(scene.getFocusOwner).getOrElse(scene.getRoot)
      for kind <- Vector(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED) do
        Event.fireEvent(target, new KeyEvent(kind, "", "", code, false, false, false, false))
    }
    settle()

  /** Presses the dialog's OK. */
  def applyDialog(): Unit =
    val form = dialog
    fx(form.applyNow())
    settle()

  /** Presses the dialog's Cancel. */
  def cancelDialog(): Unit =
    val form = dialog
    fx(form.cancelNow())
    settle()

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

  def hasMenu(id: String): Boolean = having(FxEditorRibbon.MenuKey, id).isDefined

  /** The chip of a context's tab, in a ribbon without a strip. */
  def chip(id: String): Node =
    having(FxEditorRibbon.ChipKey, id).getOrElse(throw new AssertionError(s"no chip $id"))

  def hasChip(id: String): Boolean = having(FxEditorRibbon.ChipKey, id).isDefined

  /** The line as the scene has it: each group with the ids of what it shows, its arrow among them,
    * in the row's order; the quick access items of a ribbon without a strip as `quick`.
    */
  def shownLine: Vector[(String, Vector[String])] = fx {
    def idOf(node: Node): Option[String] =
      all(node).iterator
        .flatMap(inner =>
          Option(inner.getProperties.get(FxEditorRibbon.CommandKey))
            .orElse(Option(inner.getProperties.get(FxEditorRibbon.MenuKey)))
        )
        .map(_.toString)
        .nextOption()
    all(ribbon.node).collect {
      case set: javafx.scene.layout.HBox
          if set.getStyleClass.contains("ember-ribbon-set") && set.getScene != null &&
            set.getParent.getStyleClass.contains("ember-ribbon-line") =>
        val group = Option(set.getProperties.get(FxEditorRibbon.GroupKey)).fold("quick")(_.toString)
        group -> set.getChildren.asScala.toVector.flatMap(idOf)
    }
  }

  /** The height of the ribbon, in pixels of the design. */
  def ribbonHeight: Double = fx(ribbon.node.getLayoutBounds.getHeight) / FxRibbonNodes.unit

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

  /** The classic ribbon at every width, as an application fixes it. */
  def classic: RibbonOptions = RibbonOptions().withIcons(EmberIcons).withMode(RibbonMode.Classic)

  /** The single line at every width. */
  def line: RibbonOptions = RibbonOptions().withIcons(EmberIcons).withMode(RibbonMode.SingleLine)

  /** A grey PNG of one pixel. */
  val Picture: String =
    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYGD4DwABBAEAX+XDSwAAAABJRU5ErkJggg=="

  // sbt runs this module's suites at once in its forked JVM, and a window that shows takes the
  // focus from another's, whose popups then close: one fixture lives at a time (F-RB34).
  private val one = new java.util.concurrent.locks.ReentrantLock(true)

  def apply[A](fixture: => FxRibbonFixture)(body: FxRibbonFixture => A): A =
    one.lock()
    try
      val made = fixture
      try body(made)
      finally made.dispose()
    finally one.unlock()

  /** The golden list of the Word profile's ribbon, which the browser's tests walk too. */
  lazy val golden: Map[String, Vector[String]] = goldenOf("word-ribbon-walk.de.txt")

  /** A golden list of what each control is and its name, by tab. */
  def goldenOf(name: String): Map[String, Vector[String]] =
    val file = Iterator
      .iterate(Path.of("").toAbsolutePath)(_.getParent)
      .takeWhile(_ != null)
      .map(_.resolve(s"ember-ribbon-core/src/test/golden/$name"))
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
