package ember.editor.integration

import ember.editor.core.*
import ember.editor.document.*
import ember.editor.format.*
import ember.editor.html.RenderProfile
import ember.editor.ui.DocumentView
import com.anjunar.scalaee.ui.browser.DomRoot
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.annotation.{JSExport, JSExportTopLevel}

/** The Word profile in the browser (WL2 of docs/WORD-LEVEL-PLAN.md): [[DocumentSample]] mounted
  * with `ember-document`'s views in the editor profile, and [[DocumentLook]], the look both views
  * must show, for `document.spec.mjs` to hold the computed styles against. Only for tests, never
  * published.
  */
@JSExportTopLevel("documentFixtures")
object DocumentFixtures:

  private val profile                = new DocumentProfile()
  private var session: EditorSession = null
  private var view: DocumentView     = null
  private var tabs: DocumentTabs     = null
  private var lastError: String      = ""

  @JSExport
  def mount(container: dom.Element): Unit =
    val resolved =
      ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("g"))) match
        case Right(value) => value
        case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))
    session = EditorSession.create(
      DocumentSample.document(resolved.schema),
      resolved,
      resolved.sessionConfig(errorSink = error => lastError = error.render)
    ) match
      case Right(value) => value
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))
    view = DocumentView.mount(
      session,
      new DomRoot(container),
      DocumentViews.of(profile),
      RenderProfile.Editor
    )
    tabs = DocumentTabs.attach(view, session, profile)

  @JSExport
  def dispose(): Unit =
    if tabs != null then tabs.dispose()
    if view != null then view.dispose()
    if session != null then session.dispose()
    tabs = null
    view = null
    session = null

  @JSExport
  def error(): String = lastError

  private def edge(value: Option[EdgeLook]): js.Any =
    value.fold[js.Any](null)(found => js.Dynamic.literal(width = found.width, color = found.color))

  private def maybe(value: Option[Int]): js.Any = value.fold[js.Any](null)(found => found)

  /** The look of every block and run of the sample, as JSON. */
  @JSExport
  def looks(): String =
    val document = session.document
    val context  = profile.resolver.contextOf(document)
    val blocks   = js.Array[js.Any]()
    val runs     = js.Array[js.Any]()
    DocumentSample.blocks.foreach { id =>
      val look = DocumentLook.block(document, id, context)
      blocks.push(
        js.Dynamic.literal(
          id = id.value,
          align = look.align,
          marginTop = look.marginTop,
          marginRight = look.marginRight,
          marginBottom = look.marginBottom,
          marginLeft = look.marginLeft,
          paddingTop = look.paddingTop,
          paddingRight = look.paddingRight,
          paddingBottom = look.paddingBottom,
          paddingLeft = look.paddingLeft,
          borderTop = edge(look.borderTop),
          borderRight = edge(look.borderRight),
          borderBottom = edge(look.borderBottom),
          borderLeft = edge(look.borderLeft),
          background = maybe(look.background),
          firstLine = look.firstLine,
          linePitch = look.linePitch
        )
      ): Unit
      document.childrenOf(id).flatMap(document.node).foreach {
        case run: TextNode if run.text.nonEmpty =>
          val look = DocumentLook.run(document, run, context)
          runs.push(
            js.Dynamic.literal(
              id = run.id.value,
              block = id.value,
              text = run.text,
              family = look.family,
              size = look.size,
              bold = look.bold,
              italic = look.italic,
              underline = look.underline.fold[js.Any](null)(found => found),
              underlineColor = maybe(look.underlineColor),
              strike = look.strike,
              color = look.color,
              background = maybe(look.background),
              script = look.script,
              caps = look.caps,
              hidden = look.hidden
            )
          ): Unit
        case _ => ()
      }
    }
    js.JSON.stringify(js.Dynamic.literal(blocks = blocks, runs = runs))

  /** Where the text behind each tab of the sample has to line up, as JSON. */
  @JSExport
  def tabChecks(): String =
    val out = js.Array[js.Any]()
    DocumentSample.tabChecks.foreach { (block, checks) =>
      out.push(
        js.Dynamic.literal(
          block = block.value,
          checks = js.Array(checks.map { check =>
            js.Dynamic.literal(position = check.position, align = check.align.toString): js.Any
          }*)
        )
      ): Unit
    }
    js.JSON.stringify(out)

  /** Puts a text into a block's run at an offset, as typing would. */
  @JSExport
  def insertAt(block: String, run: Int, offset: Int, text: String): Boolean =
    val runs = session.document.childrenOf(NodeId(block))
    runs.lift(run).exists { id =>
      session.update { transaction =>
        transaction.spliceText(id, offset, 0, text): Unit
      }.isRight
    }

  /** Sets the Normal style's font size; `true` if the session took it. */
  @JSExport
  def restyle(points: Int): Boolean =
    StyleSheet.of(session.document).style(DefaultTemplate.Normal).exists { normal =>
      session
        .dispatch(
          FormatCommands.ModifyStyle,
          normal.copy(format =
            normal.format.copy(marks = normal.format.marks + FontSize.points(points))
          )
        )
        .isRight
    }

  /** Gives a block a paragraph style; `true` if the session took it. */
  @JSExport
  def applyStyle(block: String, style: String): Boolean =
    val runs = session.document.childrenOf(NodeId(block)).flatMap(session.document.node).collect {
      case run: TextNode => run
    }
    runs.nonEmpty &&
    session
      .update(
        _.select(
          RangeSelection(
            Point.textBefore(runs.head.id, 0),
            Point.textBefore(runs.last.id, runs.last.text.length)
          )
        ): Unit
      )
      .isRight &&
    session.dispatch(FormatCommands.ApplyStyle, StyleId(style)).isRight
