package ember.editor.documentcontrol

import com.anjunar.scalaee.ui.browser.{DomRoot, UiBrowser}
import com.anjunar.scalaee.ui.component.Runtime
import ember.editor.actions.*
import ember.editor.browser.*
import ember.editor.browserdecoration.BrowserDecorations
import ember.editor.browsersupport.{EditorBindings, HistoryBindings, TableBindings, TableColumnResize, TableSelectionView}
import ember.editor.clipboard.*
import ember.editor.core.*
import ember.editor.decoration.DecorationLayer
import ember.editor.document.*
import ember.editor.history.*
import ember.editor.html.RenderProfile
import ember.editor.search.FindReplace
import ember.editor.input.*
import ember.editor.json.DocumentJson
import ember.editor.toolbar.EditorToolbar
import ember.editor.ui.DocumentView
import org.scalajs.dom

/** What a [[DocumentEditor]] is made with.
  *
  * @param text
  *   the labels of its toolbar and dialogs
  * @param view
  *   how it shows the document; WL2 has the continuous surface only
  * @param name
  *   the accessible name of the document surface; the toolbar is named after it
  * @param profile
  *   the Word profile: which links and images the document may hold
  */
final case class DocumentEditorOptions(
    text: ActionText = ActionText.English,
    view: DocumentViewOption = DocumentViewOption.Flow,
    name: String = "Document",
    profile: DocumentProfile = new DocumentProfile()
)

/** The editor of the Word profile in the browser (docs/WORD-LEVEL-PLAN.md, 5.12): a toolbar of the
  * profile's actions over the editable document, which shows the formatting `ember-format`
  * resolves, with tab stops, the style gallery and the font and paragraph dialogs. Its value is
  * Ember JSON. The Markdown control (`ember-control`) stays beside it.
  *
  * The shell grows with each phase of the plan; in WL3 it is the toolbar and the continuous
  * surface, whose tables take a cell selection dragged across them and column edges dragged. Tab
  * types a tab character, or moves a list item; Escape, then Tab, leaves the editor. Pasted HTML
  * keeps Word's styles, as the profile's import reads them. Since WL4 it finds and replaces over
  * every story (Ctrl+F or Ctrl+H for the dialog, F3 and Shift+F3 to find again), its matches
  * painted as decorations; the browser's own spell check works in it, in the language of each run.
  *
  * `mount` puts it into a container, which it owns until `dispose`.
  */
