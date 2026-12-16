package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.AbstractComponent
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.text.Label
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.*
import ember.editor.clipboard.{ClipboardCodec, ClipboardExtension}
import ember.editor.core.*
import ember.editor.decoration.DecorationLayer
import ember.editor.document.DocumentProfile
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
import javafx.scene.control as jfxc
import javafx.scene.layout.Priority

/** What an [[FxDocumentEditor]] is made with: the labels of its toolbar and dialogs, how it shows
  * the document (WL2 has the continuous surface only), and the Word profile.
  */
final case class FxDocumentEditorOptions(
    text: ActionText = ActionText.English,
    view: DocumentViewOption = DocumentViewOption.Flow,
    profile: DocumentProfile = new DocumentProfile()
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
