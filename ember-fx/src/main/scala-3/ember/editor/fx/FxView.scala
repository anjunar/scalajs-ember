package ember.editor.fx

import ember.editor.core.NodeId
import javafx.collections.ObservableList
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.layout.{Background, BackgroundFill, Border, Pane, VBox}
import javafx.scene.paint.Color

/** A document node's view on JavaFX: the node it puts into its parent's place.
  *
  * Three kinds exist. A [[FxTextBlock]] shows a block of inline content -- a paragraph, a heading,
  * a code block -- as one `TextFlow` and owns every run, link and inline atom in it; they have no
  * view of their own. A [[FxContainerView]] holds the views of its element's children, which are
  * blocks: the document, a quote, a list, a table. Anything else is a leaf: a thematic break.
  */
trait FxView:

  /** The node this view shows. */
  def nodeId: NodeId

  /** The JavaFX node it puts into its parent's place. */
  def node: Node

/** A view whose element's children are views of their own, placed in [[children]].
  *
  * The projection keeps [[children]] in document order: nothing else may add to it. A container
  * that shows something besides its children (a list item's marker) keeps it in another pane.
  */
trait FxContainerView extends FxView:

  private var placedViews = Vector.empty[FxView]

  /** The child views in document order, as last placed. */
  def placed: Vector[FxView] = placedViews

  private[fx] def place(views: Vector[FxView]): Unit =
    placedViews = views
    childrenPlaced(views)

  /** Where the child views' nodes go, in document order. */
  def children: ObservableList[Node]

  /** Called after the children were placed or reordered, with their views in order: a list numbers
    * its items here, a table lines up its columns.
    */
  def childrenPlaced(views: Vector[FxView]): Unit = ()

  /** The views a point of the content is looked for among: by default the placed ones. A table
    * hands over its cells, which reach over rows when merged, and leaves out those an area covers.
    */
  def hitCandidates: Vector[FxView] = placed

/** A block container: its children one under the other in a `VBox`.
  *
  * The document's root view is one, and so are quotes, list items and table cells, each with its
  * own frame. It is replaceable as a whole: an application that wants the document laid out in
  * pages registers another root view (`FxNodeView` for `RootNode`) whose children go into pages;
  * nothing else depends on the root being a `VBox` (see the cull, [[FxViewportCull]]).
  */
class FxBlocks(val nodeId: NodeId, spacing: Double, padding: Insets = Insets.EMPTY)
    extends FxContainerView:

  /** The box the blocks stand in. */
  val box: VBox = new VBox(spacing)
  box.setFillWidth(true)
  box.setPadding(padding)

  def node: Node = box

  def children: ObservableList[Node] = box.getChildren

  /** Draws a background, a border and the inner spacing around the blocks. */
  def frame(background: Option[Color], border: Option[Border], inner: Insets): Unit =
    box.setBackground(background.map(c => new Background(new BackgroundFill(c, null, null))).orNull)
    box.setBorder(border.orNull)
    box.setPadding(inner)

/** A leaf view: one JavaFX node with no document children, a thematic break for instance. */
class FxLeafView(val nodeId: NodeId, val node: Node) extends FxView

/** A view whose node is a `Pane` that lays its children out itself, for containers that are not a
  * column of blocks (a table row: cells side by side).
  */
class FxPaneView(val nodeId: NodeId, val pane: Pane) extends FxContainerView:

  def node: Node = pane

  def children: ObservableList[Node] = pane.getChildren
