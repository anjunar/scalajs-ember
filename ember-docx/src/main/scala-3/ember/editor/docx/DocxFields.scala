package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.ForeignInlineNode
import ember.editor.field.{FieldKind, FieldNode, ReferenceShow, TocNode, TocSpec}
import ember.editor.format.*
import ember.editor.richtext.{HeadingNode, ParagraphNode}

import scala.collection.mutable

/** The code of a field as the file wrote it (DX3, D-WL183): a `w:fldSimple` without its result, or
  * the `w:fldChar` that begins a field with the whole instruction in one `w:instrText` inside it,
  * and the kind the import made of it. The export writes the file's code while the field is still
  * that kind, and a code of its own once it is another.
  *
  * It stands among a field's marks; typing beside the field does not take it.
  */
final case class DocxFieldCode(xml: String, kind: String) extends TextMark:
  def markId: MarkId = DocxFieldCode.markId

object DocxFieldCode extends ValueMarkType[DocxFieldCode]("ember.docx.field-code/1"):

  override def kind: MarkKind = MarkKind.Annotation

  override def inclusive: Boolean = false

  /** The kind a carrier holds of a field, as the export compares it. */
  def fingerprint(kind: FieldKind): String = kind.toString

/** What the import makes of a field's instruction (docs/WORD-LEVEL-PLAN.md, appendix B, DX3). */
private[docx] enum FieldClass:

  /** A field Ember computes. */
  case Mapped(kind: FieldKind)

  /** A reference to a bookmark, its target and what it shows found once the blocks have ids: `show`
    * is none where the bookmark's extent decides it.
    */
  case Reference(name: String, show: Option[ReferenceShow])

  /** A field Ember shows by its result and carries as it is. */
  case Raw

  /** A field that stays where it stands, as DX1 left it: links, tables of contents, index entries,
    * form fields, embedded objects.
    */
  case Keep

/** A field as the import read it, until the blocks have ids. */
private[docx] final case class FieldRead(
    found: FieldClass,
    instruction: String,
    cached: String,
    code: String
)

/** Field codes of DOCX: what an instruction means to Ember and the instruction of a field made in
  * Ember (DX3, D-WL183 to D-WL185).
  */
