package ember.editor.clipboard

/** The internal format inside the HTML of a copy (docs/RIBBON-PLAN.md, 13.6; XT-RB2), for the one
  * reader that gets no format of the editor's own: the browser's asynchronous clipboard, which a
  * button has to use, hands a page HTML and plain text only.
  *
  * It stands in an attribute of the HTML's first element, behind a mark of the text the HTML had.
  * Another program that keeps attributes it does not know may have changed the text since: then the
  * mark no longer fits, and the HTML counts.
  */
private[clipboard] object FragmentHtml:

  val Attribute: String = "data-ember-fragment"

  private val FirstElement = """^\s*<[A-Za-z][A-Za-z0-9-]*""".r

  /** `html` with `internal` in it; none for HTML that begins with no element. */
  def carry(html: String, internal: String): Option[String] =
    FirstElement.findFirstMatchIn(html).map { start =>
      html.substring(0, start.end) + s""" $Attribute="${mark(html)}:${escaped(internal)}"""" +
        html.substring(start.end)
    }

  /** The internal format `html` carries, if its text is still the one it was written with. */
  def read(html: String): Option[String] =
    val start = html.indexOf(s"$Attribute=\"")
    if start < 0 then None
    else
      val from = start + Attribute.length + 2
      val to   = html.indexOf('"', from)
      if to < 0 then None
      else
        val value = html.substring(from, to)
        val colon = value.indexOf(':')
        Option.when(colon > 0 && value.substring(0, colon) == mark(html))(
          unescaped(value.substring(colon + 1))
        )

  // Only ASCII leaves here: what JSON may write as an escape is written as one, so that nothing a
  // browser does to text on its way over the clipboard changes it.
  private def escaped(json: String): String =
    val out = new StringBuilder(json.length + json.length / 4)
    json.foreach {
      case '&'                              => out ++= "&amp;"
      case '"'                              => out ++= "&quot;"
      case '<'                              => out ++= "&lt;"
      case '>'                              => out ++= "&gt;"
      case char if char < ' ' || char > '~' => out ++= f"\\u${char.toInt}%04x"
      case char                             => out += char
    }
    out.toString

  private def unescaped(value: String): String =
    value
      .replace("&quot;", "\"")
      .replace("&#34;", "\"")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&amp;", "&")

  /** The text of the HTML without its tags, its comments and its white space, as a number: what a
    * browser's cleaning of the clipboard leaves alone.
    */
  def mark(html: String): String =
    val text = new StringBuilder(html.length)
    var at   = 0
    while at < html.length do
      val char = html.charAt(at)
      if char == '<' then at = afterTag(html, at)
      else if char == '&' then
        val end  = html.indexOf(';', at)
        val name = if end < 0 || end - at > 10 then "" else html.substring(at + 1, end)
        decoded(name) match
          case Some(found) =>
            if !blank(found) then text += found
            at = end + 1
          case None =>
            text += char
            at += 1
      else
        if !blank(char) then text += char
        at += 1
    s"${text.length.toHexString}-${text.toString.hashCode.toHexString}"

  private val NoBreakSpace: Char = 0xa0.toChar

  private def blank(char: Char): Boolean = char <= ' ' || char == NoBreakSpace

  private def afterTag(html: String, at: Int): Int =
    if html.startsWith("<!--", at) then
      val end = html.indexOf("-->", at + 4)
      if end < 0 then html.length else end + 3
    else
      var next  = at + 1
      var quote = ' '
      while next < html.length && (quote != ' ' || html.charAt(next) != '>') do
        val char = html.charAt(next)
        if quote != ' ' then { if char == quote then quote = ' ' }
        else if char == '"' || char == '\'' then quote = char
        next += 1
      val name = html.substring(at + 1, math.min(html.length, at + 7)).toLowerCase
      // The rules of a style element are no text.
      if name.startsWith("style") then
        val end = html.toLowerCase.indexOf("</style", next)
        if end < 0 then html.length else afterTag(html, end)
      else next + 1

  private def decoded(name: String): Option[Char] = name match
    case "amp"                                                  => Some('&')
    case "lt"                                                   => Some('<')
    case "gt"                                                   => Some('>')
    case "quot"                                                 => Some('"')
    case "nbsp"                                                 => Some(NoBreakSpace)
    case "apos"                                                 => Some('\'')
    case code if code.startsWith("#x") || code.startsWith("#X") =>
      try Some(Integer.parseInt(code.substring(2), 16)).filter(_ <= 0xffff).map(_.toChar)
      catch case _: NumberFormatException => None
    case code if code.startsWith("#") =>
      code.substring(1).toIntOption.filter(value => value > 0 && value <= 0xffff).map(_.toChar)
    case _ => None
