package ember.editor.html

import ember.editor.core.*

import scala.collection.mutable

/** A document's body as HTML (§19.1, docs/WORD-LEVEL-PLAN.md 5.3.6): the shapes of its nodes in the
  * content profile, written as markup with each node's presentation inline as its `style`.
  *
  * Inline and not as classes with a style sheet: mail clients drop `<style>` and keep `style`, and
  * a mail body is what this output is for first (the owner's requirement of 2026-12-15). The root
  * is not written, only what it holds, so that the result can be pasted or placed in a page as it
  * is; the head is never written, its effect is in the presentation. An opaque element is written
  * as its own shape, without what it holds: a section break without its headers, a note's reference
  * without its text (docs/WORD-LEVEL-PLAN.md, D-WL170).
  */
object HtmlExport:

  /** The body's HTML, or `None` where a node has no shape in `support`. */
  def render(document: DocumentRead, support: HtmlSupport): Option[String] =
    fragments(document, support).map(_.map(HtmlFragment.render).mkString)

  /** The body as fragments, for a caller that writes them itself. */
  def fragments(document: DocumentRead, support: HtmlSupport): Option[Vector[HtmlFragment]] =
    val values                    = mutable.Map.empty[NodeId, HtmlFragment]
    var complete                  = true
    val body                      = Vector.newBuilder[EditorNode]
    def collect(id: NodeId): Unit = document.node(id).foreach { node =>
      body += node
      node match
        case _: OpaqueElementNode => ()
        case element: ElementNode => element.children.foreach(collect)
        case _                    => ()
    }
    document.childrenOf(document.rootId).foreach(collect)
    body.result().reverseIterator.foreach { node =>
      support.shapeIn(node, document, RenderProfile.Content) match
        case Some(HtmlShape.TextRun(_, value, attributes, marks, presentation)) =>
          val marked = marks.foldRight[HtmlFragment](HtmlFragment.Text(value))((tag, inner) =>
            HtmlFragment.Element(tag, children = Vector(inner))
          )
          // A run's look goes inline on a span of its own (C-WL9): mail clients and word
          // processors read `style` on the element and nothing else. So does its `lang`.
          val kept = attributes.filterNot(_.name.startsWith("data-ember-"))
          values(node.id) =
            if presentation.isEmpty && kept.isEmpty then marked
            else HtmlFragment.Element("span", kept, Vector(marked), presentation)
        case Some(HtmlShape.Element(_, attributes, _, _, _))
            if attributes.exists(_.name == "hidden") =>
          // An element its own shape hides is left out (a cell a merged area covers, 5.5): a
          // reader that does not know `hidden`, a mail client for one, would show it.
          ()
        case Some(HtmlShape.Element(tag, attributes, inner, _, presentation)) =>
          val content = document.childrenOf(node.id).flatMap(values.get)
          val wrapped = inner.foldRight(content)((tag, children) =>
            Vector(HtmlFragment.Element(tag, children = children))
          )
          values(node.id) = HtmlFragment.Element(
            tag,
            attributes.filterNot(_.name.startsWith("data-ember-")),
            wrapped,
            presentation
          )
        case None => complete = false
    }
    Option.when(complete)(document.childrenOf(document.rootId).flatMap(values.get))
