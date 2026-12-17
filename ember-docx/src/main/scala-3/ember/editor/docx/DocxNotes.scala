package ember.editor.docx

import ember.editor.core.*
import ember.editor.note.{NoteKind, NoteNode}

import scala.collection.mutable

/** Footnotes and endnotes of WordprocessingML (docs/WORD-LEVEL-PLAN.md, appendix B, DX3 step 5;
  * D-WL188): a reference in the body's text is a [[NoteNode]] whose story is the note's blocks. The
  * notes parts keep what Ember does not map of them, the separators and the notes nothing refers
  * to, and the export writes Ember's notes after them, under ids after theirs.
  */
private[docx] object DocxNotes:

  /** The local names of a kind's elements: its note, its part's root, the reference in the text and
    * the mark that begins the note's own text.
    */
  def note(kind: NoteKind): String = kind match
    case NoteKind.Footnote => "footnote"
    case NoteKind.Endnote  => "endnote"

  def root(kind: NoteKind): String      = note(kind) + "s"
  def reference(kind: NoteKind): String = note(kind) + "Reference"
  def mark(kind: NoteKind): String      = note(kind) + "Ref"

  /** The kind a reference or a mark of a note is of. */
  def kindOf(local: String): Option[NoteKind] =
    NoteKind.values.find(kind => local == reference(kind) || local == mark(kind))

  /** The name of the character style a kind's reference has in Word. */
  def styleName(kind: NoteKind): String = note(kind) + " reference"

  /** Whether a reference's marks say how it looks: a style, a raise, or the properties the file
    * gave its run. The import gives a reference of a file that has none of them an empty run of its
    * own, so that the export tells it from a note made in Ember, which gets Word's style.
    */
  def formatted(marks: MarkSet): Boolean =
    marks.contains(ember.editor.format.CharacterStyle.markId) ||
      marks.contains(ember.editor.format.VerticalPosition.markId) ||
      marks.contains(DocxRunExtras.markId)

  def contentType(kind: NoteKind): String = kind match
    case NoteKind.Footnote => Wml.FootnotesType
    case NoteKind.Endnote  => Wml.EndnotesType

  def relationship(kind: NoteKind): String = kind match
    case NoteKind.Footnote => Wml.FootnotesRel
    case NoteKind.Endnote  => Wml.EndnotesRel

  /** Whether a note is one of the part's own: a separator, a continuation separator or notice. */
  def special(element: XElem): Boolean =
    element.attr(Wml.w("type")).exists(_ != "normal")

  /** The ids of a part's notes, as numbers where they are. */
  def idsOf(root: XElem): Vector[Int] =
    root.elements.flatMap(_.attr(Wml.w("id"))).flatMap(_.toIntOption)

  /** A new part of a kind with Word's two separators, as Word writes them in a new document. */
  def fresh(kind: NoteKind): XElem =
    def separator(id: Int, special: String, mark: String) =
      XElem(
        Wml.w(note(kind)),
        Vector(XAttr(Wml.w("type"), special), XAttr(Wml.w("id"), id.toString)),
        Vector(
          XElem(
            Wml.w("p"),
            children = Vector(
              XElem(
                Wml.w("pPr"),
                children = Vector(
                  XElem(
                    Wml.w("spacing"),
                    Vector(
                      XAttr(Wml.w("after"), "0"),
                      XAttr(Wml.w("line"), "240"),
                      XAttr(Wml.w("lineRule"), "auto")
                    )
                  )
                )
              ),
              XElem(Wml.w("r"), children = Vector(Field.element(mark)))
            )
          )
        )
      )
    XElem(
      Wml.w(root(kind)),
      children = Vector(
        separator(-1, "separator", "separator"),
        separator(0, "continuationSeparator", "continuationSeparator")
      ),
      declared = Vector("w" -> Wml.W, "r" -> Wml.R)
    )

  /** Where the export writes the notes of the body, and which id the reference to each names. */
  trait Sink:
    def reference(note: NoteNode): Option[String]

/** The notes of a document as the import reads them: each note at most once, the first reference
  * that names it, read with its part's own relationships. What is left is the part's shell.
  */
private[docx] final class NoteReader(parts: Map[NoteKind, (XElem, ReadContext)]):

  private val byId: Map[(NoteKind, String), XElem] =
    parts.toVector.flatMap { case (kind, (root, _)) =>
      root.elements
        .filter(element =>
          element.name == Wml.w(DocxNotes.note(kind)) && !DocxNotes.special(element)
        )
        .flatMap(element => element.attr(Wml.w("id")).map(id => (kind, id) -> element))
    }.toMap

  private val taken = mutable.LinkedHashSet.empty[(NoteKind, String)]

  /** The blocks of the note a reference of `marks` names, the mark that begins its text left out
    * where it has the reference's formatting: the export writes it again. `None` for a note that is
    * not there or that another reference took.
    */
  def read(kind: NoteKind, id: String, marks: MarkSet): Option[Vector[Block]] =
    val key = (kind, id)
    byId.get(key).filterNot(_ => taken(key)).map { element =>
      taken += key
      val context = parts(kind)._2
      val blocks  = new BodyReader(context).blocks(Wml.clean(element).elements, Vector.empty)
      blocks.headOption match
        case Some(first: Block.Paragraph) =>
          val at = first.inlines.indexWhere {
            case foreign: Inline.Foreign => foreign.tag == "noteRef"
            case _                       => false
          }
          val bare  = (set: MarkSet) => set - DocxWrap.markId
          val strip = at >= 0 && first.inlines.take(at).forall {
            case foreign: Inline.Foreign => foreign.tag.startsWith("bookmark")
            case _                       => false
          } && (first.inlines(at) match
            case foreign: Inline.Foreign => bare(foreign.marks) == bare(marks)
            case _                       => false)
          if strip then first.copy(inlines = first.inlines.patch(at, Nil, 1)) +: blocks.tail
          else blocks
        case _ => blocks
    }

  /** Each part with the notes it keeps: its separators and the notes no reference took. */
  def shells: Map[NoteKind, XElem] =
    parts.map { case (kind, (root, _)) =>
      kind -> root.copy(children = root.children.filter {
        case element: XElem if element.name == Wml.w(DocxNotes.note(kind)) =>
          !element.attr(Wml.w("id")).exists(id => taken((kind, id)))
        case _ => true
      })
    }
