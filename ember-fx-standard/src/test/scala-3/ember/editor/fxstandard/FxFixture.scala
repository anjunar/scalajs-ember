package ember.editor.fxstandard

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.image.*
import ember.editor.link.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.table.*
import javafx.scene.Scene
import javafx.scene.text.{Text, TextFlow}
import javafx.stage.Stage

import scala.jdk.CollectionConverters.*

/** A session with every standard extension over a document of fixed IDs, shown by a
  * [[FxDocumentView]] with the standard views, in a window when `shown`.
  *
  * Everything that touches JavaFX runs through [[fx]], on the JavaFX application thread.
  */
final class FxFixture(
    nodes: Vector[EditorNode],
    shown: Boolean = false,
    width: Double = 800,
    height: Double = 600,
    options: FxViewOptions = FxViewOptions(blink = false, caretWhenUnfocused = true),
    support: FxViewSupport = FxStandardViews.support,
    extensions: Vector[Extension] = Vector.empty
):

  var lastError: String = ""

  val session: EditorSession = FxFixture.session(nodes, error => lastError = error, extensions)

  var stage: Stage = null

  val view: FxDocumentView = fx {
    val created = FxDocumentView.create(session, support, options = options)
    if shown then
      stage = new Stage()
      stage.setScene(new Scene(created.node, width, height))
      stage.show()
    created
  }
  settle()

  /** Runs on the JavaFX thread and waits. */
  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  /** Lets layout passes and posted work run: CSS, layout, the re-asked height. */
  def settle(): Unit =
    (1 to 3).foreach { _ =>
      fx {
        val root = view.node
        root.applyCss()
        root.layout()
      }
      Thread.sleep(if shown then 40 else 5)
    }

  /** Applies a transaction; fails the test if it is refused. */
  def edit(body: Transaction => Unit): Unit =
    fx {
      session.update(body) match
        case Right(_)    => ()
        case Left(error) => throw new AssertionError(error.render)
    }

  /** Selects a range. */
  def select(anchor: Point, focus: Point): Unit =
    edit(_.select(RangeSelection(anchor, focus)): Unit)

  def block(id: String): FxTextBlock = view.textBlock(NodeId(id)).get

  def flow(id: String): TextFlow = block(id).flow

  /** A flow's text as JavaFX shows it, placeholder removed. */
  def shownText(id: String): String =
    fx {
      flow(id).getChildren.asScala
        .collect { case text: Text => text.getText }
        .mkString
        .replace("​", "")
    }

  def texts(id: String): Vector[Text] =
    fx(flow(id).getChildren.asScala.toVector.collect { case text: Text => text })

  def dispose(): Unit =
    fx {
      if stage != null then stage.close()
      view.dispose()
      session.dispose()
    }

object FxFixture:

  /** A session with every standard extension, and `extensions`, over a document of fixed IDs. */
  def session(
      nodes: Vector[EditorNode],
      errors: String => Unit = _ => (),
      extensions: Vector[Extension] = Vector.empty
  ): EditorSession =
    val generator = NodeIdGenerator.sequential("g")
    val resolved  = ExtensionResolver.resolve(
      Vector(
        RichText(generator),
        ListExtension(generator),
        LinkExtension(generator),
        ImageExtension(generator),
        CodeExtension(generator),
        TableExtension(generator)
      ) ++ extensions
    ) match
      case Right(value)   => value
      case Left(problems) => throw new AssertionError(problems.map(_.render).mkString("; "))
    EditorSession.create(
      Document.unsafe(resolved.schema, NodeId("root"), nodes),
      resolved,
      resolved.sessionConfig(errorSink = error => errors(error.render))
    ) match
      case Right(value)   => value
      case Left(problems) => throw new AssertionError(problems.map(_.render).mkString("; "))

  def paragraph(id: String, runs: (String, String)*): Vector[EditorNode] =
    ParagraphNode(NodeId(id), runs.map((runId, _) => NodeId(runId)).toVector) +:
      runs.map((runId, text) => TextNode(NodeId(runId), text): EditorNode).toVector

  def root(children: String*): RootNode = RootNode(NodeId("root"), children.map(NodeId(_)).toVector)

  /** `root > [p0 "Hallo", p1 "Welt"]`, the browser projection fixtures' document. */
  val twoParagraphs: Vector[EditorNode] =
    root("p0", "p1") +: (paragraph("p0", "t0" -> "Hallo") ++ paragraph("p1", "t1" -> "Welt"))

  def url(value: String): MediaUrl = MediaUrlPolicy.default.parse(value).toOption.get

  def link(value: String): LinkUrl = LinkUrlPolicy.default.parse(value).toOption.get
