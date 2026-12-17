package ember.editor.fx

import ember.editor.core.*
import javafx.scene.Node
import javafx.scene.image.Image

/** What a node view gets to build with: the theme, the registered views, and the image loader. */
final class FxViewContext(
    val theme: FxTheme,
    val support: FxViewSupport,
    val images: FxImages
):

  private var hidden: Option[(TextNode, DocumentRead) => Boolean] = None

  /** Whether the view leaves a run out (docs/WORD-LEVEL-PLAN.md, 5.9; D-WL200): it has no geometry,
    * and the caret passes it. Set by [[FxDocumentView.hideRuns]].
    */
  def hides(run: TextNode, document: DocumentRead): Boolean = hidden.exists(_(run, document))

  private[fx] def hideRuns(which: Option[(TextNode, DocumentRead) => Boolean]): Unit =
    hidden = which

/** The JavaFX view of one node type that stands as a block: a paragraph, a list, a table.
  *
  * The counterpart of `ember-ui`'s `NodeView` on JavaFX. [[create]] builds the view, without its
  * children (the projection builds those, or a [[FxTextBlock]] renders them itself); [[accepts]]
  * says whether an existing view can show a new value of the node, [[update]] makes it show it. A
  * view that does not accept is replaced, with its subtree.
  */
trait FxNodeView[N <: EditorNode]:

  def nodeType: NodeType[N]

  def create(node: N, context: FxViewContext): FxView

  def accepts(view: FxView, node: N): Boolean

  def update(view: FxView, node: N, context: FxViewContext): Unit

  /** [[create]] with the document the node is in, for a view whose look depends on more than its
    * node: a paragraph whose style is in the head. The projection calls these; by default they
    * leave the document out.
    */
  def create(node: N, document: DocumentRead, context: FxViewContext): FxView =
    create(node, context)

  /** [[accepts]] with the document the node is in. */
  def accepts(view: FxView, node: N, document: DocumentRead): Boolean = accepts(view, node)

  /** [[update]] with the document the node is in. */
  def update(view: FxView, node: N, document: DocumentRead, context: FxViewContext): Unit =
    update(view, node, context)

/** How an inline node shows inside a [[FxTextBlock]]: an inline element (a link) passes a style on
  * to its children; an inline atom (an image, a line break) stands for one model index.
  */
trait FxInlineView[N <: EditorNode]:

  def nodeType: NodeType[N]

  /** For an inline element: the style its children are drawn in. */
  def style(node: N, inherited: FxTextStyle): FxTextStyle = inherited

  /** For an inline atom: what stands for it in the flow. */
  def atom(node: N, style: FxTextStyle, context: FxViewContext): FxInline =
    FxInline.Character('￼')

  /** For an inline atom whose look depends on more than its node -- a note's number, a field's
    * value: what stands for it in the flow, with the document it is in. Asked each time its block
    * draws, where [[atom]] is asked once for as long as the node stays the same object; a view
    * gives back the node it gave before while that still shows the right thing, and may change that
    * node itself. `None`, the default: the atom is drawn by [[atom]].
    */
  def atomIn(
      node: N,
      document: DocumentRead,
      style: FxTextStyle,
      context: FxViewContext
  ): Option[FxInline] = None

/** What stands for an inline atom in a `TextFlow`: one character, or one embedded node. Either way
  * it is one model index wide.
  */
enum FxInline:
  case Character(value: Char)
  case Embedded(node: Node)

/** An embedded node of a text flow that a mirror of the flow -- the part of a paragraph on the next
  * page -- shows as a copy of it rather than as an empty box of its size: a note's number, a
  * field's value (WL6).
  */
trait FxCopiedNode:

  /** A copy of the node as it looks now. */
  def copyNode(): Node

  /** Whether `copy`, which [[copyNode]] made, still looks like the node. */
  def copies(copy: Node): Boolean

/** How a mark changes the style of the text it is on. */
final case class FxMarkStyle(mark: MarkId, apply: FxTextStyle => FxTextStyle)

/** Turns a selection of a type the view does not know into the nodes it covers as a whole, which
  * the view then highlights: a table's cell selection becomes its cells.
  */
trait FxSelectionView:

  def covered(selection: Selection, document: DocumentRead): Option[Set[NodeId]]

/** The registered JavaFX views, for the projection to choose from by node type.
  *
  * The counterpart of `ember-ui`'s `ViewSupport`. `ember-fx` registers the document root
  * ([[FxCoreViews]]); `ember-fx-standard` the standard nodes; an application adds its own with
  * `++`. Later entries do not override earlier ones: the first view whose node type matches wins.
  */
