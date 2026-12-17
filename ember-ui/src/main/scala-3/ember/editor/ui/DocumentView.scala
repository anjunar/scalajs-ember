package ember.editor.ui

import ember.editor.core.*
import ember.editor.html.*
import com.anjunar.scalaee.ui.browser.{RenderRoot, UiBrowser}
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime, UiEnvironment}
import com.anjunar.scalaee.ui.ssr.{SsrRoot, UiServer}

/** Die Dokumentansicht: haengt eine Sitzung an einen Ort im UI-Baum.
  *
  * ==Commit und Projektion sind zwei Zeitpunkte==
  *
  * §5 trennt beides ausdruecklich. Der Kern veroeffentlicht einen Zustand; ob eine Ansicht ihn
  * zeigt, ist eine andere Frage. Ein Commit-Konsument darf `commit.current` lesen, aber nicht
  * daraus schliessen, dass irgendetwas gerendert ist -- dafuer gibt es [[onProjected]], das
  * '''nach''' der Projektion mit der tatsaechlich dargestellten Revision meldet.
  *
  * ==Derselbe Weg fuer SSR und Browser==
  *
  * [[mount]] nimmt eine beliebige Wurzel. Mit einer `DomRoot` entsteht die Editierflaeche, mit
  * einer `SsrRoot` die serverseitige Ausgabe -- aus derselben [[HtmlSemantics]] und demselben Code.
  * Dass beide dasselbe liefern, ist damit keine Absprache zwischen zwei Implementierungen, sondern
  * eine Tautologie.
  */
