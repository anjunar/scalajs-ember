package ember.editor.docx

import ember.editor.core.MarkSet
import ember.editor.link.LinkTarget

/** The fields of a line (docs/WORD-LEVEL-PLAN.md, appendix B): `HYPERLINK` becomes a link (DX1),
  * the fields Ember computes become fields, the others raw fields with their result (DX3); a field
  * with something nested in it, a result that is more than text, or of a kind that stays, stays as
  * Word wrote it, its code hidden and its result shown as text.
  */
private[docx] object Fields:

  /** The parts of a field in a line: begin, the instruction, separate (or none), the result, end.
    */
  private final case class Span(start: Int, instruction: String, separate: Int, end: Int):
    def result: Range = (if separate < 0 then end else separate + 1) until end

  /** `items` with every field whose parts stand in this line and that Ember maps replaced: a
    * `HYPERLINK` by a link around its result where `inLink` is not set, another by a field.
    */
  def lines(items: Vector[Inline], context: ReadContext, inLink: Boolean): Vector[Inline] =
    if !items.exists(tag(_) == "fldChar:begin") then items
    else
      val out   = Vector.newBuilder[Inline]
      var index = 0
      while index < items.length do
        span(items, index) match
          case Some(found) =>
            val result = found.result.map(items).toVector
            val made   =
              (if inLink then None else link(found.instruction, result, context))
                .orElse(field(found, items, result, context))
            made match
              case Some(made) => out += made
              case None       => out ++= items.slice(index, found.end + 1)
            index = found.end + 1
          case None =>
            out += items(index)
            index += 1
      out.result()

  private def tag(item: Inline): String = item match
    case foreign: Inline.Foreign => foreign.tag
    case _                       => ""

  private def span(items: Vector[Inline], start: Int): Option[Span] =
    if tag(items(start)) != "fldChar:begin" then None
    else
      var index       = start + 1
      val instruction = new StringBuilder
      while index < items.length && tag(items(index)).startsWith("instrText:") do
        instruction.append(tag(items(index)).stripPrefix("instrText:"))
        index += 1
      if index < items.length && tag(items(index)) == "fldChar:end" then
        Some(Span(start, instruction.toString, -1, index))
      else if index >= items.length || tag(items(index)) != "fldChar:separate" then None
      else
        val separate = index
        index += 1
        while index < items.length && !tag(items(index)).startsWith("fldChar:") do index += 1
        Option.when(index < items.length && tag(items(index)) == "fldChar:end")(
          Span(start, instruction.toString, separate, index)
        )

  /** A field Ember maps, where the schema has fields: its result is text, and a raw field's in one
    * formatting.
    */
  private def field(
      found: Span,
      items: Vector[Inline],
      result: Vector[Inline],
      context: ReadContext
  ): Option[Inline] =
    if !context.fields then None
    else
      DocxFieldCodes.classify(found.instruction, context.styleOf) match
        case FieldClass.Keep => None
        case kind            =>
          val texts = result.collect { case text: Inline.Text => text }
          val plain = texts.length == result.length &&
            (kind != FieldClass.Raw || texts.map(_.marks).distinct.length <= 1)
          items(found.start) match
            case begin: Inline.Foreign if plain && begin.element.isDefined =>
              val code = begin.element.get.copy(children =
                begin.element.get.children :+ XElem(
                  Wml.w("instrText"),
                  Vector(XAttr(XName(Wml.Xml, "space"), "preserve")),
                  Vector(XText(found.instruction))
                )
              )
              val marks = texts.headOption.fold(begin.marks)(_.marks)
              Some(
                Inline.Field(
                  FieldRead(
                    kind,
                    found.instruction,
                    texts.map(_.text).mkString,
                    context.fragment(code)
                  ),
                  marks
                )
              )
            case _ => None

  /** A `w:fldSimple` as a field Ember maps, where its result is runs of text; its result follows.
    */
  def simple(element: XElem, context: ReadContext): Option[FieldRead] =
    val instruction = element.attr(Wml.w("instr")).getOrElse("")
    val runs        = element.elements.filterNot(_.name == Wml.w("fldData"))
    val text        = Set("rPr", "t", "lastRenderedPageBreak").map(Wml.w)
    val plain = runs.forall(run => run.name == Wml.w("r") && run.elements.forall(e => text(e.name)))
    val found =
      if context.fields && plain then DocxFieldCodes.classify(instruction, context.styleOf)
      else FieldClass.Keep
    val uniform = found != FieldClass.Raw ||
      runs.map(_.child(Wml.w("rPr")).map(XmlWriter.write)).distinct.length <= 1
    Option.when(found != FieldClass.Keep && uniform)(
      FieldRead(
        found,
        instruction,
        "",
        context.fragment(element.copy(children = element.children.filter {
          case child: XElem => child.name == Wml.w("fldData")
          case _            => false
        }))
      )
    )

  /** `blocks` with each table of contents Ember lists the same way as one block: a `TOC` field that
    * begins its first paragraph and ends its last, the paragraphs between its result.
    */
  def tocs(blocks: Vector[Block], context: ReadContext): Vector[Block] =
    if !context.fields || !blocks.exists(begins(_).isDefined) then blocks
    else
      val out   = Vector.newBuilder[Block]
      var index = 0
      while index < blocks.length do
        begins(blocks(index)).flatMap(spec => ends(blocks, index).map(spec -> _)) match
          // A table of contents in a tracked change stays its paragraphs: the node would lose the
          // change (DX4).
          case Some((_, last)) if revised(blocks.slice(index, last + 1)) =>
            out ++= blocks.slice(index, last + 1)
            index = last + 1
          case Some((spec, last)) =>
            if blocks.slice(index, last + 1).exists {
                case paragraph: Block.Paragraph =>
                  paragraph.format.exists(_.propertyId == DocxBlockWrap.propertyId)
                case _ => false
              }
            then
              context.losses.add(DocxLossKind.DroppedProperty, "w:sdt around a table of contents")
            context.tocNames.foreach(names =>
              tocNames(blocks.slice(index, last + 1)).foreach(name =>
                names(name) = names.getOrElse(name, 0) + 1
              )
            )
            out += Block.Toc(spec)
            index = last + 1
          case None =>
            out += blocks(index)
            index += 1
      out.result()

  /** Whether any of `blocks` holds a tracked change of the review. */
  private def revised(blocks: Vector[Block]): Boolean =
    def marked(items: Vector[Inline]): Boolean = items.exists {
      case Inline.Text(_, marks)  => marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case Inline.Break(_, marks) => marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case foreign: Inline.Foreign =>
        foreign.marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case Inline.Field(_, marks) => marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case Inline.Note(_, _, marks) =>
        marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case Inline.Picture(_, _, marks) =>
        marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case box: Inline.TextBox =>
        box.marks.markIds.exists(ember.editor.review.ReviewMarks.changeIds)
      case Inline.Link(_, children) => marked(children)
    }
    blocks.exists {
      case paragraph: Block.Paragraph =>
        paragraph.format.exists(property =>
          ember.editor.review.ReviewProperties.ids(property.propertyId) ||
            property.propertyId == PendingFormatChange.propertyId
        ) || marked(paragraph.inlines)
      case _ => false
    }

  // A bookmark a table of contents names: a link's place, or the bookmark of a `PAGEREF` or of a
  // `HYPERLINK \l`.
  private val namedInCode = """(?i)(?:\bPAGEREF\s+|\\l\s+)"?([^\s"\\]+)""".r

  /** The bookmarks the entries of a table of contents name, in lower case, once per mention. */
  private def tocNames(blocks: Vector[Block]): Vector[String] =
    def codes(items: Vector[Inline]): Vector[String] = items.flatMap {
      case link: Inline.Link =>
        val url = link.target.url.value
        Option.when(url.startsWith("#"))(url.drop(1)).toVector ++ codes(link.children)
      case foreign: Inline.Foreign if foreign.tag.startsWith("instrText:") =>
        namedInCode.findAllMatchIn(foreign.tag).map(_.group(1)).toVector
      case field: Inline.Field =>
        namedInCode.findAllMatchIn(field.read.instruction).map(_.group(1)).toVector
      case _ => Vector.empty
    }
    blocks
      .flatMap {
        case paragraph: Block.Paragraph => codes(paragraph.inlines)
        case _                          => Vector.empty
      }
      .map(_.toLowerCase)

  /** The bookmarks of a table of contents (D-WL185): a `_Toc` bookmark that nothing but the entries
    * of a table of contents the import maps names is the table's, which the export makes anew.
    * `trees` and `texts` are the parts as the file wrote them: a name they hold once more than the
    * entries name it, in the bookmark, is named nowhere else.
    */
  def ownedByTocs(
      named: collection.Map[String, Int],
      trees: Iterable[XElem],
      texts: Iterable[String]
  ): Set[String] =
    if named.isEmpty then Set.empty
    else
      val counts                    = scala.collection.mutable.HashMap.empty[String, Int]
      val token                     = """(?i)(?<![A-Za-z0-9_])_Toc[A-Za-z0-9_]*""".r
      def count(text: String): Unit =
        if text.contains("_") then
          token.findAllIn(text).foreach { found =>
            val key = found.toLowerCase
            counts(key) = counts.getOrElse(key, 0) + 1
          }
      trees.foreach(tree =>
        tree.descendants.foreach { element =>
          element.attributes.foreach(attribute => count(attribute.value))
          if element.name == Wml.w("instrText") then count(element.text)
        }
      )
      texts.foreach(count)
      named.collect {
        case (name, times) if name.startsWith("_toc") && counts.get(name).contains(times + 1) =>
          name
      }.toSet

  /** `blocks` without the bookmarks of these names, start and end; a note's blocks are left. An end
    * goes where no other start has its id, as a file may give two bookmarks one. A line that loses
    * one has its fields read again: one a bookmark stood in maps as it will when the file comes
    * back without it.
    */
  def withoutBookmarks(
      blocks: Vector[Block],
      names: Set[String],
      context: ReadContext
  ): Vector[Block] =
    if names.isEmpty then blocks
    else
      val ids                         = scala.collection.mutable.HashSet.empty[String]
      val others                      = scala.collection.mutable.HashSet.empty[String]
      def owned(tag: String): Boolean =
        val rest = tag.stripPrefix("bookmarkStart:")
        names(rest.drop(rest.takeWhile(_ != ':').length + 1).toLowerCase)
      def starts(items: Vector[Inline]): Unit = items.foreach {
        case link: Inline.Link => starts(link.children)
        case foreign: Inline.Foreign if foreign.tag.startsWith("bookmarkStart:") =>
          val id = foreign.tag.stripPrefix("bookmarkStart:").takeWhile(_ != ':')
          if owned(foreign.tag) then ids += id else others += id
        case _ => ()
      }
      def visit(blocks: Vector[Block]): Unit = blocks.foreach {
        case paragraph: Block.Paragraph => starts(paragraph.inlines)
        case table: Block.Table => table.rows.foreach(_.cells.foreach(cell => visit(cell.blocks)))
        case _                  => ()
      }
      visit(blocks)
      def gone(item: Inline): Boolean = item match
        case foreign: Inline.Foreign if foreign.tag.startsWith("bookmarkStart:") =>
          owned(foreign.tag)
        case foreign: Inline.Foreign if foreign.tag.startsWith("bookmarkEnd:") =>
          val id = foreign.tag.stripPrefix("bookmarkEnd:")
          ids(id) && !others(id)
        case _ => false
      var lost                                           = false
      def inlines(items: Vector[Inline]): Vector[Inline] = items.flatMap {
        case link: Inline.Link => Vector(link.copy(children = inlines(link.children)))
        case other             =>
          if gone(other) then
            lost = true
            Vector.empty
          else Vector(other)
      }
      def again(items: Vector[Inline]): Vector[Inline] = lines(
        items.map {
          case link: Inline.Link =>
            link.copy(children = lines(link.children, context, inLink = true))
          case other => other
        },
        context,
        inLink = false
      )
      def rewrite(blocks: Vector[Block]): Vector[Block] = blocks.map {
        case paragraph: Block.Paragraph =>
          lost = false
          val kept = inlines(paragraph.inlines)
          paragraph.copy(inlines = if lost then again(kept) else kept)
        case table: Block.Table =>
          table.copy(rows =
            table.rows.map(row =>
              row.copy(cells = row.cells.map(cell => cell.copy(blocks = rewrite(cell.blocks))))
            )
          )
        case other => other
      }
      if ids.isEmpty then blocks else rewrite(blocks)

  // The items of a line with the ones in its links, in their order.
  private def flat(items: Vector[Inline]): Vector[Inline] = items.flatMap {
    case link: Inline.Link => flat(link.children)
    case other             => Vector(other)
  }

  // The table of contents a paragraph begins with.
  private def begins(block: Block): Option[ember.editor.field.TocSpec] = block match
    case paragraph: Block.Paragraph
        if paragraph.inlines.headOption.exists(tag(_) == "fldChar:begin") =>
      val instruction = paragraph.inlines.iterator
        .drop(1)
        .map(tag)
        .takeWhile(_.startsWith("instrText:"))
        .map(_.stripPrefix("instrText:"))
        .mkString
      DocxFieldCodes.toc(instruction)
    case _ => None

  // The paragraph that ends the field the paragraph at `start` begins with, with nothing after it.
  private def ends(blocks: Vector[Block], start: Int): Option[Int] =
    var depth = 0
    var index = start
    var found = Option.empty[Int]
    while found.isEmpty && index < blocks.length do
      blocks(index) match
        case paragraph: Block.Paragraph =>
          val items = flat(paragraph.inlines)
          var at    = 0
          while found.isEmpty && at < items.length do
            tag(items(at)) match
              case "fldChar:begin" => depth += 1
              case "fldChar:end"   =>
                depth -= 1
                if depth == 0 then
                  found = Some(index).filter(_ =>
                    at == items.length - 1 && paragraph.inlines.lastOption.exists(
                      tag(_) == "fldChar:end"
                    )
                  )
                  if found.isEmpty then index = blocks.length // ends inside a line: no
              case _ => ()
            at += 1
          index += 1
        case _ => index = blocks.length
    found

  private def link(
      instruction: String,
      result: Vector[Inline],
      context: ReadContext
  ): Option[Inline] =
    val words = arguments(instruction)
    Option
      .when(
        words.headOption.exists(_.equalsIgnoreCase("HYPERLINK")) && result.nonEmpty &&
          !result.exists(_.isInstanceOf[Inline.Link])
      )(words.tail)
      .flatMap { rest =>
        var url     = Option.empty[String]
        var anchor  = Option.empty[String]
        var tooltip = Option.empty[String]
        var index   = 0
        while index < rest.length do
          rest(index) match
            case "\\l" if index + 1 < rest.length =>
              anchor = Some(rest(index + 1))
              index += 2
            case "\\o" if index + 1 < rest.length =>
              tooltip = Some(rest(index + 1))
              index += 2
            case "\\t" if index + 1 < rest.length =>
              index += 2
            case switch if switch.startsWith("\\") => index += 1
            case word                              =>
              if url.isEmpty then url = Some(word)
              index += 1
        val raw = (url.filter(_.nonEmpty), anchor.filter(_.nonEmpty)) match
          case (Some(address), Some(place)) => Some(s"$address#$place")
          case (Some(address), None)        => Some(address)
          case (None, Some(place))          => Some(s"#$place")
          case (None, None)                 => None
        raw
          .flatMap(text => context.links.parse(text).toOption)
          .map(target => Inline.Link(LinkTarget(target, tooltip.filter(_.nonEmpty)), result))
      }

  /** The words of a field instruction: quoted text as one word, `\"` inside it a quote. */
  def arguments(instruction: String): Vector[String] =
    val words   = Vector.newBuilder[String]
    val current = new StringBuilder
    var quoted  = false
    var started = false
    var index   = 0
    while index < instruction.length do
      val char = instruction.charAt(index)
      if quoted then
        if char == '\\' && index + 1 < instruction.length && instruction.charAt(index + 1) == '"'
        then
          current.append('"')
          index += 1
        else if char == '"' then quoted = false
        else current.append(char)
      else if char == '"' then
        quoted = true
        started = true
      else if char.isWhitespace then
        if started then
          words += current.toString
          current.clear()
          started = false
      else
        current.append(char)
        started = true
      index += 1
    if started then words += current.toString
    words.result()
