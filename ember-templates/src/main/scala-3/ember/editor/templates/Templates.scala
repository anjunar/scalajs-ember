package ember.editor.templates

import ember.editor.core.*
import ember.editor.format.*

/** A document with the styles of a template (D-WL258), and the nodes in which it differs from the
  * document it was made from: the style sheet, the styles it replaced or added, and the numbering
  * definitions it added with their sheet.
  */
final case class StylesApplied(document: Document, changed: Set[NodeId])

/** What the gallery does with templates (docs/WORD-LEVEL-PLAN.md, 5.13; WL10). */
object Templates:

  private def sheetOf(document: DocumentRead): Option[(StyleSheetNode, Vector[StyleNode])] =
    StyleSheet.nodeOf(document).map { sheet =>
      sheet -> sheet.children.flatMap(document.node).collect { case style: StyleNode => style }
    }

  /** `document` with the styles of `template`, as Word updates a document's styles from its
    * template (D-WL258): the template's document defaults; each of its styles in place of the
    * document's of the same id, or added after the document's own; the document's other styles
    * kept; and the numbering definitions the template's styles name that the document lacks. A
    * definition the document has already stays the document's, so that its lists keep their
    * numbers. Nothing of the body changes.
    */
  def applyStyles(
      document: Document,
      template: DocumentRead
  ): Either[TemplateError, StylesApplied] =
    (sheetOf(template), document.headId) match
      case (None, _) | (_, None)                               => Left(TemplateError.NoHead)
      case (Some((templateSheet, templateStyles)), Some(head)) =>
        val current = sheetOf(document)
        val own     = current.fold(Vector.empty[NodeId])(_._1.children)
        val added   = templateStyles.map(_.id).filterNot(own.contains)
        val sheet   = StyleSheetNode(StyleSheetNode.fixedId, own ++ added, templateSheet.defaults)
        // Every style the template has, under the id its style id gives it, as ModifyStyle does.
        val styles = templateStyles.map(style => style.copy(id = StyleNode.nodeIdOf(style.styleId)))
        val changedStyles = styles.filterNot(style => document.node(style.id).contains(style))
        val named         = (templateSheet.headNodes ++ styles.flatMap(_.headNodes)).toVector
          .filter(id => NumberingDefinitionNode.definitionIdOf(id).isDefined)
          .filterNot(document.contains)
          .distinct
        val definitions = named.flatMap(template.node).collect {
          case definition: NumberingDefinitionNode => definition
        }
        val numbering = Option.when(definitions.nonEmpty) {
          val known = NumberingCatalog.nodeOf(document)
          NumberingSheetNode(
            NumberingSheetNode.fixedId,
            known.fold(Vector.empty[NodeId])(_.children) ++ definitions.map(_.id)
          )
        }
        val headNode = document.node(head).collect { case node: HeadNode => node }
        val newParts = Vector(
          Option.when(current.isEmpty)(sheet.id),
          numbering.filter(_ => NumberingCatalog.nodeOf(document).isEmpty).map(_.id)
        ).flatten
        val headWith = headNode
          .filter(_ => newParts.nonEmpty)
          .map(node => node.copy(children = node.children ++ newParts))
        val replaced: Vector[EditorNode] =
          Vector(sheet) ++ changedStyles ++ numbering ++ definitions ++ headWith
        val byId  = replaced.map(node => node.id -> node).toMap
        val nodes = document.nodes.toVector.map(node => byId.getOrElse(node.id, node)) ++
          replaced.filterNot(node => document.contains(node.id))
        Document
          .build(document.schema, document.rootId, nodes, document.headId)
          .left
          .map(violations => TemplateError.Invalid(violations.map(_.render)))
          .map(built => StylesApplied(built, replaced.map(_.id).toSet))

  /** Whether `document` has the styles of `template` as [[applyStyles]] gives them: its defaults,
    * and each of its styles as it is.
    */
  def hasStylesOf(document: DocumentRead, template: DocumentRead): Boolean =
    (sheetOf(document), sheetOf(template)) match
      case (Some((sheet, _)), Some((templateSheet, templateStyles))) =>
        sheet.defaults == templateSheet.defaults && templateStyles.forall(style =>
          document
            .node(StyleNode.nodeIdOf(style.styleId))
            .contains(
              style.copy(id = StyleNode.nodeIdOf(style.styleId))
            )
        )
      case _ => false