final class DocumentView private (
    session: EditorSession,
    projection: DocumentProjection
) extends ProjectedView:

  private var listeners    = Vector.empty[(Long, Revision => Unit)]
  private var nextHandle   = 0L
  private var commits      = Subscription.cancelled
  private var disposedFlag = false

  private var rootComponent: AbstractComponent = null
  private var shown: Revision                  = Revision.initial

  /** Die Wurzelkomponente der Ansicht. */
  def root: AbstractComponent = rootComponent

  /** Die Revision, die gerade dargestellt ist (§5).
    *
    * Der Gegenwert zu [[onProjected]] fuer alle, die nicht von Anfang an zuhoeren konnten: eine
    * Registrierung nach dem Mount hat nichts verpasst, weil hier steht, was zu sehen ist.
    */
  def projectedRevision: Revision = shown

  /** Die Komponente zu einer Knoten-ID. Fuer Tests und spaeter fuer den SelectionPort (P21). */
  def componentFor(nodeId: NodeId): Option[AbstractComponent] = projection.componentFor(nodeId)

  /** Every component of a node: one, or, for the root of a story shown apart ([[mountStory]]), its
    * place in the root's tree and its own view.
    */
  override def componentsFor(nodeId: NodeId): Vector[AbstractComponent] =
    projection.componentsFor(nodeId)

  override def storyRoots: Vector[NodeId] = projection.storyRoots

  /** Shows a story apart from the root's tree (docs/WORD-LEVEL-PLAN.md, 5.2.1; WL6): the subtree at
    * `at` -- a note's text, which the flow view lists after the body --, with `root()` as the view
    * of `at`, a container that holds the views of its children. The caller places what this
    * returns, under [[root]] so that the input finds it, and takes it down with [[unmountStory]].
    * The views follow every commit, before [[onProjected]] is told. `None` if there is no such
    * node.
    */
  def mountStory(at: NodeId, root: () => AbstractComponent): Option[AbstractComponent] =
    if disposedFlag then None else projection.mountStory(session.document, at, root)

  /** Takes a story shown with [[mountStory]] down. */
  def unmountStory(at: NodeId): Unit = if !disposedFlag then projection.unmountStory(at)

  /** Brings the views of nodes up to date with what they show from elsewhere than their node: a
    * table of contents its headings' (WL6).
    */
  def refresh(nodes: Iterable[NodeId]): Unit = if !disposedFlag then projection.refresh(nodes)

  /** Calls `listener` after the views were brought to a commit and before [[onProjected]]'s
    * listeners: for a caller that shows more of the session than the views and must have shown it
    * when the selection is written, such as the notes after the body.
    */
  def onApplied(listener: Commit => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      appliedListeners = appliedListeners :+ (handle, listener)
      Subscription(() => appliedListeners = appliedListeners.filterNot(_._1 == handle))

  private var appliedListeners = Vector.empty[(Long, Commit => Unit)]

  /** Anzahl projizierter Knoten. */
  def size: Int = projection.size

  /** Rebuilds a node's view from the current document (§15.4).
    *
    * The wider repair, for when a native mutation left something a text reset cannot fix -- an
    * element that was replaced, a child that was moved by a browser extension. The node's
    * components are unmounted and built again from the document; the document itself has to be
    * right already.
    *
    * The root cannot be rebuilt this way: that is a replacement of the whole view and belongs to
    * whoever owns it (§15.1).
    */
  def rebuild(nodeId: NodeId): Boolean =
    !isDisposed && nodeId != session.document.rootId && projection.rebuild(nodeId)

  /** Rebuilds one text run's DOM from the current document (§15.4).
    *
    * For a caller that has found the browser leaving extra nodes in a run's wrapper. It is not a
    * repair of the '''document''' -- that has to be right already -- but of the view, and it is the
    * only way back to §15.1's "one stable wrapper with one text child" once something else has
    * written there.
    */
  def resetRun(nodeId: NodeId): Boolean =
    (projection.componentFor(nodeId), session.document.node(nodeId)) match
      case (Some(run: TextRunElement), Some(text: TextNode)) =>
        run.resetText(text.text)
        true
      case _ => false

  def isDisposed: Boolean = disposedFlag

  /** Meldet den Abschluss einer Projektion mit der dargestellten Revision (§5, §15.1). */
  def onProjected(listener: Revision => Unit): Subscription =
    if disposedFlag then Subscription.cancelled
    else
      nextHandle += 1
      val handle = nextHandle
      listeners = listeners :+ (handle, listener)
      Subscription(() => listeners = listeners.filterNot(_._1 == handle))

  def dispose(): Unit =
    if !disposedFlag then
      disposedFlag = true
      commits.dispose()
      projection.unmount()
      listeners = Vector.empty
      appliedListeners = Vector.empty
      rootComponent = null

  private def mountInto(place: AbstractComponent => AbstractComponent): Unit =
    rootComponent = projection.mount(session.document)(place)
    shown = session.state.revision
    commits = session.onCommit { commit =>
      if !disposedFlag then
        projection.apply(commit)
        appliedListeners.foreach { (_, listener) =>
          try listener(commit)
          catch case _: Throwable => ()
        }
        shown = commit.current.revision
        announce(shown)
    }
    // Hier wird bewusst nicht gemeldet. Ein Zuhoerer kann zu diesem Zeitpunkt nicht existieren
    // -- die Ansicht wird erst nach diesem Aufruf zurueckgegeben. Wer den Anfangsstand
    // braucht, liest [[projectedRevision]].

  /** Ein gescheiterter Beobachter reisst die uebrigen nicht mit -- dieselbe Regel wie fuer
    * Commit-Listener (§10, Schritt 7). Die Projektion ist zu diesem Zeitpunkt fertig.
    */
  private def announce(revision: Revision): Unit =
    listeners.foreach { (_, listener) =>
      try listener(revision)
      catch case _: Throwable => ()
    }

object DocumentView:

  /** Haengt eine Sitzung als Wurzel eines eigenen Baums an `root`.
    *
    * Eine `DomRoot` um ein Element ist die Editierflaeche, die den Baum allein ausmacht; eine
    * `SsrRoot` die serverseitige Ausgabe, die `root.collectHtml()` danach liest. Die Umgebung ist
    * die des Browsers, wie die von `UiBrowser.render`.
    */
  def mount(
      session: EditorSession,
      root: RenderRoot,
      views: ViewSupport,
      profile: RenderProfile = RenderProfile.Editor,
      environment: UiEnvironment = UiBrowser.environment()
  ): DocumentView =
    val view = new DocumentView(session, new DocumentProjection(views, profile))
    view.mountInto(Runtime.mountRoot(_, root, environment))
    view

  /** Haengt eine Sitzung unter `parent`, an dessen Ende.
    *
    * Steht die Ansicht in einer groesseren Anwendung, gehoert sie deren Komponente: dann raeumt ein
    * `Runtime.unmount` dort auch die Ansicht ab, und [[DocumentView.dispose]] bleibt trotzdem
    * gefahrlos. Wo ihre Knoten stehen, folgt aus dem Baum; 1.x gab dafuer einen Cursor mit.
    */
  def mountChild(
      session: EditorSession,
      parent: AbstractComponent,
      views: ViewSupport,
      profile: RenderProfile = RenderProfile.Editor
  ): DocumentView =
    val view = new DocumentView(session, new DocumentProjection(views, profile))
    view.mountInto(Runtime.mount(_, parent))
    view

  /** Rendert ein Dokument einmalig als HTML -- ohne Browser, ohne Sitzung.
    *
    * §9: "SSR rendert ein Document ohne lokale Selection, History oder Fokus." Genau deshalb nimmt
    * diese Methode ein [[Document]] und keine Sitzung: was hier entstehen soll, ist das Dokument,
    * nicht der Zustand einer Bearbeitung.
    *
    * Voreingestellt ist [[RenderProfile.Content]] -- die ausgelieferte Fassung traegt keine
    * Editor-Metadaten (§19.1).
    *
    * Die Gruppenanker der UI-Runtime (`<!--ui:KeyedChildren:start-->`) stehen in beiden Profilen.
    * Das ist Absicht: P20 braucht sie zum Hydrieren, und ein Kommentarknoten ist im ausgelieferten
    * Dokument weder sichtbar noch semantisch.
    */
  def renderToHtml(
      document: Document,
      views: ViewSupport,
      profile: RenderProfile = RenderProfile.Content
  ): String =
    val root       = new SsrRoot()
    val projection = new DocumentProjection(views, profile)
    val mounted    = projection.mount(document)(Runtime.mountRoot(_, root, UiServer.environment()))
    try root.collectHtml()
    finally Runtime.unmount(mounted)
