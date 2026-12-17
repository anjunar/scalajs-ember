package ember.editor.actions

import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.format.*
import ember.editor.history.{History, HistoryCommands}
import ember.editor.image.{ImageExtension, MediaUrlPolicy}
import ember.editor.link.{LinkExtension, LinkUrlPolicy}
import ember.editor.list.{ListExtension, ListNumberings, NumberingExtension}
import ember.editor.richtext.*
import ember.editor.search.FindReplace
import ember.editor.table.*
import ember.editor.toolbar.*

/** An editor's shell without an editor: it keeps what the items asked of it. */
private[actions] final class FakeShell extends EditorShell:

  var asked: Vector[String]               = Vector.empty
  var reported: Vector[EditorError]       = Vector.empty
  var withClipboard: Boolean              = true
  var reads: Boolean                      = true
  var canShowPages: Boolean               = true
  var pages: Boolean                      = true
  var zoom: Double                        = 1
  var ruler: Option[Boolean]              = Some(true)
  var prints: Boolean                     = true
  var picture: Option[PickedPicture]      = None
  private var pointer: Vector[() => Unit] = Vector.empty

  private def ask(what: String): Either[EditorError, Unit] =
    asked :+= what
    Right(())

  def clipboard: Option[ShellClipboard] = Option.when(withClipboard)(new ShellClipboard:
    def canPaste: Boolean                       = reads
    def cut(): Either[EditorError, Unit]        = ask("cut")
    def copy(): Either[EditorError, Unit]       = ask("copy")
    def paste(): Either[EditorError, Unit]      = ask("paste")
    def pastePlain(): Either[EditorError, Unit] = ask("paste-plain"))

  def showsPages: Boolean = pages

  def showPages(on: Boolean): Boolean =
    pages = on
    pages

  def setZoom(value: Double): Unit     = zoom = value
  def zoomToFit(fit: ZoomFit): Unit    = ask(fit.toString): Unit
  def rulerShown: Option[Boolean]      = ruler
  def showRuler(on: Boolean): Unit     = ruler = Some(on)
  def print: Option[() => Unit]        = Option.when(prints)(() => ask("print"): Unit)
  def focusDocument(): Unit            = ask("focus"): Unit
  def report(error: EditorError): Unit = reported :+= error

  def choosePicture: Option[PictureChooser] = Some(new PictureChooser:
    val scheme: String                           = "data"
    def choose(use: PickedPicture => Unit): Unit = picture.foreach(use))

  def onPointerSelection(listener: () => Unit): Subscription =
    pointer :+= listener
    Subscription(() => pointer = pointer.filterNot(_ eq listener))

  /** The pointer made a selection. */
  def pointed(): Unit = pointer.foreach(_())

/** A session of the Word profile's headless half with a ribbon's parts: paragraphs `p0`, `p1` and
  * so on, each with one run `t0`, `t1`.
  */
private[actions] final class RibbonFixture(
    val text: ActionText,
    paragraphs: Vector[String],
    media: MediaUrlPolicy = RibbonFixture.media,
    pictures: Option[PictureStore] = None
):

  val generator: NodeIdGenerator   = NodeIdGenerator.sequential("n")
  val resolver: FormatMarkResolver = FormatMarkResolver(ListNumberings, TablePlaces)
  val history: History             = new History()

  private val resolved: ResolvedExtensions =
    ExtensionResolver
      .resolve(
        FormatExtension.richText(generator, UnicodeTextBoundaries, resolver) ++ Vector(
          ListExtension(generator),
          NumberingExtension(generator),
          TableExtension(generator),
          TableFormatExtension(),
          LinkExtension(generator, LinkUrlPolicy.default),
          ImageExtension(generator, media),
          new ClipboardExtension(generator),
          history
        )
      )
      .fold(
        errors => throw new IllegalStateException(errors.map(_.render).mkString("; ")),
        identity
      )

  private val root = NodeId("root")
  private val head = NodeId("head")

  val session: EditorSession =
    EditorSession
      .create(
        Document.unsafe(
          resolved.schema,
          root,
          (RootNode(root, paragraphs.indices.map(index => NodeId(s"p$index")).toVector) +:
            paragraphs.zipWithIndex.flatMap { (content, index) =>
              Vector(
                ParagraphNode(NodeId(s"p$index"), Vector(NodeId(s"t$index"))),
                TextNode(NodeId(s"t$index"), content)
              )
            }) ++ (DefaultTemplate.headOf(head) +: DefaultTemplate.nodes),
          Some(head)
        ),
        resolved,
        resolved.sessionConfig()
      )
      .fold(
        errors => throw new IllegalStateException(errors.map(_.render).mkString("; ")),
        identity
      )

  var on: Boolean = true

  val actions =
    new DocumentActions(
      session,
      resolver,
      text,
      Some(history),
      () => on,
      Some(new FindReplace(session))
    )
  val shell = new FakeShell

  val parts: EditorParts =
    new EditorParts(session, actions, text, () => on, shell, media = media, pictures = pictures)

  def items: Vector[ToolbarItem] =
    actions.ribbonItems(media = media) ++ new ShellActions(parts).items

  def item[A <: ToolbarItem](id: String): A =
    (actions.groups.flatMap(_.items) ++ items)
      .find(_.id == id)
      .getOrElse(throw new NoSuchElementException(id))
      .asInstanceOf[A]

  def press(id: String): Either[EditorError, Unit]      = item[ToolbarAction](id).activate()
  def state(id: String): CommandState                   = item[ToolbarAction](id).state()
  def number(id: String): ToolbarNumber                 = item[ToolbarNumber](id)
  def form(id: String): Either[EditorError, DialogForm] = item[ToolbarDialog](id).form()
  def submit(id: String, values: (String, String)*): Either[EditorError, Unit] =
    form(id).flatMap(form => form.submit(form.initial ++ values))

  def select(from: (String, Int), to: (String, Int)): Unit =
    session.update(
      _.select(
        RangeSelection(
          Point.textBefore(NodeId(from._1), from._2),
          Point.textBefore(NodeId(to._1), to._2)
        )
      ): Unit
    ): Unit

  def caret(run: String, offset: Int): Unit = select((run, offset), (run, offset))

  def undo(): Unit = session.dispatch(HistoryCommands.Undo, ()): Unit

  def runs(block: String): Vector[TextNode] =
    Flow
      .runs(session.document, NodeId(block))
      .flatMap(session.document.node)
      .collect { case run: TextNode => run }
      .toVector

  def textOf(block: String): String = runs(block).map(_.text).mkString

  def nodes[A <: EditorNode](using tag: scala.reflect.ClassTag[A]): Vector[A] =
    session.document
      .subtreeOf(session.document.rootId)
      .flatMap(session.document.node)
      .collect { case tag(node) => node }
      .toVector

  /** The text of the paragraphs of every cell, row by row. */
  def grid: TableGrid =
    Tables.grid(session.document, nodes[TableNode].head.id).get

  def caretIn(cell: NodeId): Unit =
    session.update(
      _.select(RangeSelection.caret(Tables.startOf(session.document, cell))): Unit
    ): Unit

private[actions] object RibbonFixture:

  /** A policy that takes a file's own address, as a profile needs for pictures without a store. */
  val media: MediaUrlPolicy = MediaUrlPolicy(schemes = Set("https", "data"))

  def apply(paragraphs: String*): RibbonFixture =
    new RibbonFixture(ActionText.German, paragraphs.toVector)
