package ember.editor.control

import com.anjunar.scalaee.ui.component.{AbstractComponent, AbstractCustomComponent}
import com.anjunar.scalaee.ui.html.AttributeDsl
import com.anjunar.scalaee.ui.html.AttributeDsl.setAttribute
import com.anjunar.scalaee.ui.html.ClassDsl.classes
import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.dsl.DslLayer.render
import com.anjunar.scalaee.ui.html.TextComponent.text
import scala.collection.mutable
import scala.util.matching.Regex
import com.anjunar.scalaee.ui.html.ElementComponent

/** Safe Markdown projection for the editor's server-rendered representation.
  *
  * It deliberately creates UI nodes instead of injecting an HTML string. Text is therefore escaped
  * by the normal renderer and Markdown cannot smuggle executable markup into SSR output. It covers
  * the complete public Markdown contract documented by the editor module.
  */
private[control] final class MarkdownRenderer(
    source: String,
    policy: MediaUrlPolicy = MediaUrlPolicy.internal
) extends AbstractCustomComponent {
  override def compose(): Unit =
    render(this) {
      given MediaUrlPolicy = policy
      MarkdownRenderer
        .parseBlocks(MarkdownImages.expandReferences(source))
        .foreach(MarkdownRenderer.renderBlock)
    }
}

private object MarkdownRenderer {
  private sealed trait Block
  private final case class Heading(level: Int, value: String)              extends Block
  private final case class Paragraph(value: String)                        extends Block
  private final case class Quote(blocks: Seq[Block])                       extends Block
  private final case class ListBlock(ordered: Boolean, items: Seq[String]) extends Block
  private final case class CodeBlock(language: String, value: String)      extends Block
  private final case class TableBlock(
      header: Seq[String],
      alignments: Seq[Option[String]],
      rows: Seq[Seq[String]]
  ) extends Block
  private case object HorizontalRule extends Block

  private final class Element(tag: String) extends ElementComponent {
    override val tagName: String = tag
  }

  private val headingPattern: Regex        = "^ {0,3}(#{1,6})[ \\t]+(.+?)\\s*#*\\s*$".r
  private val unorderedPattern: Regex      = "^\\s*[-+*][ \\t]+(.+)$".r
  private val orderedPattern: Regex        = "^\\s*\\d+[.)][ \\t]+(.+)$".r
  private val fencePattern: Regex          = "^\\s*(`{3,})([A-Za-z0-9_+.-]*)\\s*$".r
  private val horizontalRulePattern: Regex = "^\\s{0,3}((\\*\\s*){3,}|(-\\s*){3,}|(_\\s*){3,})$".r
  private val tableSeparatorCell: Regex    = "^:?-{3,}:?$".r

  /** `left`/`center`/`right` from a separator cell's colons, or `None` for plain `---`. */
  private def alignmentOf(separator: String): Option[String] = {
    val trimmed = separator.trim
    (trimmed.startsWith(":"), trimmed.endsWith(":")) match {
      case (true, true)  => Some("center")
      case (true, false) => Some("left")
      case (false, true) => Some("right")
      case _             => None
    }
  }

  private val inlineTokens: Seq[(String, Regex)] = Seq(
    "image"               -> MarkdownImages.regex,
    "link"                -> "\\[([^\\]]+)\\]\\(([^) ]+)(?:\\s+\"[^\"]*\")?\\)".r,
    "code"                -> "`([^`\\n]+)`".r,
    "strong-star"         -> "\\*\\*(.+?)\\*\\*".r,
    "strong-underscore"   -> "__(.+?)__".r,
    "strike"              -> "~~(.+?)~~".r,
    "highlight"           -> "==(.+?)==".r,
    "underline"           -> "\\+\\+(.+?)\\+\\+".r,
    "emphasis-star"       -> "\\*([^*\\n]+)\\*".r,
    "emphasis-underscore" -> "_([^_\\n]+)_".r
  )

  private def element(tag: String)(body: Element ?=> Unit = {})(using AbstractComponent): Element =
    DslLayer.child(new Element(tag))(body)

