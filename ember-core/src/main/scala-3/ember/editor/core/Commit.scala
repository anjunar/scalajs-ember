package ember.editor.core

/** Eine veroeffentlichte Aenderung.
  *
  * ==Was ein Commit nicht bedeutet==
  *
  * '''Nicht''', dass irgendetwas gerendert wurde. §5 trennt beides ausdruecklich: der Kern
  * veroeffentlicht genau einen unveraenderlichen Stand, die Projektion meldet ihren Abschluss
  * getrennt. Ein Commit-Konsument darf [[current]] lesen, aber nicht daraus schliessen, dass eine
  * View schon fertig ist -- dafuer gibt es ab P09 den eigenen `afterProjection`-Vertrag.
  */
final case class Commit(
    previous: EditorState,
    current: EditorState,
    changes: ChangeSet,
    mapping: PositionMapping,
    meta: TransactionMeta
):

  /** Nichts hat sich geaendert. Erzeugt keine Benachrichtigung und keine History-Stufe (§10). */
  def isNoOp: Boolean = current.revision == previous.revision

  def documentChanged: Boolean = current.documentRevision != previous.documentRevision

  def selectionChanged: Boolean = current.selection != previous.selection

  /** Die Abbildung mit ihren beiden Staenden, wie [[Bookmark.resolve]] sie erwartet. */
  def revisionMapping: RevisionMapping =
    RevisionMapping(previous.revision, current.revision, mapping)

  /** The nodes whose derived data this commit changed, over every [[DerivedIndex]] of the session
    * (docs/WORD-LEVEL-PLAN.md, C-WL5).
    *
    * Apart from [[changes]]: a node named here may be unchanged itself, as a list item whose label
    * moved because an item before it went. A view treats it like a changed node. Empty when the
    * session has no index, and for an index whose value is the same object as before.
    */
  lazy val invalidated: Set[NodeId] =
    current.fields.fields.iterator.flatMap {
      case index: DerivedIndex[?] => invalidatedBy(index)
      case _                      => Set.empty[NodeId]
    }.toSet

  /** The nodes whose derived data in `index` this commit changed. */
  def invalidatedBy[A](index: DerivedIndex[A]): Set[NodeId] =
    (previous.fields.get(index), current.fields.get(index)) match
      case (Some(before), Some(after)) if !same(before, after) =>
        index.invalidated(before, after)
      case _ => Set.empty

  /** The same object, or an equal value: an index that did not change is mostly the very object of
    * the commit before, and comparing that costs nothing.
    */
  private def same(before: Any, after: Any): Boolean = (before, after) match
    case (left: AnyRef, right: AnyRef) => (left eq right) || left == right
    case _                             => before == after
