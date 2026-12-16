package ember.editor.format

import ember.editor.core.*
import ember.editor.richtext.*

/** The Word profile's formatting as an extension (docs/WORD-LEVEL-PLAN.md, 5.3).
  *
  * It contributes the head ([[HeadNode]]), the style sheet and its styles, the numbering sheet and
  * its definitions, the marks and block properties of this module, the style index [[StyleUsage]],
  * the neighbour index [[BlockNeighbours]], the format painter and the commands of
  * [[FormatCommands]]. Every later part of the head (numbering, notes, headers) depends on it, so
  * that one extension contributes the head (D-WL30).
  *
  * The rich-text profile beside it takes the styles' say through two seams:
  * {{{
  * val resolver = FormatMarkResolver()
  * Vector(RichText(generator, UnicodeTextBoundaries, resolver, FollowingStyle), FormatExtension(generator))
  * }}}
  * [[FormatExtension.richText]] builds that pair.
  */
final class FormatExtension private (generator: NodeIdGenerator) extends Extension:

  val id: ExtensionId = FormatExtension.id

  override val dependsOn: Vector[ExtensionId] = Vector(ExtensionId("ember.rich-text"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(
        HeadNode,
        StyleSheetNode,
        StyleNode,
        NumberingSheetNode,
        NumberingDefinitionNode,
        MetadataNode
      ),
      fields = Vector(StyleUsage, BlockNeighbours, FormatPainter),
      commands = FormatCommands.registrations(generator),
      marks = FormatMarks.descriptors,
      properties = BlockProperties.descriptors
    )

object FormatExtension:

  val id: ExtensionId = ExtensionId("ember.format")

  def apply(generator: NodeIdGenerator): FormatExtension = new FormatExtension(generator)

  /** The rich-text profile with the styles' say in toggles and Enter, and this extension. */
  def richText(
      generator: NodeIdGenerator,
      boundaries: TextBoundaryService = UnicodeTextBoundaries,
      resolver: FormatMarkResolver = FormatMarkResolver()
  ): Vector[Extension] =
    Vector(RichText(generator, boundaries, resolver, FollowingStyle), FormatExtension(generator))

  /** An editable empty document with a head that holds the style sheet: the default template
    * (D-WL29) unless another is given.
    */
  def emptyDocument(
      schema: Schema,
      generator: NodeIdGenerator,
      styles: Vector[EditorNode] = DefaultTemplate.nodes
  ): Either[Vector[Violation], Document] =
    val rootId      = generator.next(_ => false)
    val paragraphId = generator.next(_ == rootId)
    val textId      = generator.next(id => id == rootId || id == paragraphId)
    val headId      = generator.next(id => id == rootId || id == paragraphId || id == textId)
    val parts       = styles.collect { case part: HeadPartNode => part.id }
    Document.build(
      schema,
      rootId,
      Vector(
        RootNode(rootId, Vector(paragraphId)),
        ParagraphNode(paragraphId, Vector(textId)),
        TextNode(textId, ""),
        HeadNode(headId, parts)
      ) ++ styles,
      Some(headId)
    )
