package ember.editor.browser

import ember.editor.core.*
import ember.editor.richtext.Flow

/** Which blocks a composition starts in.
  *
  * ==Why blocks and not leaves==
  *
  * Because §15.3 forbids the narrow reading in so many words: "ein blockuebergreifender Start darf
  * nicht als Ein-Leaf-Fall behandelt werden". An IME replacement reaches further than the run it
  * started in -- across marks, across atom boundaries, across blocks -- and a barrier drawn around
  * one leaf would let the projection rewrite the rest of the sentence underneath a composition in
  * progress.
  *
  * A block is also the smallest area that is cheap to name and always sufficient: the guard
  * protects a subtree, so protecting the block protects every leaf, mark and atom in it.
  *
  * ==Why this is a function and not part of the session==
  *
  * It is the one part of the composition protocol that is pure: a document and a selection go in, a
  * set of node ids comes out. Everything around it needs an engine.
  *
  * ==Stories==
  *
  * A block is a child of the top of the story the composition is in ([[Flow.storyOf]], C-WL16): in
  * the body a child of the root, in a note a block of the note, in a header under the head a block
  * of the header. Before stories it was always a child of the root, which under the head meant the
  * whole host, and for a note the whole body block around it.
  */
object CompositionRegion:

  def of(document: DocumentRead, selection: Option[Selection]): ProtectedRegion =
    selection match
      // No selection means no idea where the composition is. §15.3's escape hatch: "Reicht eine
      // lokale Schutzgrenze nicht, wird der ganze Editing-Host geschuetzt."
      case None => ProtectedRegion.WholeHost

      case Some(range: RangeSelection) =>
        val (from, to) = range.ordered(document)
        (blockOf(document, from.owner), blockOf(document, to.owner)) match
          case (Some(first), Some(last)) => ProtectedRegion.Blocks(span(document, first, last))
          case _                         => ProtectedRegion.WholeHost

      case Some(nodes: NodeSelection) =>
        val blocks = nodes.nodes.toVector.flatMap(blockOf(document, _)).distinct
        if blocks.isEmpty then ProtectedRegion.WholeHost
        else ProtectedRegion.Blocks(inDocumentOrder(document, blocks))

      // A selection kind this module does not know. §11 keeps the contract open, and guessing a
      // narrower area than the truth is the one mistake that costs data.
      case Some(_) => ProtectedRegion.WholeHost

  /** The child of its story's top that contains a node, or the node itself when it is one.
    *
    * `None` for the root and the head: a composition that claims a whole tree claims everything,
    * and saying so as [[ProtectedRegion.WholeHost]] is more honest than protecting "the root's
    * block". A story's top that is not one of those is a unit of the story around it, and its block
    * is the one there that holds it.
    */
  def blockOf(document: DocumentRead, node: NodeId): Option[NodeId] =
    if document.parentOf(node).isEmpty then None
    else
      val story = Flow.storyOf(document, node)
      (node +: document.ancestorsOf(node)).find(document.parentOf(_).contains(story))

  /** Every block from the first to the last, inclusive, when both are blocks of one story; the two
    * blocks otherwise. Two blocks of different stories are one inside the other, or in two places
    * that a composition does not span.
    */
  private def span(document: DocumentRead, first: NodeId, last: NodeId): Vector[NodeId] =
    document.parentOf(first) match
      case Some(top) if document.parentOf(last).contains(top) =>
        val blocks       = document.childrenOf(top)
        val (start, end) = (blocks.indexOf(first), blocks.indexOf(last))
        blocks.slice(math.min(start, end), math.max(start, end) + 1)
      case _ => Vector(first, last).distinct

  private def inDocumentOrder(document: DocumentRead, nodes: Vector[NodeId]): Vector[NodeId] =
    nodes.sortWith { (left, right) =>
      document.comparePoints(Point.childrenBefore(left, 0), Point.childrenBefore(right, 0)) < 0
    }
