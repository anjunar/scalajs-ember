package ember.editor.fx

import ember.editor.core.Subscription

/** A node that shows a stand-in until what it shows has loaded, and then changes its size: an image
  * of a line that loads in the background (F-WL11-2). A view that measures blocks and keeps the
  * measures, as the page view does, listens for it to measure the block again.
  */
trait FxLoading:

  /** Whether what it shows is there. */
  def loaded: Boolean

  /** Calls `listener` once, when what it shows is there; never where it is already there or fails
    * to load.
    */
  def onLoaded(listener: () => Unit): Subscription

object FxLoading:

  /** The nodes in `node` and below that still wait for what they show. */
  def waitingIn(node: javafx.scene.Node): Vector[FxLoading] = node match
    case loading: FxLoading if !loading.loaded => Vector(loading)
    case parent: javafx.scene.Parent           =>
      val children = parent.getChildrenUnmodifiable
      val found    = Vector.newBuilder[FxLoading]
      var index    = 0
      while index < children.size do
        found ++= waitingIn(children.get(index))
        index += 1
      found.result()
    case _ => Vector.empty

  /** The listeners of one node that loads, each called once. */
  final class Listeners:
    private var waiting = Vector.empty[() => Unit]

    def add(listener: () => Unit): Subscription =
      waiting :+= listener
      Subscription(() => waiting = waiting.filterNot(_ eq listener))

    /** Calls every listener once and forgets them. */
    def fire(): Unit =
      val now = waiting
      waiting = Vector.empty
      now.foreach(listener => listener())
