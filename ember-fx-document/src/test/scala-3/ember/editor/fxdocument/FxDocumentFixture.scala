package ember.editor.fxdocument

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.*
import ember.editor.fx.*
import ember.editor.fxtestkit.FxTestRuntime
import ember.editor.richtext.*
import javafx.scene.{Node, Scene, SnapshotParameters}
import javafx.scene.image.WritableImage
import javafx.scene.paint.Color as FxColor
import javafx.scene.text.{Text, TextFlow}
import javafx.stage.Stage

import scala.jdk.CollectionConverters.*

/** A session of the Word profile over a document of fixed ids, the default template in its head,
  * shown in a window by a [[FxDocumentView]] with the profile's views.
  */
final class FxDocumentFixture(
    body: Vector[EditorNode],
    width: Double = 700,
    theme: FxTheme = FxDocumentViews.theme
):

  import FxDocumentFixture.*

  val session: EditorSession =
    EditorSession.create(
      Document.unsafe(
        resolved.schema,
        root,
        body ++ (DefaultTemplate.headOf(head) +: DefaultTemplate.nodes),
        Some(head)
      ),
      resolved,
      resolved.sessionConfig()
    ) match
      case Right(value)   => value
      case Left(problems) => throw new AssertionError(problems.map(_.render).mkString("; "))

  var stage: Stage = null

  val view: FxDocumentView = fx {
    val created = FxDocumentView.create(
      session,
      FxDocumentViews.of(profile).support,
      theme,
      FxViewOptions(blink = false, caretWhenUnfocused = false)
    )
    stage = new Stage()
    stage.setScene(new Scene(created.node, width, 900))
    stage.show()
    created
  }
  settle()

  def fx[A](body: => A): A = FxTestRuntime.runOnFxAndWait()(body)

  def settle(): Unit =
    (1 to 3).foreach { _ =>
      fx {
        view.node.applyCss()
        view.node.layout()
      }
      Thread.sleep(30)
    }

  def dispatch[A](command: EditorCommand[A], payload: A): Unit =
    fx(session.dispatch(command, payload)) match
      case Right(_)    => settle()
      case Left(error) => throw new AssertionError(error.render)

  def selectBlock(block: String): Unit =
    fx {
      val runs = session.document.childrenOf(NodeId(block)).flatMap(session.document.node).collect {
        case run: TextNode => run
      }
      session.update(
        _.select(
          RangeSelection(
            Point.textBefore(runs.head.id, 0),
            Point.textBefore(runs.last.id, runs.last.text.length)
          )
        ): Unit
      ) match
        case Right(_)    => ()
        case Left(error) => throw new AssertionError(error.render)
    }

  def block(id: String): FxTextBlock = fx(view.textBlock(NodeId(id)).get)

  def flow(id: String): TextFlow = block(id).flow

  /** The node a block puts into its column. */
  def frame(id: String): Node = fx(view.textBlock(NodeId(id)).get.node)

  /** The `Text` nodes of a block that show text (not the placeholder). */
  def texts(id: String): Vector[Text] =
    fx(flow(id).getChildren.asScala.toVector.collect {
      case text: Text if text.getText.replace("​", "").nonEmpty => text
    })

  /** The `Text` that shows this text. */
  def textOf(id: String, value: String): Text =
    texts(id)
      .find(_.getText == value)
      .getOrElse(
        throw new AssertionError(s"no text '$value' in $id: ${texts(id).map(_.getText)}")
      )

  /** The x of the caret at a model index of a block, in the flow's coordinates. */
  def caretX(id: String, index: Int): Double =
    fx {
      val fragment = view.textBlock(NodeId(id)).get.fragments.head
      FxPositionMap.caretBox(fragment.caretShape(index, atLineEnd = false)).get._1
    }

  /** The visual lines of a block. */
  def lines(id: String): Vector[FxLine] = fx(view.textBlock(NodeId(id)).get.fragments.head.allLines)

  /** A picture of a node as it is drawn. */
  def snapshot(node: Node): WritableImage =
    fx(node.snapshot(new SnapshotParameters(), null: WritableImage))

  /** How many pixels of a picture are close to a colour. */
  def count(image: WritableImage, color: FxColor, tolerance: Double = 0.12): Int =
    val reader = image.getPixelReader
    var found  = 0
    for
      x <- 0 until image.getWidth.toInt
      y <- 0 until image.getHeight.toInt
    do
      val pixel = reader.getColor(x, y)
      if math.abs(pixel.getRed - color.getRed) < tolerance &&
        math.abs(pixel.getGreen - color.getGreen) < tolerance &&
        math.abs(pixel.getBlue - color.getBlue) < tolerance
      then found += 1
    found

  def dispose(): Unit =
    fx {
      stage.close()
      view.dispose()
      session.dispose()
    }

object FxDocumentFixture:

  /** A document of these blocks, in this order, of these nodes. */
  def of(
      blocks: Vector[String],
      nodes: Vector[EditorNode],
      width: Double = 700,
      theme: FxTheme = FxDocumentViews.theme
  ): FxDocumentFixture =
    new FxDocumentFixture(RootNode(root, blocks.map(NodeId(_))) +: nodes, width, theme)

  val profile: DocumentProfile = new DocumentProfile()

  val resolved: ResolvedExtensions =
    ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("g"))) match
      case Right(value)   => value
      case Left(problems) => throw new AssertionError(problems.map(_.render).mkString("; "))

  val root: NodeId = NodeId("root")
  val head: NodeId = NodeId("head")

  def pt(value: Double): Length = Length.ofUnits(value, Length.PerPoint).get

  def px(value: Double): Double = value * 4 / 3

  def paragraph(
      id: String,
      format: FormatSet,
      runs: (String, String, MarkSet)*
  ): Vector[EditorNode] =
    ParagraphNode(NodeId(id), runs.map((run, _, _) => NodeId(run)).toVector, format) +:
      runs.map((run, text, marks) => TextNode(NodeId(run), text, marks): EditorNode).toVector

  def plain(id: String, text: String, format: FormatSet = FormatSet.empty): Vector[EditorNode] =
    paragraph(id, format, (s"$id.t", text, MarkSet.empty))
