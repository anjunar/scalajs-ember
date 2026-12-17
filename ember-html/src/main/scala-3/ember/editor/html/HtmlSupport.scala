package ember.editor.html

import ember.editor.core.*

/** Registry der semantischen Beschreibungen.
  *
  * Wie [[Schema]] heterogen und ohne oeffentliches `Any`: der Typzeuge ist der Deskriptor des
  * jeweiligen Eintrags.
  */
final class HtmlSupport private (
    val entries: Vector[HtmlSemantics[?]],
    private val refinements: Vector[HtmlRefinement]
):

  private def this(entries: Vector[HtmlSemantics[?]]) = this(entries, Vector.empty)

  /** Die Gestalt eines Knotens, oder `None`, wenn keine Beschreibung registriert ist. */
  def shapeOf(node: EditorNode, profile: RenderProfile): Option[HtmlShape] =
    entries.iterator.map(describe(_, node, profile)).collectFirst { case Some(shape) => shape }

  /** The shape of a node in its document ([[HtmlSemantics.shapeIn]]), or `None` without a
    * description.
    */
  def shapeIn(
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Option[HtmlShape] =
    entries.iterator
      .map(describeIn(_, node, document, profile))
      .collectFirst { case Some(shape) => shape }
      .map(refine(node, document, profile, _))

  /** `shape`, a description's shape of `node`, with this support's refinements applied in order
    * (C-WL18): what [[shapeIn]] gives, for a view that asked one description itself, as the
    * editor's views do (D-WL200).
    */
  def refine(
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile,
      shape: HtmlShape
  ): HtmlShape =
    refinements.foldLeft(shape)((shaped, refinement) =>
      refinement.refine(node, document, profile, shaped)
    )

  def knows(node: EditorNode): Boolean = shapeOf(node, RenderProfile.Content).isDefined

  def ++(other: HtmlSupport): HtmlSupport =
    new HtmlSupport(entries ++ other.entries, refinements ++ other.refinements)

  /** This support with a refinement after its own (docs/WORD-LEVEL-PLAN.md, C-WL18). */
  def refinedBy(refinement: HtmlRefinement): HtmlSupport =
    new HtmlSupport(entries, refinements :+ refinement)

  private def describe[N <: EditorNode](
      semantics: HtmlSemantics[N],
      node: EditorNode,
      profile: RenderProfile
  ): Option[HtmlShape] =
    semantics.nodeType.project(node).map(semantics.shapeOf(_, profile))

  private def describeIn[N <: EditorNode](
      semantics: HtmlSemantics[N],
      node: EditorNode,
      document: DocumentRead,
      profile: RenderProfile
  ): Option[HtmlShape] =
    semantics.nodeType.project(node).map(semantics.shapeIn(_, document, profile))

object HtmlSupport:

  val empty: HtmlSupport = new HtmlSupport(Vector.empty)

  def of(entries: HtmlSemantics[?]*): HtmlSupport = new HtmlSupport(entries.toVector)
