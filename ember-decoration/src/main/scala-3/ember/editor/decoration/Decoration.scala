package ember.editor.decoration

import ember.editor.core.*

/** Something drawn over or beside the text that is not part of the document
  * (docs/WORD-LEVEL-PLAN.md, 5.8).
  *
  * It is derived from the document or from session state, and it goes when its source says so. A
  * decoration is never written into the document, its history or its JSON.
  */
enum Decoration:

  /** A range of text, painted over the text that is already there: a background, a colour, an
    * underline, a strike. `from` comes before `to`, and both lie in one story; they may lie in
    * different runs.
    */
  case Inline(from: Point.Text, to: Point.Text, style: DecorationStyle)

  /** Something the application draws at a point, such as a marker or a button: `key` names it. */
  case Widget(at: Point, key: WidgetKey, side: Side)

  /** A whole node painted, such as a selected table cell. */
  case Block(node: NodeId, style: DecorationStyle)

  /** Something the application draws in the margin beside a node, such as a change bar. */
  case Margin(anchor: NodeId, key: WidgetKey)

object Decoration:

  /** An inline decoration over `[start, end)` of one run. The ends do not grow: text typed right
    * before `start` or right after `end` stays outside.
    */
  def inline(run: NodeId, start: Int, end: Int, style: DecorationStyle): Decoration.Inline =
    Decoration.Inline(startPoint(run, start), endPoint(run, end), style)

  /** An inline decoration from a point in one run to a point in another. */
  def inline(
      fromRun: NodeId,
      fromOffset: Int,
      toRun: NodeId,
      toOffset: Int,
      style: DecorationStyle
  ): Decoration.Inline =
    Decoration.Inline(startPoint(fromRun, fromOffset), endPoint(toRun, toOffset), style)

  /** The start of a decorated range: text inserted exactly here goes before it. */
  def startPoint(run: NodeId, offset: Int): Point.Text = new Point.Text(run, offset, Affinity.After)

  /** The end of a decorated range: text inserted exactly here goes after it. */
  def endPoint(run: NodeId, offset: Int): Point.Text = new Point.Text(run, offset, Affinity.Before)

/** Names what a [[Decoration.Widget]] or a [[Decoration.Margin]] shows. The painter asks the
  * application for the node to draw; the layer only carries the key.
  */
final case class WidgetKey(value: String)

/** On which side of its point a widget stands. */
enum Side:
  case Before, After
