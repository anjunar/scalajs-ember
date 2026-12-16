package ember.editor.section

import ember.editor.core.*

/** The sections of one document, as [[SectionIndex]] keeps them: `document` is the document they
  * were read for, none for the index of no document.
  */
final case class SectionsValue(document: Option[DocumentRead], sections: Vector[Section])

/** The sections of a session's document, kept from one change to the next (WL5.6).
  *
  * A keystroke changes no marker, not the first section and not the root's children: then the
  * sections are those before the change, and [[Sections.of]] answers them for the new document
  * without reading every block of the body again, for the toolbar, the ruler and the page views
  * alike. Any other change reads them anew. The section extension installs it; no view reads it
  * directly, and it names no node as invalidated, as the views follow the markers themselves.
  */
object SectionIndex extends DerivedIndex[SectionsValue]:

  val name: String = "ember.section.sections"

  val initial: SectionsValue = SectionsValue(None, Vector.empty)

  def compute(document: DocumentRead): SectionsValue =
    SectionsValue(Some(document), Sections.of(document))

  override def update(
      previous: SectionsValue,
      document: DocumentRead,
      changes: ChangeSet
  ): SectionsValue =
    previous.document match
      case Some(before) if !reaches(before, document, changes) =>
        Sections.remember(document, previous.sections)
        SectionsValue(Some(document), previous.sections)
      case _ => compute(document)

  def invalidated(before: SectionsValue, after: SectionsValue): Set[NodeId] = Set.empty

  // Whether a change reaches the sections: the root's children, the root, the first section, or a
  // node that is a marker before or after it.
  private def reaches(before: DocumentRead, after: DocumentRead, changes: ChangeSet): Boolean =
    changes.childListChanged.contains(after.rootId) ||
      changes.changedNodes.exists { id =>
        id == after.rootId || id == FirstSectionNode.fixedId || marker(before, id) ||
        marker(after, id)
      }

  private def marker(document: DocumentRead, id: NodeId): Boolean =
    document.node(id).exists(_.isInstanceOf[SectionNode])
