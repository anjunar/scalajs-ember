package ember.editor.docx

import scala.concurrent.ExecutionContext

/** The paragraphs of a document as text, read straight from the tree: what the spike's reader gave,
  * for the tests of the layers below the mapping.
  */
object TestText:

  def paragraphs(bytes: Array[Byte], limits: DocxLimits = DocxLimits.default)(using
      ExecutionContext
  ): Step[Vector[String]] =
    for
      pack <- OpcPackage.open(bytes, limits)
      main <- pack.mainDocument
      tree <- pack.readXml(main)
    yield tree.descendants.filter(_.name == Wml.w("p")).map(text).toVector

  private def text(paragraph: XElem): String =
    val out                        = new StringBuilder
    def walk(element: XElem): Unit =
      element.name match
        case XName(Wml.W, "t")                         => out.append(element.text)
        case XName(Wml.W, "tab")                       => out.append('\t')
        case XName(Wml.W, "br")                        => out.append('\n')
        case XName(Wml.W, "p") if element ne paragraph => ()
        case _                                         => element.elements.foreach(walk)
    walk(paragraph)
    out.toString
