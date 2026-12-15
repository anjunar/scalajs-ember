package ember.editor.core

/** The property descriptors a schema knows (docs/WORD-LEVEL-PLAN.md, 5.3.2). */
final class PropertyTypes private (val types: Vector[PropertyType[?]]):

  private val byId: Map[PropertyId, PropertyType[?]] = types.map(t => t.propertyId -> t).toMap

  /** The descriptor of this kind of property. */
  def get(id: PropertyId): Option[PropertyType[?]] = byId.get(id)

  /** Whether this kind of property has a descriptor. */
  def knows(id: PropertyId): Boolean = byId.contains(id)

  /** What the descriptors say about the formatting of this node. A property without a descriptor is
    * not judged.
    */
  def validate(node: FormattedNode, document: DocumentRead): Vector[Violation] =
    node.format.properties.flatMap(property =>
      byId.get(property.propertyId).toVector.flatMap(validateWith(_, property, node, document))
    )

  private def validateWith[P <: FormatProperty](
      descriptor: PropertyType[P],
      property: FormatProperty,
      node: FormattedNode,
      document: DocumentRead
  ): Vector[Violation] =
    descriptor.project(property).fold(Vector.empty)(descriptor.validate(_, node, document))

  override def toString: String =
    types.map(_.propertyId.value).mkString("PropertyTypes(", ", ", ")")

object PropertyTypes:

  /** No descriptors: no property is judged. */
  val empty: PropertyTypes = new PropertyTypes(Vector.empty)

  /** The registry of these descriptors, or the ids that more than one describes. */
  def of(types: PropertyType[?]*): Either[Vector[SchemaError], PropertyTypes] =
    val duplicates = types
      .groupBy(_.propertyId)
      .collect { case (id, entries) if entries.sizeIs > 1 => SchemaError.DuplicatePropertyId(id) }
      .toVector
      .sortBy(_.propertyId.value)
    if duplicates.nonEmpty then Left(duplicates) else Right(new PropertyTypes(types.toVector))
