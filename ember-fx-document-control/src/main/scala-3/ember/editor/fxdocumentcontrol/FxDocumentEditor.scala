package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.text.Label
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.*
import ember.editor.clipboard.{ClipboardCodec, ClipboardExtension}
import ember.editor.core.*
import ember.editor.decoration.{DecorationLayer, SpellChecker, SpellingDecorations}
import ember.editor.document.{DocumentProfile, DocumentSpelling}
import ember.editor.fx.FxViewOptions
import ember.editor.fxdecoration.FxDecorations
import ember.editor.fxdocument.FxDocumentViews
import ember.editor.fxstandard.FxTableColumnResize
import ember.editor.fxinput.{FxCompositionGate, FxEditableComponent, FxInputOptions}
import ember.editor.fxtoolbar.FxEditorToolbar
import ember.editor.history.History
import ember.editor.input.{EditorMode, TabPolicy}
import ember.editor.inputsupport.{StandardInput, TableInput}
import ember.editor.json.DocumentJson
import ember.editor.search.FindReplace
import javafx.application.Platform
import javafx.scene.control as jfxc
import javafx.scene.input.ContextMenuEvent
import javafx.scene.layout.Priority

/** What an [[FxDocumentEditor]] is made with: the labels of its toolbar and dialogs, how it shows
  * the document (WL2 has the continuous surface only), the Word profile, and a dictionary to check
  * spelling with (`ember-fx-spelling` reads Hunspell's), without which there is no spell check.
  */
final case class FxDocumentEditorOptions(
    text: ActionText = ActionText.English,
    view: DocumentViewOption = DocumentViewOption.Flow,
    profile: DocumentProfile = new DocumentProfile(),
    spelling: Option[SpellChecker] = None
)

/** The editor of the Word profile on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.12): the twin of the
  * browser's `DocumentEditor`, with the same actions (`ember-actions`) drawn by [[FxEditorToolbar]]
  * over the editable view of `ember-fx-document`, and a status line for a refused action. Its value
  * is Ember JSON.
  *
  * Tab types a tab character, or moves a list item; Escape, then Tab, leaves the editor. Since WL4
  * it finds and replaces over every story (Ctrl+F or Ctrl+H for the dialog, F3 and Shift+F3 to find
  * again), its matches painted over the text.
  *
  * Make one with [[FxDocumentEditor.create]] or [[FxDocumentEditor.documentEditor]]. On the JavaFX
  * application thread only.
  */