private[docx] object DocxFieldCodes:

  /** The fields that stay where they stand. */
  private val kept = Set(
    "HYPERLINK",
    "TOC",
    "INDEX",
    "XE",
    "TC",
    "TOA",
    "TA",
    "RD",
    "EMBED",
    "LINK",
    "INCLUDEPICTURE",
    "INCLUDETEXT",
    "FORMTEXT",
    "FORMCHECKBOX",
    "FORMDROPDOWN",
    "SHAPE",
    "EQ",
    "ADDIN",
    "GOTOBUTTON",
    "MACROBUTTON",
    "PRIVATE",
    "AUTOTEXT",
    "AUTOTEXTLIST",
    "BIBLIOGRAPHY",
    "CITATION",
    "DDE",
    "DDEAUTO",
    "ADVANCE",
    "SYMBOL"
  )

  /** Word's document properties as Ember's metadata names them. */
  private val properties: Map[String, String] = Map(
    "title"    -> "title",
    "subject"  -> "subject",
    "author"   -> "creator",
    "keywords" -> "keywords",
    "comments" -> "description",
    "category" -> "category",
    "company"  -> "company",
    "manager"  -> "manager"
  )

  /** The fields that name a property by themselves. */
  private val propertyFields: Map[String, String] = Map(
    "TITLE"    -> "title",
    "SUBJECT"  -> "subject",
    "AUTHOR"   -> "creator",
    "KEYWORDS" -> "keywords",
    "COMMENTS" -> "description"
  )

  /** An instruction's words: the field's name, its arguments and its switches with what follows the
    * ones that take a value.
    */
  final case class Parsed(
      head: String,
      arguments: Vector[String],
      switches: Vector[(String, Option[String])]
  )

  def parse(instruction: String, valued: Set[String] = Set.empty): Option[Parsed] =
    val words = Fields.arguments(instruction)
    words.headOption.map { first =>
      val arguments = Vector.newBuilder[String]
      val switches  = Vector.newBuilder[(String, Option[String])]
      var index     = 1
      while index < words.length do
        val word = words(index)
        if word.length == 2 && word.charAt(0) == '\\' then
          val name = word.toLowerCase
          if (Set("\\*", "\\@", "\\#") ++ valued)(name) && index + 1 < words.length then
            switches += name -> Some(words(index + 1))
            index += 2
          else
            switches += name -> None
            index += 1
        else
          arguments += word
          index += 1
      Parsed(first.toUpperCase, arguments.result(), switches.result())
    }

  private def general(switch: (String, Option[String])): Boolean =
    switch._1 == "\\*" &&
      switch._2.exists(value =>
        value.equalsIgnoreCase("MERGEFORMAT") || value.equalsIgnoreCase("CHARFORMAT")
      )

  // The switches that take a value, beside `\*`, `\@` and `\#`, of the fields Ember maps.
  private val valued: Map[String, Set[String]] =
    Map("SEQ" -> Set("\\r", "\\s"), "REF" -> Set("\\d"), "STYLEREF" -> Set.empty)

  /** What the import makes of `instruction`; `style` finds a style by its name or key. */
  def classify(instruction: String, style: String => Option[StyleId]): FieldClass =
    val head = Fields.arguments(instruction).headOption.fold("")(_.toUpperCase)
    parse(instruction, valued.getOrElse(head, Set.empty)) match
      case None                                    => FieldClass.Keep
      case Some(parsed) if kept(parsed.head)       => FieldClass.Keep
      case Some(Parsed(head, arguments, switches)) =>
        val plain = switches.forall(general)
        head match
          case "PAGE" if arguments.isEmpty && plain     => FieldClass.Mapped(FieldKind.PageNumber)
          case "NUMPAGES" if arguments.isEmpty && plain => FieldClass.Mapped(FieldKind.PageCount)
          case "SECTIONPAGES" if arguments.isEmpty && plain =>
            FieldClass.Mapped(FieldKind.SectionPages)
          case "DATE" | "TIME" if arguments.isEmpty =>
            val patterns = switches.filter(_._1 == "\\@")
            val others   = switches.filterNot(_._1 == "\\@")
            patterns match
              case Vector((_, Some(pattern))) if pattern.nonEmpty && others.forall(general) =>
                FieldClass.Mapped(FieldKind.DateTime(pattern))
              case _ => FieldClass.Raw
          case "DOCPROPERTY" if arguments.length == 1 && plain =>
            properties
              .get(arguments.head.toLowerCase)
              .fold(FieldClass.Raw)(name => FieldClass.Mapped(FieldKind.DocumentProperty(name)))
          case field if propertyFields.contains(field) && arguments.isEmpty && plain =>
            FieldClass.Mapped(FieldKind.DocumentProperty(propertyFields(field)))
          case "STYLEREF" if arguments.length == 1 && plain =>
            style(arguments.head).fold(FieldClass.Raw)(id =>
              FieldClass.Mapped(FieldKind.StyleRef(id))
            )
          case "SEQ"
              if arguments.length == 1 && arguments.head.nonEmpty && switches.forall(switch =>
                general(switch) || switch == ("\\n" -> None) ||
                  (switch._1 == "\\*" && switch._2.exists(_.equalsIgnoreCase("ARABIC")))
              ) =>
            FieldClass.Mapped(FieldKind.Sequence(arguments.head))
          case "REF" if arguments.length == 1 =>
            val linked = switches.filterNot(switch => general(switch) || switch == ("\\h" -> None))
            if linked.isEmpty then FieldClass.Reference(arguments.head, None)
            else if linked.forall(switch =>
                Set("\\r", "\\n", "\\w")(switch._1) && switch._2.isEmpty
              )
              && linked.length == 1
            then FieldClass.Reference(arguments.head, Some(ReferenceShow.Number))
            else FieldClass.Raw
          case "PAGEREF"
              if arguments.length == 1 &&
                switches.forall(switch => general(switch) || switch == ("\\h" -> None)) =>
            FieldClass.Reference(arguments.head, Some(ReferenceShow.Page))
          case "MERGEFIELD" if arguments.length == 1 && arguments.head.nonEmpty && plain =>
            FieldClass.Mapped(FieldKind.MergeField(arguments.head))
          case _ => FieldClass.Raw

  /** A word of an instruction, quoted where it must be. */
  def quoted(word: String): String =
    if word.nonEmpty && !word.exists(c => c.isWhitespace || c == '"' || c == '\\') then word
    else "\"" + word.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

  /** The instruction of a field made in Ember; `bookmark` names the bookmark of a reference's
    * target.
    */
  def instruction(
      kind: FieldKind,
      sheet: StyleSheet,
      bookmark: (NodeId, ReferenceShow) => Option[(String, Boolean)]
  ): Option[String] =
    kind match
      case FieldKind.PageNumber             => Some(" PAGE ")
      case FieldKind.PageCount              => Some(" NUMPAGES ")
      case FieldKind.SectionPages           => Some(" SECTIONPAGES ")
      case FieldKind.DateTime(pattern)      => Some(s" DATE \\@ ${quoted(pattern)} ")
      case FieldKind.DocumentProperty(name) =>
        propertyFields.find(_._2 == name) match
          case Some((field, _)) => Some(s" $field ")
          case None             =>
            val word = properties.find(_._2 == name).fold(name)(_._1.capitalize)
            Some(s" DOCPROPERTY ${quoted(word)} ")
      case FieldKind.StyleRef(style) =>
        val name = sheet.style(style).map(_.name).filter(_.nonEmpty).getOrElse(style.value)
        Some(s" STYLEREF ${quoted(name)} ")
      case FieldKind.Sequence(name)               => Some(s" SEQ ${quoted(name)} \\* ARABIC ")
      case FieldKind.MergeField(name)             => Some(s" MERGEFIELD ${quoted(name)} ")
      case FieldKind.Raw(instruction)             => Some(instruction)
      case FieldKind.CrossReference(target, show) =>
        bookmark(target, show).map { (name, numbered) =>
          show match
            case ReferenceShow.Page               => s" PAGEREF $name \\h "
            case ReferenceShow.Number if numbered => s" REF $name \\r \\h "
            case _                                => s" REF $name \\h "
        }

  /** The specification of a table of contents, where Ember lists what the instruction asks for:
    * outline levels from 1, page numbers or none, links or none.
    */
  def toc(instruction: String): Option[TocSpec] =
    parse(
      instruction,
      Set("\\o", "\\n", "\\t", "\\b", "\\c", "\\l", "\\s", "\\d", "\\p", "\\a", "\\f")
    )
      .filter(found => found.head == "TOC" && found.arguments.isEmpty)
      .flatMap { found =>
        def range(value: String): Option[Int] =
          value.split("-") match
            case Array("1", to) => to.trim.toIntOption.filter(n => n >= 1 && n <= 9)
            case _              => None
        val levels = found.switches.collectFirst { case ("\\o", Some(value)) =>
          range(value)
        }.flatten
        val allowed = Set("\\o", "\\h", "\\z", "\\u", "\\n", "\\w", "\\x")
        val numbers = found.switches.collectFirst { case ("\\n", value) => value }
        val fine    = found.switches.forall(switch => allowed(switch._1) || general(switch)) &&
          numbers.forall(value => value.isEmpty || value.flatMap(range).nonEmpty)
        levels.filter(_ => fine).map { level =>
          // `\n` without levels, or for every level listed, drops the page numbers.
          val pages = numbers.forall(value => value.flatMap(range).exists(_ < level))
          TocSpec(level, pageNumbers = pages, links = found.switches.exists(_._1 == "\\h"))
        }
      }

  /** The instruction of a table of contents made in Ember. */
  def tocInstruction(spec: TocSpec): String =
    val pages = if spec.pageNumbers then "" else " \\n"
    val links = if spec.links then " \\h" else ""
    s" TOC \\o \"1-${spec.levels}\"$links \\z \\u$pages "