final class FxViewSupport private (
    val blocks: Vector[FxNodeView[?]],
    val inlines: Vector[FxInlineView[?]],
    val marks: Vector[FxMarkStyle],
    val selections: Vector[FxSelectionView]
):

  def ++(other: FxViewSupport): FxViewSupport =
    new FxViewSupport(
      blocks ++ other.blocks,
      inlines ++ other.inlines,
      marks ++ other.marks,
      selections ++ other.selections
    )

  def blockFor(node: EditorNode): Option[FxNodeView[?]] =
    blocks.find(_.nodeType.project(node).isDefined)

  def inlineFor(node: EditorNode): Option[FxInlineView[?]] =
    inlines.find(_.nodeType.project(node).isDefined)

  private[fx] def create(
      node: EditorNode,
      document: DocumentRead,
      context: FxViewContext
  ): FxView =
    blockFor(node) match
      case Some(view) => build(view, node, document, context)
      case None       =>
        throw EditorContractViolation(
          s"No JavaFX view registered for `${node.id.value}` (${node.getClass.getSimpleName})."
        )

  private[fx] def update(
      view: FxView,
      node: EditorNode,
      document: DocumentRead,
      context: FxViewContext
  ): Boolean =
    blockFor(node).exists(refresh(_, view, node, document, context))

  /** The style of a run with these marks, inside text of the given style. */
  def styleOf(marks: MarkSet, inherited: FxTextStyle): FxTextStyle =
    this.marks.foldLeft(inherited)((style, mark) =>
      if marks.contains(mark.mark) then mark.apply(style) else style
    )

  /** The style an inline element passes on to its children. */
  def inlineStyle(node: ElementNode, inherited: FxTextStyle): FxTextStyle =
    inlineFor(node) match
      case Some(view) => styled(view, node, inherited)
      case None       => inherited

  /** What stands for an inline atom that depends on more than its node ([[FxInlineView.atomIn]]).
    */
  def atomIn(
      node: EditorNode,
      document: DocumentRead,
      style: FxTextStyle,
      context: FxViewContext
  ): Option[FxInline] =
    inlineFor(node).flatMap(view => derivedFrom(view, node, document, style, context))

  /** What stands for an inline atom. */
  def atomOf(node: EditorNode, style: FxTextStyle, context: FxViewContext): FxInline =
    inlineFor(node) match
      case Some(view) => atomFrom(view, node, style, context)
      case None       => FxInline.Character('￼')

  /** The nodes a selection covers as a whole, by the first selection view that knows its type. */
  def covered(selection: Selection, document: DocumentRead): Option[Set[NodeId]] =
    selections.iterator.map(_.covered(selection, document)).collectFirst { case Some(nodes) =>
      nodes
    }

  private def build[N <: EditorNode](
      view: FxNodeView[N],
      node: EditorNode,
      document: DocumentRead,
      context: FxViewContext
  ): FxView =
    view.nodeType
      .project(node)
      .map(view.create(_, document, context))
      .getOrElse(throw EditorContractViolation(s"The view rejects `${node.id.value}`."))

  private def refresh[N <: EditorNode](
      view: FxNodeView[N],
      shown: FxView,
      node: EditorNode,
      document: DocumentRead,
      context: FxViewContext
  ): Boolean =
    view.nodeType.project(node).exists { typed =>
      if view.accepts(shown, typed, document) then
        view.update(shown, typed, document, context)
        true
      else false
    }

  private def styled[N <: EditorNode](
      view: FxInlineView[N],
      node: EditorNode,
      inherited: FxTextStyle
  ): FxTextStyle =
    view.nodeType.project(node).map(view.style(_, inherited)).getOrElse(inherited)

  private def derivedFrom[N <: EditorNode](
      view: FxInlineView[N],
      node: EditorNode,
      document: DocumentRead,
      style: FxTextStyle,
      context: FxViewContext
  ): Option[FxInline] =
    view.nodeType.project(node).flatMap(view.atomIn(_, document, style, context))

  private def atomFrom[N <: EditorNode](
      view: FxInlineView[N],
      node: EditorNode,
      style: FxTextStyle,
      context: FxViewContext
  ): FxInline =
    view.nodeType
      .project(node)
      .map(view.atom(_, style, context))
      .getOrElse(FxInline.Character('￼'))

object FxViewSupport:

  val empty: FxViewSupport =
    new FxViewSupport(Vector.empty, Vector.empty, Vector.empty, Vector.empty)

  def apply(
      blocks: Seq[FxNodeView[?]] = Seq.empty,
      inlines: Seq[FxInlineView[?]] = Seq.empty,
      marks: Seq[FxMarkStyle] = Seq.empty,
      selections: Seq[FxSelectionView] = Seq.empty
  ): FxViewSupport =
    new FxViewSupport(blocks.toVector, inlines.toVector, marks.toVector, selections.toVector)

/** Loads the images of inline image nodes, and keeps them: a paragraph with an image draws again on
  * every keystroke in it, and must not load the image again.
  *
  * The default loads absolute `http`, `https`, `file` and `jar` URLs in the background and gives no
  * image for anything else (a relative URL has no base here); an application with its own media
  * store passes its own `load`.
  */
final class FxImages(load: String => Option[Image] = FxImages.loadAbsolute, capacity: Int = 64):

  private val limit = capacity

  private val cache = new java.util.LinkedHashMap[String, Option[Image]](16, 0.75f, true):
    override def removeEldestEntry(eldest: java.util.Map.Entry[String, Option[Image]]): Boolean =
      size > limit

  /** The image at a URL, loading it the first time. */
  def apply(url: String): Option[Image] =
    if cache.containsKey(url) then cache.get(url)
    else
      val image = load(url)
      cache.put(url, image)
      image

object FxImages:

  private val schemes = Set("http", "https", "file", "jar")

  def loadAbsolute(url: String): Option[Image] =
    val scheme = url.takeWhile(_ != ':').toLowerCase(java.util.Locale.ROOT)
    Option.when(url.contains(':') && schemes(scheme))(new Image(url, true))

  /** No image for any URL: the alternative text stands instead. */
  val none: FxImages = new FxImages(_ => None)