final class DocumentEditor private (
    container: dom.Element,
    document: Document,
    val options: DocumentEditorOptions,
    resolved: ResolvedExtensions,
    val history: History
):

  private val holder      = new CompositionHolder()
  private val profile     = options.profile
  private val toolbarHost = container.ownerDocument.createElement("div")
  private val surface     = container.ownerDocument.createElement("div")
  private var changes     = Vector.empty[String => Unit]
  private var disposed    = false

  container.classList.add("ember-document-editor")
  toolbarHost.classList.add("ember-document-editor__toolbar")
  surface.classList.add("ember-document-editor__surface")
  surface.setAttribute("aria-label", options.name)
  container.appendChild(toolbarHost)
  container.appendChild(surface)

  /** The editor's session. */
  val session: EditorSession =
    EditorSession
      .create(document, resolved, resolved.sessionConfig())
      .fold(
        errors => throw new IllegalArgumentException(errors.map(_.render).mkString("; ")),
        identity
      )

  /** The document view. */
  val view: DocumentView =
    DocumentView.mount(
      session,
      new DomRoot(surface),
      DocumentViews.of(profile),
      RenderProfile.Editor
    )

  private val tabs = DocumentTabs.attach(view, session, profile)

  private val labels = DocumentLabels.attach(view, session, profile, surface)

  /** The selection between the session and the browser. */
  val selection: SelectionPort = SelectionPort.attachTo(session, view, surface)

  /** The decorations over the document: the matches of a search, the selected cells of a table
    * (WL4).
    */
  val decorations: DecorationLayer = DecorationLayer.attach(session)

  private val painter = BrowserDecorations.attach(decorations, view, Some(surface))

  /** Find and replace over every story of the document (WL4). */
  val find: FindReplace = new FindReplace(session)

  private val searching = decorations.add(find)

  // A cell rectangle dragged across a table, painted as decorations, and the columns' edges, dragged
  // wider and narrower (WL3).
  private val cells = TableSelectionView.attach(session, view, selection, Some(decorations))

  private val columns =
    TableColumnResize.attach(session, surface.asInstanceOf[dom.HTMLElement])

  /** The input: typing, the keys of the profile and the standard ones, Tab as in Word. */
  val input: BrowserInputController = BrowserInputController.attachTo(
    session,
    view,
    selection,
    EditorBindings.everything,
    KeyboardBindings.fromChords(
      DocumentInput.keys ++ DocumentInput.find(
        () => toolbar.showDialog("find-replace"),
        forward => actions.findAgain(forward),
        message => toolbar.announce(message)
      )
    ) ++ KeyboardBindings.fromChords(DocumentInput.tab) ++ EditorBindings.everythingKeyboard ++
      TableBindings.keyboard,
    tabPolicy = TabPolicy.IndentsUntilEscape,
    semantics = Some(profile.html)
  )
  holder.bind(input)

  private val compositions = HistoryBindings.groupCompositions(input, history)

  private val clipboard = new BrowserClipboardController(
    session,
    selection,
    input,
    new ClipboardCodec(
      "ember.document",
      resolved.schema,
      profile.json,
      profile.html,
      profile.htmlImport,
      htmlPolicy = profile.htmlPolicy
    )
  )

  /** The actions of the toolbar, and of an application's own menus. */
  val actions: DocumentActions =
    new DocumentActions(
      session,
      profile.resolver,
      options.text,
      Some(history),
      () => available,
      Some(find)
    )

  /** The toolbar. */
  val toolbar: EditorToolbar = UiBrowser.render(toolbarHost)(
    new EditorToolbar(
      session,
      selection,
      Vector.empty,
      options.text("toolbar"),
      actions.groups
    )
  )

  private val commits = session.onCommit { commit =>
    if !commit.changes.isEmpty && changes.nonEmpty then
      val value = json
      changes.foreach(_(value))
  }

  private def available: Boolean =
    !disposed && input.mode == EditorMode.Editable && input.state == ControllerState.Ready

  /** The document as Ember JSON. */
  def json: String =
    DocumentJson
      .encodeToString(session.document, profile.json)
      .fold(
        errors => throw new IllegalStateException(errors.map(_.message).mkString("; ")),
        identity
      )

  /** Calls `listener` with the JSON after every change of the document. */
  def onChange(listener: String => Unit): Unit = changes :+= listener

  /** Whether the user may edit. */
  def editable: Boolean = input.mode == EditorMode.Editable

  def editable_=(on: Boolean): Unit =
    input.setMode(if on then EditorMode.Editable else EditorMode.ReadOnly)
    toolbar.refresh()

  /** Puts the focus into the document. */
  def focus(): Unit = selection.scope.focus()

  def dispose(): Unit = if !disposed then
    disposed = true
    commits.dispose()
    clipboard.dispose()
    compositions.dispose()
    Runtime.unmount(toolbar)
    input.dispose()
    columns.dispose()
    cells.dispose()
    searching.dispose()
    find.dispose()
    painter.dispose()
    decorations.dispose()
    selection.dispose()
    tabs.dispose()
    labels.dispose()
    view.dispose()
    session.dispose()
    container.removeChild(toolbarHost)
    container.removeChild(surface)
    container.classList.remove("ember-document-editor")

object DocumentEditor:

  /** Mounts an editor for `document` (Ember JSON), or an empty one with the default template. */
  def mount(
      container: dom.Element,
      document: Option[String] = None,
      options: DocumentEditorOptions = DocumentEditorOptions()
  ): Either[String, DocumentEditor] =
    val generator = NodeIdGenerator.random("d")
    val history   = new History()
    val resolver  = ExtensionResolver.resolve(
      options.profile.extensions(generator) ++ Vector(history, new ClipboardExtension(generator))
    )
    for
      resolved <- resolver.left.map(_.map(_.render).mkString("; "))
      initial  <- document match
        case Some(source) =>
          DocumentJson
            .decodeString(source, resolved.schema, options.profile.json)
            .map(_.document)
            .left
            .map(_.map(_.message).mkString("; "))
        case None =>
          options.profile
            .emptyDocument(resolved.schema, generator)
            .left
            .map(_.map(_.toString).mkString("; "))
    yield new DocumentEditor(container, initial, options, resolved, history)
