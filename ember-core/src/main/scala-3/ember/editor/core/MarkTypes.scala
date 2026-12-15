package ember.editor.core

/** The mark descriptors a schema knows, and the rules that follow from them
  * (docs/WORD-LEVEL-PLAN.md, 5.3.1).
  *
  * Every question has an answer also for a mark without a descriptor: the 2.x behaviour, a format
  * mark that is inclusive, excludes nothing and is overridden by a later level.
  */
final class MarkTypes private (val types: Vector[MarkType[?]]):

  private val byId: Map[MarkId, MarkType[?]] = types.map(t => t.markId -> t).toMap

  /** The descriptor of this kind of mark. An "off" has none of its own. */
  def get(id: MarkId): Option[MarkType[?]] = byId.get(id)

  /** Whether this kind of mark has a descriptor. */
  def knows(id: MarkId): Boolean = byId.contains(id)

  /** The kind of mark; [[MarkKind.Format]] without a descriptor and for an "off". */
  def kindOf(id: MarkId): MarkKind = byId.get(id).fold(MarkKind.Format)(_.kind)

  /** Whether typing at the end of a marked stretch continues the mark; `true` without a descriptor.
    */
  def isInclusive(id: MarkId): Boolean = byId.get(id).forall(_.inclusive)

  /** How the levels of this mark become one; [[MarkResolution.Override]] without a descriptor. */
  def resolution(id: MarkId): MarkResolution =
    byId.get(id).fold(MarkResolution.Override)(_.resolution)

  /** Whether this kind of mark carries a value; `false` without a descriptor. */
  def isValued(id: MarkId): Boolean = byId.get(id).exists(_.valued)

  /** Whether a run cannot carry both. Symmetric: either descriptor may say so. An "off" conflicts
    * with its target and nothing else, and an annotation is displaced only where its own descriptor
    * says so.
    */
  def conflict(left: MarkId, right: MarkId): Boolean =
    if left == right then false
    else
      (MarkOff.targetOf(left), MarkOff.targetOf(right)) match
        case (Some(target), _) => target == right
        case (_, Some(target)) => target == left
        case _                 =>
          byId.get(left).exists(_.excludes(right, kindOf(right))) ||
          byId.get(right).exists(_.excludes(left, kindOf(left)))

  /** `mark` put into `marks`: it replaces the value of its own kind and displaces every mark it
    * conflicts with, its "off" (or, for an "off", its target) among them. Neither side wins by
    * having been there first.
    */
  def put(marks: MarkSet, mark: TextMark): MarkSet =
    val kept = marks.markIds.foldLeft(marks) { (set, id) =>
      if conflict(mark.markId, id) then set - id else set
    }
    kept + mark

  /** These descriptors with those of `fallback` for the marks these do not describe. */
  def orElse(fallback: MarkTypes): MarkTypes =
    if fallback.types.isEmpty then this
    else if types.isEmpty then fallback
    else new MarkTypes(types ++ fallback.types.filterNot(t => byId.contains(t.markId)))

  override def toString: String = types.map(_.markId.value).mkString("MarkTypes(", ", ", ")")

object MarkTypes:

  /** No descriptors: every mark behaves as in 2.x. */
  val empty: MarkTypes = new MarkTypes(Vector.empty)

  /** The registry of these descriptors, or the ids that more than one describes. */
  def of(types: MarkType[?]*): Either[Vector[SchemaError], MarkTypes] =
    val duplicates = types
      .groupBy(_.markId)
      .collect { case (id, entries) if entries.sizeIs > 1 => SchemaError.DuplicateMarkId(id) }
      .toVector
      .sortBy(_.markId.value)
    if duplicates.nonEmpty then Left(duplicates) else Right(new MarkTypes(types.toVector))

  /** As [[of]], but throws on a duplicate. For registries fixed in code. */
  def unsafe(types: MarkType[?]*): MarkTypes =
    of(types*) match
      case Right(registry) => registry
      case Left(errors)    =>
        throw EditorContractViolation(
          errors.map(_.render).mkString("Invalid mark types:\n", "\n", "")
        )
