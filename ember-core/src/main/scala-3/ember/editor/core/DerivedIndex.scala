package ember.editor.core

/** Data computed from the document: list labels, heading and note numbers, which blocks use a style
  * (docs/WORD-LEVEL-PLAN.md, 5.3.5 and C-WL5).
  *
  * ==Never stored as truth==
  *
  * Such data is a function of the document (D-WL11). [[compute]] is that function, and outside a
  * session it is the only way to get the index. In a session the index is a [[StateField]]:
  * register it through `ExtensionContributions.fields` or `SessionConfig.fields`, and each commit
  * that changes the document brings it up to date through [[update]]. The session starts it with
  * [[compute]] of its first document ([[StateField.initialFor]]); [[initial]] is the index of a
  * document that has nothing for it, and is used only where there is no document.
  *
  * ==Why it has a channel of its own==
  *
  * A change set lists the nodes a commit changed, and a view redraws those. Derived data changes
  * elsewhere: renumbering one list item changes the labels of every item after it, and a style
  * change touches one style node and changes how hundreds of blocks look. [[invalidated]] names the
  * nodes whose derived data differs between two values of the index, and [[Commit.invalidated]]
  * collects them over every index of the session, for the projection and the composer to treat like
  * changed nodes.
  *
  * ==Incremental and from scratch==
  *
  * [[update]] computes from scratch unless an index overrides it. An index that does is held equal
  * to [[compute]] by a property test over random edits: two descriptions of one value drift the
  * moment nobody compares them.
  *
  * @tparam A
  *   the index; immutable, as every state value is
  */
trait DerivedIndex[A] extends StateField[A]:

  /** The index of a document, from scratch. */
  def compute(document: DocumentRead): A

  /** The index after a change, from the index before it.
    *
    * Called with the document after the change and the change set that led there; computes from
    * scratch by default.
    */
  def update(previous: A, document: DocumentRead, changes: ChangeSet): A = compute(document)

  /** The nodes whose derived data differs between `before` and `after`.
    *
    * A node may be named that no longer exists, when the change removed it; a reader skips what it
    * cannot find.
    */
  def invalidated(before: A, after: A): Set[NodeId]

  /** Starts as the index of the session's first document. */
  final override def initialFor(document: DocumentRead): A = compute(document)

  /** A derived value is kept across a change and brought up to date by [[reduce]]. */
  final override def onDocumentChange: DocumentChangePolicy = DocumentChangePolicy.Keep

  /** Brings the index up to date with a candidate that changed the document; one that replaced it
    * outright, as a restore of history may, is computed from scratch.
    */
  final override def reduce(current: A, candidate: CommitCandidate): Either[EditorError, A] =
    if !candidate.documentChanged then Right(current)
    else if candidate.changes.documentReplaced then Right(compute(candidate.document))
    else Right(update(current, candidate.document, candidate.changes))
