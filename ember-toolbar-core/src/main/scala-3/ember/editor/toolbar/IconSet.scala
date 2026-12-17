package ember.editor.toolbar

/** Drawings by name (docs/RIBBON-PLAN.md, 5.7). An item names its icon; a set says what the name
  * looks like, the same on every platform. `EmberIcons` of `ember-icons` is the set that ships, and
  * an application may bring its own.
  */
trait IconSet:

  /** The drawing of `name`, if the set has it. */
  def shape(name: String): Option[IconShape]

  /** This set, and `other` for the names it does not have: an application's own icons over the ones
    * that ship.
    */
  def orElse(other: IconSet): IconSet =
    val first = this
    new IconSet:
      def shape(name: String): Option[IconShape] = first.shape(name).orElse(other.shape(name))

object IconSet:

  /** The set without a drawing: a browser falls back to an icon font's ligature, JavaFX to the
    * label.
    */
  val empty: IconSet = new IconSet:
    def shape(name: String): Option[IconShape] = None

/** One drawing: a single path in a square view box, as SVG writes both. It is filled with the
  * colour of the text.
  *
  * @param path
  *   the path data
  * @param minX
  *   the view box's left edge
  * @param minY
  *   the view box's top edge
  * @param size
  *   the view box's width and height
  */
final class IconShape(val path: String, val minX: Double, val minY: Double, val size: Double)