  private def parseBlocks(markdown: String): Seq[Block] = {
    val lines = Option(markdown)
      .getOrElse("")
      .replace("\r\n", "\n")
      .replace('\r', '\n')
      .split("\n", -1)
      .toIndexedSeq
    val result = mutable.ArrayBuffer.empty[Block]
    var index  = 0

    while (index < lines.length) {
      val line = lines(index)
      if (line.trim.isEmpty) index += 1
      else {
        line match {
          case fencePattern(fence, language) =>
            val content      = mutable.ArrayBuffer.empty[String]
            val closingFence = ("^\\s*" + Regex.quote(fence) + "\\s*$").r
            index += 1
            while (index < lines.length && !closingFence.matches(lines(index))) {
              content += lines(index)
              index += 1
            }
            if (index < lines.length) index += 1
            result += CodeBlock(language, content.mkString("\n"))

          case headingPattern(markers, value) =>
            result += Heading(markers.length, value)
            index += 1

          case value if isHorizontalRule(value) =>
            result += HorizontalRule
            index += 1

          case value if value.trim.startsWith(">") =>
            val quoted = mutable.ArrayBuffer.empty[String]
            while (index < lines.length && lines(index).trim.startsWith(">")) {
              quoted += lines(index).trim.stripPrefix(">").stripPrefix(" ")
              index += 1
            }
            result += Quote(parseBlocks(quoted.mkString("\n")))

          case unorderedPattern(_) =>
            val items = mutable.ArrayBuffer.empty[String]
            while (index < lines.length) {
              lines(index) match {
                case unorderedPattern(item) =>
                  items += item
                  index += 1
                case _ =>
                  result += ListBlock(ordered = false, items.toSeq)
                  return result.toSeq ++ parseBlocks(lines.drop(index).mkString("\n"))
              }
            }
            result += ListBlock(ordered = false, items.toSeq)

          case orderedPattern(_) =>
            val items = mutable.ArrayBuffer.empty[String]
            while (index < lines.length) {
              lines(index) match {
                case orderedPattern(item) =>
                  items += item
                  index += 1
                case _ =>
                  result += ListBlock(ordered = true, items.toSeq)
                  return result.toSeq ++ parseBlocks(lines.drop(index).mkString("\n"))
              }
            }
            result += ListBlock(ordered = true, items.toSeq)

          case _ if isTableStart(lines, index) =>
            val header     = splitTableRow(lines(index))
            val alignments = splitTableRow(lines(index + 1)).map(alignmentOf)
            index += 2
            val rows = mutable.ArrayBuffer.empty[Seq[String]]
            while (
              index < lines.length && lines(index).contains("|") && lines(index).trim.nonEmpty
            ) {
              rows += splitTableRow(lines(index))
              index += 1
            }
            result += TableBlock(header, alignments, rows.toSeq)

          case _ =>
            val paragraph = mutable.ArrayBuffer.empty[String]
            while (
              index < lines.length && lines(index).trim.nonEmpty && !startsBlock(lines, index)
            ) {
              paragraph += lines(index).trim
              index += 1
            }
            if (paragraph.nonEmpty) result += Paragraph(paragraph.mkString(" "))
        }
      }
    }

    result.toSeq
  }

  private def startsBlock(lines: IndexedSeq[String], index: Int): Boolean = {
    val line = lines(index)
    line match {
      case fencePattern(_, _) | headingPattern(_, _) | unorderedPattern(_) | orderedPattern(_) =>
        true
      case value if value.trim.startsWith(">") || isHorizontalRule(value) => true
      case _ if isTableStart(lines, index)                                => true
      case _                                                              => false
    }
  }

  private def isHorizontalRule(line: String): Boolean =
    horizontalRulePattern.matches(line)

  private def isTableStart(lines: IndexedSeq[String], index: Int): Boolean =
    index + 1 < lines.length && lines(index).contains("|") && {
      val separators = splitTableRow(lines(index + 1))
      separators.nonEmpty && separators.forall(cell => tableSeparatorCell.matches(cell.trim))
    }

