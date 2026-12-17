package ember.editor.layout

import ember.editor.core.*
import ember.editor.field.{DateParts, FieldContext, FieldValues}
import ember.editor.format.{NumberLabels, ParagraphStyle, StyleId}
import ember.editor.richtext.{Flow, HeadingNode, ParagraphNode}
import ember.editor.section.HeaderFooterNode

/** What the fields of a document know of its pages (D-WL167): the number of the page each stands
  * on, the pages of the document and of its section, the page each block begins on, and the running
  * title of a page. Both page views give their fields these contexts; made once per layout.
  *
  * @param layout
  *   the pages as composed
  * @param document
  *   the document they were composed from
  */
final class PageFields(layout: PageLayout, document: DocumentRead):

  // The page each block begins on: its first part.
  private lazy val firstPage: Map[NodeId, Int] =
    val pages = scala.collection.mutable.HashMap.empty[NodeId, Int]
    layout.pages.foreach(page =>
      page.fragments.foreach(f => if !pages.contains(f.block) then pages(f.block) = page.index)
    )
    pages.toMap

  private lazy val sectionPages: Map[Int, Int] =
    layout.pages.groupBy(_.section).view.mapValues(_.length).toMap

  /** How a page's number is written: in its section's format ("iv", "12"). */
  def labelOf(page: Int): Option[String] =
    layout.pages.lift(page).map(p => NumberLabels.number(p.number, p.format))

  /** The page a node is on: that of the block of the body or of a note it is in, the first one
    * where the block is divided.
    */
  def pageOf(node: NodeId): Option[Int] =
    var current = Option(node)
    var found   = Option.empty[Int]
    while found.isEmpty && current.nonEmpty do
      found = firstPage.get(current.get)
      current = if found.isEmpty then document.parentOf(current.get) else None
    found

  /** The context of a field on a page: of the page `page`, or with no page where it is `None`. */
  def contextOn(
      page: Option[Int],
      language: String = "en",
      now: Option[DateParts] = None
  ): FieldContext =
    FieldContext(
      page = page.flatMap(labelOf),
      pageCount = Some(layout.pages.length),
      sectionPages = page.flatMap(layout.pages.lift).map(p => sectionPages.getOrElse(p.section, 0)),
      pageOf = target => pageOf(target).flatMap(labelOf),
      styleRef = page.map(index => (style: StyleId) => runningTitle(index, style)),
      now = now,
      language = language
    )

  /** The context of a field of the body or of a note: on the page its block begins on. A field of a
    * header or footer has its page from the page that shows it ([[contextOn]]).
    */
  def contextOf(
      field: NodeId,
      language: String = "en",
      now: Option[DateParts] = None
  ): FieldContext =
    contextOn(pageOf(field), language, now)

  /** Whether a node stands in a header or a footer. */
  def inHeaderOrFooter(node: NodeId): Boolean =
    document.node(Flow.storyOf(document, node)).exists(_.isInstanceOf[HeaderFooterNode])

  /** Word's running title (`STYLEREF`): the first paragraph in the style on the page, else the last
    * one before it.
    */
  def runningTitle(page: Int, style: StyleId): Option[String] =
    layout.pages.lift(page).flatMap { shown =>
      val blocks = shown.fragments.map(_.block).distinct
      blocks
        .flatMap(block => inStyle(block, style))
        .headOption
        .orElse(blocks.headOption.flatMap(first => FieldValues.styleBefore(document, first, style)))
    }

  private def inStyle(block: NodeId, style: StyleId): Option[String] =
    document.node(block).collect {
      case paragraph: ParagraphNode
          if paragraph.format.get(ParagraphStyle).exists(_.style == style) =>
        FieldValues.textOf(document, block)
      case heading: HeadingNode if heading.format.get(ParagraphStyle).exists(_.style == style) =>
        FieldValues.textOf(document, block)
    }
