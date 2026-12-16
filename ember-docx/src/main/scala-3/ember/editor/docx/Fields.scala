package ember.editor.docx

import ember.editor.link.LinkTarget

/** The fields DX1 maps: `HYPERLINK`, which becomes a link (docs/WORD-LEVEL-PLAN.md, appendix B).
  * Every other field stays as Word wrote it, its code hidden and its result shown as text, until
  * DX3.
  */
private[docx] object Fields:

  /** The parts of a field in a line: begin, the instruction, separate, the result, end. */
  private final case class Span(start: Int, instruction: String, separate: Int, end: Int)

  /** `items` with every `HYPERLINK` field whose parts stand in this line, with nothing nested in
    * its result, replaced by a link around its result.
    */
  def hyperlinks(items: Vector[Inline], context: ReadContext): Vector[Inline] =
    if !items.exists(tag(_) == "fldChar:begin") then items
    else
      val out   = Vector.newBuilder[Inline]
      var index = 0
      while index < items.length do
        span(items, index) match
          case Some(found) =>
            link(found.instruction, items.slice(found.separate + 1, found.end), context) match
              case Some(link) =>
                out += link
                index = found.end + 1
              case None =>
                out ++= items.slice(index, found.end + 1)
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
      if index >= items.length || tag(items(index)) != "fldChar:separate" then None
      else
        val separate = index
        index += 1
        while index < items.length && !tag(items(index)).startsWith("fldChar:") do index += 1
        Option.when(index < items.length && tag(items(index)) == "fldChar:end")(
          Span(start, instruction.toString, separate, index)
        )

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
