package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.text.Label
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.*
import ember.editor.clipboard.{ClipboardCodec, ClipboardExtension}
import ember.editor.core.*
import ember.editor.decoration.{DecorationLayer, SpellChecker, SpellingDecorations}
import ember.editor.document.{DocumentProfile, DocumentSpelling}
import ember.editor.fx.{FxTheme, FxViewOptions}
import ember.editor.fxdecoration.FxDecorations
import ember.editor.fxdocument.{FxDocumentPages, FxDocumentViews, FxPagedView}
import ember.editor.fxstandard.FxTableColumnResize
import ember.editor.fxinput.{FxCompositionGate, FxEditableComponent, FxInputOptions}
import ember.editor.fxtoolbar.FxEditorToolbar
import ember.editor.toolbar.ToolbarGroup
import ember.editor.history.History
import ember.editor.input.{EditorMode, TabPolicy}
import ember.editor.inputsupport.{StandardInput, TableInput}
import ember.editor.json.DocumentJson
import ember.editor.search.FindReplace
import javafx.application.Platform
import javafx.scene.control as jfxc
import javafx.scene.input.{ContextMenuEvent, MouseButton, MouseEvent}
import javafx.scene.layout.Priority

/** What an [[FxDocumentEditor]] is made with: the labels of its toolbar and dialogs, how it shows
  * the document (the continuous view or pages to begin with, or the continuous view only), the Word
  * profile, a dictionary to check spelling with (`ember-fx-spelling` reads Hunspell's), without
  * which there is no spell check, and what the page module gives (`FxPageViews.pages` of
  * `ember-fx-page`) for an editor that shows pages: it adds the sections to the profile. Without
  * it, or with [[DocumentViewOption.FlowOnly]], there are no pages and the profile stays as it is.
  * `additions` are toolbar groups the application adds after the editor's own, as the page module's
  * Layout group (`PageActions` of `ember-page-actions`); those about pages are left out where there
  * are none.
  */
final case class FxDocumentEditorOptions(
    text: ActionText = ActionText.English,
    view: DocumentViewOption = DocumentViewOption.Flow,
    profile: DocumentProfile = new DocumentProfile(),
    spelling: Option[SpellChecker] = None,
    pages: Option[FxDocumentPages] = None,
    additions: Vector[EditorAddition] = Vector.empty
):

  /** The pages, unless the view is the continuous one only. */
  private[fxdocumentcontrol] def pagesInUse: Option[FxDocumentPages] =
    if view == DocumentViewOption.FlowOnly then None else pages

  /** The profile with the pages' addition where there are pages. */
  private[fxdocumentcontrol] def profileInUse: DocumentProfile =
    pagesInUse.fold(profile)(_.profile(profile))

  /** The additions the editor shows: those about pages only where there are pages. */
  private[fxdocumentcontrol] def additionsInUse: Vector[EditorAddition] =
    additions.filter(addition => !addition.needsPages || pagesInUse.isDefined)

  /** The addition whose chrome stands in the toolbar's place, if there is one: the last. */
  private[fxdocumentcontrol] def chromeInUse: Option[FxEditorChromeAddition] =
    additionsInUse.collect { case addition: FxEditorChromeAddition => addition }.lastOption