  private def splitTableRow(line: String): Seq[String] = {
    val source  = line.trim.stripPrefix("|").stripSuffix("|")
    val cells   = mutable.ArrayBuffer.empty[String]
    val current = new StringBuilder
    var escaped = false
    source.foreach { character =>
      if (character == '|' && !escaped) {
        cells += current.result().trim
        current.clear()
      } else {
        current.append(character)
        escaped = character == '\\' && !escaped
      }
      if (character != '\\') escaped = false
    }
    cells += current.result().trim
    cells.toSeq.map(unescapeTableCell)
  }

  private def unescapeTableCell(value: String): String =
    value.replace("\\|", "|").replace("\\\\", "\\")

  private def renderBlock(block: Block)(using AbstractComponent, MediaUrlPolicy): Unit =
    block match {
      case Heading(level, value) =>
        element(s"h$level") {
          classes = Seq(EditorStyles.heading(level))
          renderInline(value)
        }
      case Paragraph(value) =>
        element("p") {
          classes = Seq(EditorStyles.paragraph)
          renderInline(value)
        }
      case Quote(blocks) =>
        element("blockquote") {
          classes = Seq(EditorStyles.quote)
          blocks.foreach(renderBlock)
        }
      case ListBlock(ordered, items) =>
        val tag = if (ordered) "ol" else "ul"
        element(tag) {
          classes = Seq(if (ordered) EditorStyles.orderedList else EditorStyles.unorderedList)
          items.foreach { item =>
            element("li") {
              classes = Seq(EditorStyles.listItem)
              renderInline(item)
            }
          }
        }
      case CodeBlock(language, value) =>
        element("pre") {
          classes = Seq("scalajs-ui-editor-code")
          element("code") {
            classes = Seq("scalajs-ui-editor-code__content")
            if (language.nonEmpty) setAttribute("data-language", language)
            text(value) {}
          }
        }
      case TableBlock(header, alignments, rows) =>
        // Resolved with the `using AttributeDsl` in scope at each call site (the freshly opened
        // th/td), not the table's own -- an explicit clause, unlike a captured closure, is looked
        // up again per call.
        def align(index: Int)(using AttributeDsl): Unit =
          alignments.lift(index).flatten.foreach(setAttribute("align", _))
        element("table") {
          element("thead") {
            element("tr") {
              header.zipWithIndex.foreach { (cell, index) =>
                element("th") { align(index); renderInline(cell) }
              }
            }
          }
          element("tbody") {
            rows.foreach { row =>
              element("tr") {
                row.zipWithIndex.foreach { (cell, index) =>
                  element("td") { align(index); renderInline(cell) }
                }
              }
            }
          }
        }
      case HorizontalRule => element("hr") { classes = Seq(EditorStyles.horizontalRule) }
    }

  private def renderInline(value: String)(using AbstractComponent, MediaUrlPolicy): Unit = {
    var remaining = value
    while (remaining.nonEmpty) {
      val next = inlineTokens
        .flatMap { case (kind, pattern) => pattern.findFirstMatchIn(remaining).map(kind -> _) }
        .minByOption { case (_, matched) => matched.start }

      next match {
        case None =>
          text(remaining) {}
          remaining = ""
        case Some((kind, matched)) =>
          if (matched.start > 0) text(remaining.substring(0, matched.start)) {}
          kind match {
            case "image" =>
              MarkdownImages.parse(matched.matched, summon[MediaUrlPolicy]).foreach { image =>
                element("img") {
                  setAttribute("src", image.src)
                  setAttribute("alt", image.alt)
                  image.title.foreach(setAttribute("title", _))
                  image.widthPx.foreach(value => setAttribute("width", value.toString))
                }
              }
            case "link" =>
              element("a") {
                setAttribute("href", MarkdownSecurity.safeLinkUrl(matched.group(2)))
                renderInline(matched.group(1))
              }
            case "code" => element("code") { text(matched.group(1)) {} }
            case "strong-star" | "strong-underscore" =>
              element("strong") { renderInline(matched.group(1)) }
            case "strike"    => element("s") { renderInline(matched.group(1)) }
            case "highlight" => element("mark") { renderInline(matched.group(1)) }
            case "underline" => element("u") { renderInline(matched.group(1)) }
            case "emphasis-star" | "emphasis-underscore" =>
              element("em") { renderInline(matched.group(1)) }
          }
          remaining = remaining.substring(matched.end)
      }
    }
  }

}
