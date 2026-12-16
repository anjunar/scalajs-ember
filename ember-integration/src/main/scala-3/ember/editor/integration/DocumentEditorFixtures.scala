package ember.editor.integration

import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.core.*
import ember.editor.decoration.SpellChecker
import ember.editor.document.DocumentSample
import ember.editor.documentcontrol.{DocumentEditor, DocumentEditorOptions}
import ember.editor.format.*
import ember.editor.input.WriteIntent
import ember.editor.json.DocumentJson
import ember.editor.richtext.Flow
import org.scalajs.dom

import scala.scalajs.js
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
    * it checks spelling against that list, in every language, in place of the browser's.
    */
  @JSExport
  def mount(
      container: dom.Element,
      language: String,
      sample: Boolean,
      words: js.UndefOr[js.Array[String]] = js.undefined
  ): String =
    dispose()
    val options = DocumentEditorOptions(
      text = ActionText.forLanguage(language),
      view = DocumentViewOption.Flow,
      name = "Dokument",
      spelling = words.toOption.map { list =>
        val known = list.toSet
        SpellChecker.ofWords(Map(None -> known, Some("en") -> known, Some("de") -> known))
      }
    )
    val source =
      if !sample then None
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
