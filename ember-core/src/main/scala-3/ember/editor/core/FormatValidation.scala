package ember.editor.core

/** What the core checks about the marks and the block formatting of a node, beside what its
  * descriptor checks (docs/WORD-LEVEL-PLAN.md, C-WL2 and C-WL3).
  *
  * Two rules for marks, and whatever the property descriptors of the schema say. Both the full
  * validation of [[Document.build]] and the check of the changed nodes before a commit run it, so
  * that a document cannot reach by editing what it could not be built with.
  *
  * Neither marks nor properties need a descriptor: a mark or a property the schema does not
  * describe is not judged.
  */
private[core] object FormatValidation:

  def check(node: EditorNode, document: DocumentRead): Vector[Violation] =
    val marks = node match
      case marked: MarkedNode if marked.marks.nonEmpty => checkMarks(marked, document)
      case _                                           => Vector.empty
    val format = node match
      case formatted: FormattedNode if formatted.format.nonEmpty =>
        document.schema.propertyTypes.validate(formatted, document)
      case _ => Vector.empty
    marks ++ format

  private def checkMarks(node: MarkedNode, document: DocumentRead): Vector[Violation] =
    node.marks.marks.collect { case MarkOff(target) => target }.flatMap { target =>
      if node.marks.contains(target) then
        Vector(Violation.MarkWithItsOff(node.id, target, document.pathTo(node.id)))
      else if document.schema.markTypes.isValued(target) then
        Vector(Violation.OffOfValuedMark(node.id, target, document.pathTo(node.id)))
      else Vector.empty
    }
