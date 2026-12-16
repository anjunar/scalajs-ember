package ember.editor.decoration

import ember.editor.core.*

/** Where decorations come from (docs/WORD-LEVEL-PLAN.md, 5.8).
  *
  * A source is asked after every commit, with what it answered last carried onto the new state. A
  * synchronous source, such as the matches of a search or the cells of a table selection, computes
  * its set there. A source that answers later, such as a spell checker working block by block,
  * returns the carried set, patched with whatever it has learnt since, and calls
  * [[DecorationLayer.refresh]] when it has learnt more.
  */
trait DecorationSource:

  /** The decorations for `state`.
    *
    * @param previous
    *   what this source answered last, mapped onto `state`
    * @param commit
    *   the commit that led to `state`; `None` when the layer asks outside a commit: when the source
    *   is added, and when it asked to be asked again
    */
  def decorations(
      state: EditorState,
      previous: DecorationSet,
      commit: Option[Commit]
  ): DecorationSet

  /** The source was added to `layer`. A source that answers later keeps it, to call
    * [[DecorationLayer.refresh]].
    */
  def attached(layer: DecorationLayer): Unit = ()

  /** The source was taken off `layer`, or the layer was disposed. */
  def detached(layer: DecorationLayer): Unit = ()

/** A source whose decorations are set from outside: whoever holds it calls [[set]], and the layer
  * shows that set, mapped through the commits after it, until the next call.
  */
final class ManualDecorations extends DecorationSource:

  private var layer: Option[DecorationLayer] = None
  private var next: Option[DecorationSet]    = None

  /** Replaces the decorations. */
  def set(decorations: DecorationSet): Unit =
    next = Some(decorations)
    layer.foreach(_.refresh(this))

  /** Removes every decoration. */
  def clear(): Unit = set(DecorationSet.empty)

  def decorations(
      state: EditorState,
      previous: DecorationSet,
      commit: Option[Commit]
  ): DecorationSet =
    val result = next.getOrElse(previous)
    next = None
    result

  override def attached(layer: DecorationLayer): Unit = this.layer = Some(layer)

  override def detached(layer: DecorationLayer): Unit =
    if this.layer.contains(layer) then this.layer = None
