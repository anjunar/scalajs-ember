package ember.editor.fx

import ember.editor.core.*

/** The view of the document root: its blocks one under the other, inside the theme's padding.
  *
  * Registered by [[FxCoreViews.support]]. A page layout later registers another root view ahead of
  * it -- the first registered view of a node type wins (see [[FxBlocks]]).
  */
object FxRootView extends FxNodeView[RootNode]:

  val nodeType: NodeType[RootNode] = RootNode

  def create(node: RootNode, context: FxViewContext): FxView =
    new FxBlocks(node.id, context.theme.blockSpacing, context.theme.padding)

  def accepts(view: FxView, node: RootNode): Boolean = view.isInstanceOf[FxBlocks]

  def update(view: FxView, node: RootNode, context: FxViewContext): Unit = ()

/** The views `ember-fx` brings itself: the document root. Text runs need none: a [[FxTextBlock]]
  * draws them.
  */
object FxCoreViews:

  val support: FxViewSupport = FxViewSupport(blocks = Seq(FxRootView))