/** The bookmarks of an export (DX3, D-WL184): the file's, which the hidden markers keep where they
  * stand, and the ones the export adds where a field made in Ember points at a block, or a table of
  * contents links to a heading. A new one is hidden from Word's list, as Word's own are (`_Ref`,
  * `_Toc`), and encloses its block's text, or a caption's label and number.
  */
private[docx] final class DocxBookmarks(document: DocumentRead, limits: DocxLimits):

  import DocxBookmarks.Extent

  private val names    = mutable.HashSet.empty[String]
  private var lastId   = 0
  private val tocOfOld = mutable.HashMap.empty[NodeId, String]
  // block -> the new bookmarks it holds: name, id, extent
  private val added   = mutable.LinkedHashMap.empty[NodeId, Vector[(String, Int, Extent)]]
  private val byKey   = mutable.HashMap.empty[(NodeId, Extent, String), String]
  private var counter = 0

  // The nodes of the body and then of the head, in their order: names are given in it.
  private val ordered: Vector[EditorNode] =
    (document.subtreeOf(document.rootId).toVector ++ document.headId.toVector.flatMap(
      document.subtreeOf
    )).distinct
      .flatMap(document.node)

  // The file's bookmarks: their names, the largest id, and the `_Toc` bookmark of each block.
  ordered.foreach {
    case foreign: ForeignInlineNode
        if foreign.payload.format == "docx" && foreign.payload.content.contains("bookmarkStart") =>
      XmlTree.parse(foreign.payload.content, limits).toOption.foreach { tree =>
        (tree +: tree.descendants.toVector).filter(_.name == Wml.w("bookmarkStart")).foreach {
          start =>
            start.attr(Wml.w("name")).foreach { name =>
              names += name.toLowerCase
              if name.startsWith("_Toc") then
                document
                  .parentOf(foreign.id)
                  .foreach(block => tocOfOld.getOrElseUpdate(block, name))
            }
            start
              .attr(Wml.w("id"))
              .flatMap(_.toIntOption)
              .foreach(id => lastId = math.max(lastId, id))
        }
      }
    case _ => ()
  }

  private def fresh(prefix: String): String =
    var name = ""
    while
      counter += 1
      name = f"$prefix%s$counter%09d"
      names(name.toLowerCase)
    do ()
    names += name.toLowerCase
    name

  private def add(block: NodeId, extent: Extent, prefix: String): String =
    byKey.getOrElseUpdate(
      (block, extent, prefix), {
        val name = fresh(prefix)
        lastId += 1
        added(block) = added.getOrElse(block, Vector.empty) :+ (name, lastId, extent)
        name
      }
    )

  private def holdsSequence(block: NodeId): Boolean =
    document.childrenOf(block).flatMap(document.node).exists {
      case FieldNode(_, FieldKind.Sequence(_), _, _) => true
      case _                                         => false
    }

  private def isTextBlock(block: NodeId): Boolean =
    document.node(block).exists {
      case _: ParagraphNode | _: HeadingNode => true
      case _                                 => false
    }

  /** The bookmark a reference made in Ember names for its target, and whether it asks for the
    * target's paragraph number (`\r`); none where the target is no text block.
    */
  def reference(target: NodeId, show: ReferenceShow): Option[(String, Boolean)] =
    Option.when(isTextBlock(target)) {
      show match
        case ReferenceShow.Number if holdsSequence(target) =>
          (add(target, Extent.UntilSequence, "_Ref"), false)
        case ReferenceShow.Number => (add(target, Extent.Whole, "_Ref"), true)
        case _                    => (add(target, Extent.Whole, "_Ref"), false)
    }

  /** The bookmark a table of contents links to for a heading: the heading's own, else a new one. */
  def toc(heading: NodeId): String =
    tocOfOld.getOrElse(heading, add(heading, Extent.Whole, "_Toc"))

  /** The new bookmarks of a block. */
  def of(block: NodeId): Vector[(String, Int, Extent)] = added.getOrElse(block, Vector.empty)

  /** The fields and tables of contents of the document, asked for their bookmarks before any block
    * is written, so that a bookmark stands in a block written before the field.
    */
  def prepare(written: FieldNode => Boolean, entries: TocNode => Vector[NodeId]): Unit =
    ordered.foreach {
      case field: FieldNode if !written(field) =>
        field.field match
          case FieldKind.CrossReference(target, show) => reference(target, show)
          case _                                      => ()
      case toc: TocNode if toc.spec.links => entries(toc).foreach(this.toc)
      case _                              => ()
    }

private[docx] object DocxBookmarks:

  /** Where a new bookmark ends: after its block's text, or after its first sequence field. */
  enum Extent:
    case Whole, UntilSequence