/** The editor of the Word profile on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.12): the twin of the
  * browser's `DocumentEditor`, with the same actions (`ember-actions`) drawn by [[FxEditorToolbar]]
  * over the editable view of `ember-fx-document`, and a status line for a refused action. Its value
  * is Ember JSON.
  *
  * Tab types a tab character, or moves a list item; Escape, then Tab, leaves the editor. Since WL4
  * it finds and replaces over every story (Ctrl+F or Ctrl+H for the dialog, F3 and Shift+F3 to find
  * again), its matches painted over the text.
  *
  * An addition may bring another command surface, a ribbon ([[FxEditorChromeAddition]],
  * docs/RIBBON-PLAN.md): it then stands where the toolbar would be, and no toolbar is mounted.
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

  private val profile     = options.profileInUse
  private val pageSupport = options.pagesInUse
  private val gate        = new FxCompositionGate()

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
  private var holder: VBox                         = null
  private var chromeHolder: VBox                   = null
  private var paged: Option[FxPagedView]           = None
  private var switched                             = Vector.empty[Boolean => Unit]
  private var statusBar: FxDocumentStatusBar       = null
  private var rulerBar: Option[FxDocumentRuler]    = None
  private var rulerWatch: Subscription             = Subscription.cancelled
  private var zoomLevel                            = 1.0
  private var themeInUse: FxTheme                  = FxDocumentViews.theme
  private var themeWaits                           = false
  private var laidOut: Subscription                = Subscription.cancelled
  // The flow view's notes after the body, while the continuous view is shown (WL6).
  private var flowFollow: Subscription = Subscription.cancelled
  // What the additions that draw on the view hang on it (D-WL202).
  private var attached = Vector.empty[Subscription]

  private val chromeAdded                            = options.chromeInUse
  private var chromeHost: Option[FxEditorChromeHost] = None
  private var mountedChrome: Option[FxEditorChrome]  = None
  private var sides                                  = Vector.empty[javafx.scene.Node]
  private var rulerWanted                            = true
  private var pointed                                = Vector.empty[() => Unit]
  private var clicks                                 = Vector.empty[MouseEvent => Unit]

  // Hears the clicks in the document, over a switch of the view: for a chrome.
  private[fxdocumentcontrol] def onClick(listener: MouseEvent => Unit): Subscription =
    clicks :+= listener
    Subscription(() => clicks = clicks.filterNot(_ eq listener))

  // D-WL116. Writing a long document as JSON takes longer than a keystroke may: the listeners hear
  // of changes once typing pauses, as the word count does, and a change still waiting is told when
  // the editor is disposed.
  private val changePause = new javafx.animation.PauseTransition(javafx.util.Duration.millis(300))
  changePause.setOnFinished(_ => tellChanges())

  private def tellChanges(): Unit =
    if changes.nonEmpty then
      val value = json
      changes.foreach(_(value))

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

  /** The toolbar's groups: the actions', then the application's additions, as the Layout group
    * where there are pages (D-WL112).
    */
  val groups: Vector[ToolbarGroup] =
    actions.groups ++ options.additionsInUse.flatMap(
      _.groups(session, options.text, () => available)
    )

  /** What the status bar shows: the page, the words, the language, the zoom (WL5). */
  val documentStatus: DocumentStatus = new DocumentStatus(session, actions, options.text)

  /** The status bar, once mounted. */
  def statusBarComponent: FxDocumentStatusBar = statusBar

  // What the status bar shows, read again.
  private def refreshStatus(wordsNow: Boolean): Unit =
    if statusBar != null then
      val pagesNow = paged.map { view =>
        val page = session.selection
          .collect { case range: RangeSelection => range.focus }
          .map {
            case Point.Text(id, _, _)     => id
            case Point.Children(id, _, _) => id
          }
          .flatMap(view.pageOfNode)
        (page, view.pageCount)
      }
      statusBar.show(pagesNow, zoomLevel, wordsNow)
      refreshRuler()

  /** The ruler over the caret's paragraph, where an addition gives one and while the editor shows
    * pages (D-WL114).
    */
  def ruler: Option[FxDocumentRuler] = rulerBar

  // The ruler lines up with the page of the caret's paragraph.
  private def refreshRuler(): Unit =
    rulerBar.foreach(
      _.show(paged.filter(_ => rulerWanted).flatMap(_ => pageEdge.map(_ -> zoomLevel)))
    )

  /** Whether the ruler is shown above the pages; none where no addition gives one. */
  def rulerShown: Option[Boolean] = Option.when(rulerBar.isDefined)(rulerWanted)

  /** Shows the ruler above the pages, or takes it away. */
  def showRuler(on: Boolean): Unit =
    rulerWanted = on
    refreshRuler()
    refreshCommands()

  // The scene x of the start edge of the page the caret's paragraph stands on.
  private def pageEdge: Option[Double] =
    session.selection
      .collect { case range: RangeSelection => range.focus }
      .map {
        case Point.Text(id, _, _)     => id
        case Point.Children(id, _, _) => id
      }
      .flatMap(editorComponent.view.positions.textBlockOf)
      .flatMap { block =>
        Iterator
          .iterate[javafx.scene.Node](block.flow)(_.getParent)
          .takeWhile(_ != null)
          .find(_.getStyleClass.contains("ember-fx-page"))
      }
      .map(page => page.localToScene(page.getLayoutBounds.getMinX, 0).getX)

  /** The scale the pages are shown at, 1 for 100 %; it stays over a switch. */
  def zoom: Double = zoomLevel

  /** Shows the pages at a scale, from 10 % to 500 %: the slider of the status bar. Nothing happens
    * while the editor shows the continuous view, which follows the window's width.
    */
  def setZoom(value: Double): Unit =
    paged.foreach { view =>
      view.setZoom(value)
      zoomLevel = view.zoom
      refreshStatus(wordsNow = false)
      // The toolbar shows no zoom, a chrome may.
      mountedChrome.foreach(_.refresh())
    }

  /** The editable view, once mounted. */
  def editor: FxEditableComponent = editorComponent

  /** The toolbar, once mounted; none (`null`) where an addition's chrome stands in its place, which
    * has the commands then ([[chrome]], [[showDialog]], [[refreshCommands]]).
    */
  def toolbar: FxEditorToolbar = toolbarComponent

  /** What an addition brought in the toolbar's place, such as a ribbon, once mounted
    * (docs/RIBBON-PLAN.md, 16.1).
    */
  def chrome: Option[FxEditorChrome] = mountedChrome

  /** The editor around the document as the items of a ribbon see it: its clipboard, its view, its
    * zoom, its ruler, printing and choosing a picture file.
    */
  lazy val shell: EditorShell = new FxShell(
    this,
    report,
    listener =>
      pointed :+= listener
      Subscription(() => pointed = pointed.filterNot(_ eq listener))
  )

  /** Opens the dialog of an item by its id, as its button does, whichever surface has the button.
    */
  def showDialog(id: String): Either[EditorError, Unit] = mountedChrome match
    case Some(chrome)                     => chrome.showDialog(id)
    case None if toolbarComponent != null => toolbarComponent.showDialog(id)
    case None                             => Left(ember.editor.toolbar.ToolbarFailure(id))

  /** The dialog of an item that is open, if one is, whichever surface opened it. */
  def openDialog: Option[ember.editor.fxtoolbar.FxFormDialog] =
    chromeHost
      .map(_.openDialog)
      .getOrElse(Option(toolbarComponent).flatMap(_.openDialog))

  /** Reads the commands' states again, after a change the session does not tell of. */
  def refreshCommands(): Unit = mountedChrome match
    case Some(chrome) => chrome.refresh()
    case None         => if toolbarComponent != null then toolbarComponent.refresh()

  /** Asks for a printer and prints the pages, where the page module prints; from the continuous
    * view it shows the pages as long.
    */
  private[fxdocumentcontrol] def printPages(): Unit =
    val flow = !showsPages
    if flow then showPages(true): Unit
    paged
      .flatMap(_.print)
      .foreach(print =>
        print(Option(node.getScene).map(_.getWindow).orNull).left
          .foreach(reason => report(RibbonText.over(options.text)("not-printed", reason)))
      )
    if flow then showPages(false): Unit

  /** The status line's text: the reason of the last refused action. */
  def status: String = if statusLabel == null then "" else statusLabel.getText

  override def compose(): Unit =
    DslLayer.render(this) {
      node.getStyleClass.add("ember-fx-document-editor")
      node.setSpacing(4.0)
      if chromeAdded.isDefined then chromeHolder = VBox.vbox()
      else
        toolbarComponent = FxEditorToolbar.editorToolbar(
          session,
          groups,
          options.text("toolbar"),
          () => focus(),
          error => report(error.message)
        )()
      rulerBar = options.additionsInUse
        .flatMap(_.ruler(session, actions, options.text, () => available))
        .headOption
        .map(model => DslLayer.child(new FxDocumentRuler(model, options.text, () => focus()))(()))
      holder = VBox.vbox()
      statusBar = DslLayer.child(
        new FxDocumentStatusBar(
          documentStatus,
          options.text,
          pageSupport.isDefined,
          on => showPages(on): Unit,
          setZoom
        )
      )(())
      statusLabel = Label.label("")().node
      statusLabel.getStyleClass.add("ember-fx-editor-status")
      statusLabel.setWrapText(true)
    }
    javafx.scene.layout.VBox.setVgrow(holder.node, Priority.ALWAYS)
    chromeAdded.foreach { addition =>
      val host = new FxEditorChromeHost(this, () => available, () => sides)
      chromeHost = Some(host)
      val chrome = addition.chrome(host)
      // What the chrome shows beyond its own height, a collapsed ribbon's panel, lies over the
      // document.
      chromeHolder.node.setViewOrder(-1)
      chromeHolder.node.getChildren.add(chrome.node)
      mountedChrome = Some(chrome)
    }
    mountView(options.view == DocumentViewOption.Page && pageSupport.isDefined)
    report("")
    commits = session.onCommit { commit =>
      if !commit.changes.isEmpty then
        report("")
        if changes.nonEmpty then changePause.playFromStart()
      refreshStatus(wordsNow = false)
      // Not inside the commit: the view that is to go still hears of it.
      if themeWaits then Platform.runLater(() => if !isDisposed && themeWaits then showTheme())
    }
    refreshStatus(wordsNow = true)

  private lazy val inputOptions: FxInputOptions = FxInputOptions(
    keys = DocumentInput.keys ++ DocumentInput.find(
      () => showDialog("find-replace"),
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

  // The editable view of the session, in pages or as one continuous view, and what hangs on it.
  private def mountView(pages: Boolean): Unit =
    val base    = FxDocumentViews.of(profile).support
    val support = pageSupport.fold(base)(addition =>
      if pages then addition.paged(base, profile, options.text.language)
      else addition.flow(base, profile, options.text.language)
    )
    DslLayer.renderInto(holder) {
      editorComponent = FxEditableComponent.editor(
        session,
        support,
        themeInUse,
        FxViewOptions(),
        inputOptions
      ) {}
    }
    javafx.scene.layout.VBox.setVgrow(editorComponent.node, Priority.ALWAYS)
    paged = if pages then pageSupport.map(_.attach(editorComponent.view)) else None
    flowFollow =
      if pages then Subscription.cancelled
      else pageSupport.fold(Subscription.cancelled)(_.attachFlow(editorComponent.view))
    paged.foreach(view => if zoomLevel != 1.0 then view.setZoom(zoomLevel))
    laidOut = paged.fold(Subscription.cancelled)(_.onLayout(() => refreshStatus(wordsNow = false)))
    rulerWatch = rulerBar.fold(Subscription.cancelled) { _ =>
      val scroll                                   = editorComponent.view.scrollPane
      val moved: javafx.beans.InvalidationListener = _ => refreshRuler()
      scroll.hvalueProperty.addListener(moved)
      scroll.viewportBoundsProperty.addListener(moved)
      Subscription { () =>
        scroll.hvalueProperty.removeListener(moved)
        scroll.viewportBoundsProperty.removeListener(moved)
      }
    }
    columns = FxTableColumnResize.attach(editorComponent.view)
    painter = FxDecorations.attach(decorations, editorComponent.view)
    val parts = new FxDocumentEditorView(this, editorComponent.view, painter, placeSide)
    attached = options.additionsInUse.collect { case addition: FxDocumentViewAddition =>
      addition.attach(parts)
    }
    editorComponent.view.content.addEventHandler(
      ContextMenuEvent.CONTEXT_MENU_REQUESTED,
      (event: ContextMenuEvent) => showSpellingMenu(event)
    )
    // After the input's own handler: the selection is made by then.
    editorComponent.view.content.addEventHandler(
      MouseEvent.MOUSE_RELEASED,
      (event: MouseEvent) => if event.getButton == MouseButton.PRIMARY then pointed.foreach(_())
    )
    editorComponent.view.content.addEventHandler(
      MouseEvent.MOUSE_CLICKED,
      (event: MouseEvent) =>
        if event.getButton == MouseButton.PRIMARY && event.isStillSincePress then
          clicks.foreach(_(event))
    )

  // A node on the right of the editable view: the two in a row where the view stood.
  private def placeSide(side: javafx.scene.Node): Subscription =
    val shown    = editorComponent.node
    val children = holder.node.getChildren
    val at       = children.indexOf(shown)
    if at < 0 then Subscription.cancelled
    else
      val row = new javafx.scene.layout.HBox(4.0)
      children.set(at, row)
      row.getChildren.addAll(shown, side)
      javafx.scene.layout.HBox.setHgrow(shown, Priority.ALWAYS)
      javafx.scene.layout.VBox.setVgrow(row, Priority.ALWAYS)
      sides :+= side
      Subscription { () =>
        sides = sides.filterNot(_ eq side)
        row.getChildren.clear()
        val now = holder.node.getChildren.indexOf(row)
        if now >= 0 then holder.node.getChildren.set(now, shown)
      }

  private def unmountView(): Unit =
    attached.foreach(_.dispose())
    attached = Vector.empty
    menu.foreach(_.hide())
    laidOut.dispose()
    flowFollow.dispose()
    rulerWatch.dispose()
    paged.foreach(_.dispose())
    paged = None
    if columns != null then columns.dispose()
    if painter != null then painter.dispose()
    if editorComponent != null && !editorComponent.isDisposed then Runtime.unmount(editorComponent)

  /** The pages, while the editor shows them. */
  def pages: Option[FxPagedView] = paged

  /** Whether the editor can show pages: the options give them and allow a switch. */
  def canShowPages: Boolean = pageSupport.isDefined

  /** Whether the editor shows pages now. */
  def showsPages: Boolean = paged.isDefined

  /** Shows the pages or the continuous view (D-WL109). The session stays, with its document, its
    * selection and its history; the editable view is made again over it, with the focus if the
    * editor had it. Nothing happens where the editor cannot show pages, before it is mounted, or
    * while an input method composes. Returns whether the editor shows pages afterwards.
    */
  def showPages(on: Boolean): Boolean =
    if editorComponent != null && on != showsPages && pageSupport.isDefined &&
      editorComponent.input.composing.isEmpty
    then
      remountView(on)
      switched.foreach(_(on))
    showsPages

  // The editable view made again over the session: with the focus if the editor had it, and
  // read-only if it was.
  private def remountView(pages: Boolean): Unit =
    val focused = hasFocus
    val mode    = editorComponent.input.mode
    unmountView()
    mountView(pages)
    if mode != editorComponent.input.mode then editorComponent.input.mode = mode
    themeWaits = false
    if focused then
      // The view's content is in the scene once its scroll pane has a skin.
      editorComponent.node.applyCss()
      editorComponent.view.content.requestFocus()
      if !hasFocus then Platform.runLater(() => if !isDisposed then focus())
    refreshCommands()
    refreshStatus(wordsNow = false)

  /** The fonts and colours the document is shown in: a Word document's, `FxDocumentViews.theme`,
    * unless an application sets its own.
    */
  def theme: FxTheme = themeInUse

  /** Shows the document in other fonts and colours, for an application that follows a light and a
    * dark theme: `editor.theme = FxDocumentViews.theme.copy(background = ..., textColor = ...)`,
    * before the editor is mounted or at any time after. The document does not change. On a dark
    * page it is drawn with the colours it names as `FxTheme.ink` and `FxTheme.fill` show them; its
    * automatic colours are the theme's.
    *
    * The session stays, with its document, its selection and its history, and so does the place the
    * view is scrolled to; the editable view is made again over it. While an input method composes
    * the theme waits until it is done. The sheets of the pages have colours of their own
    * (`FxPageOptions` of `ember-fx-page`).
    */
  def theme_=(value: FxTheme): Unit =
    if value != themeInUse then
      themeInUse = value
      if editorComponent != null then
        if editorComponent.input.composing.isEmpty then showTheme() else themeWaits = true

  private def showTheme(): Unit =
    if editorComponent.input.composing.isEmpty then
      val place = editorComponent.view.scrollPane.getVvalue
      remountView(showsPages)
      val shown              = editorComponent.view
      def scrollBack(): Unit =
        holder.node.layout()
        shown.scrollPane.setVvalue(place)
      shown.scrollPane.applyCss()
      scrollBack()
      // The content knows its height at its width only after a second layout, which it asks for in
      // the first (F-FX1-8).
      Platform.runLater(() => if !shown.isDisposed then scrollBack())

  /** Whether the focus is in the editable view: its scene's focus owner is the view or in it. */
  def hasFocus: Boolean =
    editorComponent != null && Option(editorComponent.view.content.getScene).exists { scene =>
      var node = scene.getFocusOwner
      while node != null && (node ne editorComponent.view.content) do node = node.getParent
      node != null
    }

  /** Calls `listener` after the editor switched between pages and the continuous view. */
  def onViewSwitch(listener: Boolean => Unit): Unit = switched :+= listener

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

  /** Calls `listener` with the JSON after the document changed, once typing pauses (D-WL116). */
  def onChange(listener: String => Unit): Unit = changes :+= listener

  /** Tells the change listeners now of a change that waits for typing to pause. */
  def flushChanges(): Unit =
    if changePause.getStatus == javafx.animation.Animation.Status.RUNNING then
      changePause.stop()
      tellChanges()

  /** Whether the user may edit. */
  def editable: Boolean =
    editorComponent != null && editorComponent.input.mode == EditorMode.Editable

  def editable_=(on: Boolean): Unit =
    if editorComponent != null then
      editorComponent.input.mode = if on then EditorMode.Editable else EditorMode.ReadOnly
      refreshCommands()

  /** Puts the focus into the document. */
  def focus(): Unit =
    if editorComponent != null then editorComponent.view.content.requestFocus()

  override protected def onDispose(): Unit =
    flushChanges()
    mountedChrome.foreach(_.dispose())
    chromeHost.foreach(_.dispose())
    attached.foreach(_.dispose())
    attached = Vector.empty
    if commits != null then commits.dispose()
    paged.foreach(_.dispose())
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
    val profile   = options.profileInUse
    for
      resolved <- ExtensionResolver
        .resolve(
          profile.extensions(generator) ++
            Vector(history, new ClipboardExtension(generator))
        )
        .left
        .map(_.map(_.render).mkString("; "))
      initial <- document match
        case Some(source) =>
          DocumentJson
            .decodeString(source, resolved.schema, profile.json)
            .map(_.document)
            .left
            .map(_.map(_.message).mkString("; "))
        case None =>
          profile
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
