package ember.editor.core

import scala.collection.immutable.TreeMap

/** The block formatting of a node, of a style, or of one level of the formatting hierarchy: at most
  * one [[FormatProperty]] per [[PropertyId]], in the order of the ids, compared by value
  * (docs/WORD-LEVEL-PLAN.md, 5.3.2 and D-WL1). The twin of [[MarkSet]], with the same operators.
  *
  * A property that is absent is inherited from the levels below. One that is present is direct
  * formatting and overrides them, also when its value is what a default would be.
  */
final class FormatSet private (private val byId: TreeMap[PropertyId, FormatProperty]):

  /** The properties in the order of their ids. */
  def properties: Vector[FormatProperty] = byId.valuesIterator.toVector

  /** The ids of the properties, in order. */
  def ids: Vector[PropertyId] = byId.keysIterator.toVector

  def isEmpty: Boolean  = byId.isEmpty
  def nonEmpty: Boolean = byId.nonEmpty
  def size: Int         = byId.size

  /** Whether a value of this kind is present. */
  def contains(id: PropertyId): Boolean = byId.contains(id)

  /** The value of this kind, untyped. */
  def get(id: PropertyId): Option[FormatProperty] = byId.get(id)

  /** The value of this kind, typed by its key. `None` also when a value under the key's id is not
    * of the key's type.
    */
  def get[P <: FormatProperty](key: PropertyKey[P]): Option[P] =
    byId.get(key.propertyId).flatMap(key.project)

  /** Adds the property, or replaces the value of its kind. */
  def +(property: FormatProperty): FormatSet =
    new FormatSet(byId.updated(property.propertyId, property))

  /** Removes the value of this kind, if there is one; otherwise this very set. */
  def -(id: PropertyId): FormatSet =
    if byId.contains(id) then new FormatSet(byId.removed(id)) else this

  /** `later` laid over this set as the next level of the hierarchy: property by property the later
    * value stands, in the way [[FormatProperty.over]] of that value says.
    */
  def overlaid(later: FormatSet): FormatSet =
    if later.isEmpty then this
    else if isEmpty then later
    else
      new FormatSet(later.byId.foldLeft(byId) { case (all, (id, property)) =>
        all.updated(id, all.get(id).fold(property)(property.over))
      })

  override def equals(other: Any): Boolean = other match
    case that: FormatSet => byId == that.byId
    case _               => false

  override def hashCode(): Int = byId.hashCode()

  override def toString: String =
    if isEmpty then "FormatSet()" else byId.valuesIterator.mkString("FormatSet(", ", ", ")")

object FormatSet:

  /** The set without properties: everything inherited. */
  val empty: FormatSet = new FormatSet(TreeMap.empty(using Ordering[PropertyId]))

  /** A set of these properties; of two of one kind the later stands. */
  def of(properties: FormatProperty*): FormatSet = from(properties)

  /** A set of these properties; of two of one kind the later stands. */
  def from(properties: IterableOnce[FormatProperty]): FormatSet =
    properties.iterator.foldLeft(empty)(_ + _)
