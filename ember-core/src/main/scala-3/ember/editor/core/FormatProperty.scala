package ember.editor.core

import scala.reflect.TypeTest

/** One value of block formatting: an alignment, an indent, the tab stops of a level
  * (docs/WORD-LEVEL-PLAN.md, 5.3.2 and D-WL1).
  *
  * The twin of [[TextMark]]. The core knows no property; the vocabularies come from the modules
  * that need them, and a [[FormatSet]] holds at most one value per [[propertyId]].
  *
  * Implementations are immutable case classes. Their value equality is the equality of formats: two
  * nodes with equal sets look the same.
  */
trait FormatProperty:

  /** The kind of property. At most one value of a kind stands in a [[FormatSet]]. */
  def propertyId: PropertyId

  /** This value where an earlier level of the formatting hierarchy gave `earlier`.
    *
    * Nearly every property stands alone: the later level replaces the earlier one, which is what
    * this default says. A property that adds up along the hierarchy, as tab stops do, says here how
    * (spike S-WL5, F-WL5-2). `earlier` always has the same [[propertyId]].
    */
  def over(earlier: FormatProperty): FormatProperty = this

/** The typed way to one kind of property in a [[FormatSet]]: its id and its type witness. */
trait PropertyKey[P <: FormatProperty]:

  /** The kind of property this key reads. */
  def propertyId: PropertyId

  /** The type witness, as [[NodeType.project]] is for nodes: `Some` exactly for a value of `P`. */
  def project(property: FormatProperty): Option[P]

object PropertyKey:

  /** A key for the properties of type `P` under this id. */
  def of[P <: FormatProperty](id: PropertyId)(using
      test: TypeTest[FormatProperty, P]
  ): PropertyKey[P] =
    new PropertyKey[P]:
      val propertyId: PropertyId                       = id
      def project(property: FormatProperty): Option[P] = property match
        case test(value) => Some(value)
        case _           => None

/** The descriptor of a kind of property, contributed through [[ExtensionContributions.properties]].
  *
  * It is a key and says what the core may check: whether a value is valid on a node. A property
  * without a descriptor is still legal, as a mark without one is: the core does not require
  * descriptors, so that a document can carry what one profile knows and another does not.
  */
trait PropertyType[P <: FormatProperty] extends PropertyKey[P]:

  /** What is wrong with this value on this node, in this document. Empty when nothing is: the
    * default. Called for every changed node that carries the property, like [[NodeType.validate]].
    */
  def validate(property: P, node: FormattedNode, document: DocumentRead): Vector[Violation] =
    Vector.empty