final class FxDocumentEditor private (
    initial: Document,
    val options: FxDocumentEditorOptions,
    resolved: ResolvedExtensions,
    val history: History
) extends VBox:

  private val profile = options.profile
  private val gate    = new FxCompositionGate()

  /** The editor's session. */
  val session: EditorSession =
    val config = resolved.sessionConfig()
    EditorSession
      .create(initial, resolved, config.copy(preCommitRules = config.preCommitRules :+ gate.rule))
      .fold(
        errors => throw new IllegalArgumentException(errors.map(_.render).mkString("; ")),
        identity
      )

  // The views read the labels of numbered blocks from the session's index.
  profile.labels.follow(session)

  private var editorComponent: FxEditableComponent = null
  private var toolbarComponent: FxEditorToolbar    = null
  private var statusLabel: jfxc.Label              = null
  private var changes                              = Vector.empty[String => Unit]
  private var commits: Subscription                = null
  private var columns: FxTableColumnResize         = null

  /** The decorations over the document: the matches of a search (WL4). */
  val decorations: DecorationLayer = DecorationLayer.attach(session)

  /** Find and replace over every story of the document (WL4). */
  val find: FindReplace = new FindReplace(session)

  private val searching = decorations.add(find)

  private var painter: FxDecorations = null

  /** What paints [[decorations]] over the text, once mounted. */
  def decorationPainter: FxDecorations = painter

  /** The spell check, if the options give a dictionary (WL4): JavaFX has none of its own. */
  val spelling: Option[SpellingDecorations] = options.spelling.map(checker =>
    DocumentSpelling.decorations(
      checker,
      profile.resolver,
      schedule = run => Platform.runLater(() => run())
    )
  )

  private val proofing = spelling.map(decorations.add)

  private var menu: Option[jfxc.ContextMenu] = None

  /** The spelling menu, while it shows. */
  def spellingMenu: Option[jfxc.ContextMenu] = menu.filter(_.isShowing)

  // Over a misspelt word: its suggestions, then Ignore All.
  private def showSpellingMenu(event: ContextMenuEvent): Unit =
    for
      source <- spelling
      view  = editorComponent.view
      local = view.content.sceneToLocal(event.getSceneX, event.getSceneY)
      point <- view.positions.pointAt(local.getX, local.getY)
      found <- source.misspeltAt(point)
    do
      event.consume()
      menu.foreach(_.hide())
      val context     = new jfxc.ContextMenu()
      val suggestions = source.suggestions(found, 5)
      if suggestions.isEmpty then
        val none = new jfxc.MenuItem(options.text("spelling-none"))
        none.setDisable(true)
        context.getItems.add(none)
      else
        suggestions.foreach { word =>
          val item = new jfxc.MenuItem(word)
          item.setOnAction(_ =>
            actions.correct(found, word).left.foreach(error => report(error.message))
          )
          context.getItems.add(item)
        }
      val ignore = new jfxc.MenuItem(options.text("spelling-ignore-all"))
      ignore.setOnAction(_ => source.ignore(found.word))
      context.getItems.addAll(new jfxc.SeparatorMenuItem(), ignore)
      menu = Some(context)
      context.show(view.content, event.getScreenX, event.getScreenY)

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

  /** The editable view, once mounted. */
  def editor: FxEditableComponent = editorComponent

  /** The toolbar, once mounted. */
  def toolbar: FxEditorToolbar = toolbarComponent

  /** The status line's text: the reason of the last refused action. */
  def status: String = if statusLabel == null then "" else statusLabel.getText

  override def compose(): Unit =
    DslLayer.render(this) {
      node.getStyleClass.add("ember-fx-document-editor")
      node.setSpacing(4.0)
      toolbarComponent = FxEditorToolbar.editorToolbar(
        session,
        actions.groups,
        options.text("toolbar"),
        () => focus(),
        error => report(error.message)
      )()
      editorComponent = FxEditableComponent.editor(
        session,
        FxDocumentViews.of(profile).support,
        FxDocumentViews.theme,
        FxViewOptions(),
        FxInputOptions(
          keys = DocumentInput.keys ++ DocumentInput.find(
            () => toolbarComponent.showDialog("find-replace"),
            forward => actions.findAgain(forward),
            message => report(message)
          ) ++ DocumentInput.tab ++ StandardInput.everythingKeys ++ TableInput.keys,
          tabPolicy = TabPolicy.IndentsUntilEscape,
          history = Some(history),
          clipboard = Some(
            new ClipboardCodec(
              "ember.document",
              resolved.schema,
              profile.json,
              profile.html,
              profile.htmlImport,
              htmlPolicy = profile.htmlPolicy
            )
          ),
          composition = gate,
          errors = message => report(message)
        )
      ) {}
      statusLabel = Label.label("")().node
      statusLabel.getStyleClass.add("ember-fx-editor-status")
      statusLabel.setWrapText(true)
    }
    javafx.scene.layout.VBox.setVgrow(editorComponent.view.node, Priority.ALWAYS)
    columns = FxTableColumnResize.attach(editorComponent.view)
    painter = FxDecorations.attach(decorations, editorComponent.view)
    editorComponent.view.content.addEventHandler(
      ContextMenuEvent.CONTEXT_MENU_REQUESTED,
      (event: ContextMenuEvent) => showSpellingMenu(event)
    )
    report("")
    commits = session.onCommit { commit =>
      if !commit.changes.isEmpty then
        report("")
        if changes.nonEmpty then
          val value = json
          changes.foreach(_(value))
    }

  private def report(message: String): Unit =
    if statusLabel != null then
      statusLabel.setText(message)
      statusLabel.setVisible(message.nonEmpty)
      statusLabel.setManaged(message.nonEmpty)

  private def available: Boolean =
    editorComponent != null && !editorComponent.input.isDisposed &&
      editorComponent.input.mode == EditorMode.Editable && editorComponent.input.composing.isEmpty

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
  def editable: Boolean =
    editorComponent != null && editorComponent.input.mode == EditorMode.Editable

  def editable_=(on: Boolean): Unit =
    if editorComponent != null then
      editorComponent.input.mode = if on then EditorMode.Editable else EditorMode.ReadOnly
      toolbarComponent.refresh()

  /** Puts the focus into the document. */
  def focus(): Unit =
    if editorComponent != null then editorComponent.view.content.requestFocus()

  override protected def onDispose(): Unit =
    if commits != null then commits.dispose()
    if columns != null then columns.dispose()
    if painter != null then painter.dispose()
    menu.foreach(_.hide())
    proofing.foreach(_.dispose())
    searching.dispose()
    find.dispose()
    decorations.dispose()
    profile.labels.unfollow(session)
    super.onDispose()

object FxDocumentEditor:

  /** An editor for `document` (Ember JSON), or an empty one with the default template; mount it as
    * a child of a component.
    */
  def create(
      document: Option[String] = None,
      options: FxDocumentEditorOptions = FxDocumentEditorOptions()
  ): Either[String, FxDocumentEditor] =
    val generator = NodeIdGenerator.random("d")
    val history   = new History()
    for
      resolved <- ExtensionResolver
        .resolve(
          options.profile.extensions(generator) ++
            Vector(history, new ClipboardExtension(generator))
        )
        .left
        .map(_.map(_.render).mkString("; "))
      initial <- document match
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
    yield new FxDocumentEditor(initial, options, resolved, history)

  /** The editor as a child of the enclosing component, in Scala EE UI's DSL; a document that cannot
    * be read is an `IllegalArgumentException`.
    */
  def documentEditor(
      document: Option[String] = None,
      options: FxDocumentEditorOptions = FxDocumentEditorOptions()
  )(body: FxDocumentEditor ?=> Unit = ())(using AbstractComponent): FxDocumentEditor =
    DslLayer.child(
      create(document, options).fold(error => throw new IllegalArgumentException(error), identity)
    )(body)
