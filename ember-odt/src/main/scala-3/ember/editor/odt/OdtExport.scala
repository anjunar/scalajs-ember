package ember.editor.odt

import ember.editor.code.CodeBlockNode
import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.document.{ForeignBlockNode, ForeignInlineNode, PictureCrop, PictureRotation, Pictures}
import ember.editor.field.{FieldContext, FieldKind, FieldNode, MailMergeNode, TocEntries, TocNode}
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference}
import ember.editor.link.LinkNode
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering, ListNumberings}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.review.*
import ember.editor.richtext.{BreakKind, BreakNode, HeadingNode, ParagraphNode, ThematicBreakNode}
import ember.editor.section.*
import ember.editor.table.{ColumnAlignment, ColumnSpan, CoveredType, RowSpan, TableCellNode, TableNode, TablePlaces, TableRowNode}

import scala.collection.mutable
import scala.concurrent.{ExecutionContext, Future}

/** An OpenDocument text file, and what the export could not say in it. */
final case class OdtExported(bytes: Array[Byte], losses: Vector[DocxLoss])

/** An Ember document of the Word profile to OpenDocument text, ODT (docs/WORD-LEVEL-PLAN.md, 5.13):
  * what LibreOffice and other word processors open.
  *
  * The text, its paragraph and character styles and its direct formatting, lists with their
  * numbering, tables, inline pictures, links, footnotes and endnotes, fields of pages and of the
  * document, a table of contents, every section's page as a page style with its headers and
  * footers, and the metadata. What OpenDocument cannot say or Ember does not map is in the losses:
  * DOCX's own markup kept by its import, comments and tracked changes (the text is written as it
  * reads with every change accepted), and the rest that section 5.13 lists. The package goes
  * through the ZIP and XML layer of `ember-docx` and its limits; the errors are that layer's.
  */
object OdtExport:

  /** Writes `document`; `media` gives the bytes of its pictures. A picture whose bytes the store
    * does not have is left out and reported.
    */
  def write(
      document: DocumentRead,
      media: DocxMediaStore,
      limits: DocxLimits = DocxLimits.default
  )(using ExecutionContext): Future[Either[DocxError, OdtExported]] =
    val sources = document.nodes.collect { case image: ImageNode => image.source }.toVector.distinct
    Future
      .traverse(sources)(source => media.load(source).map(source -> _))
      .flatMap { found =>
        val writer = new Writer(
          document,
          found.collect { case (source, Some(bytes)) =>
            source -> bytes
          }.toMap
        )
        val items = writer.items
        ZipWriter.write(items).map(_.map(bytes => OdtExported(bytes, writer.losses.result)))
      }

  import Odf.*

  /** The automatic styles of one file, each written once and named by its family's letters. */
  private final class AutoStyles(prefix: String):
    private val known   = mutable.LinkedHashMap.empty[XElem, String]
    private val counts  = mutable.HashMap.empty[String, Int]
    private val written = Vector.newBuilder[XElem]

    /** The name of a style with this body, which has no name yet. */
    def name(letters: String, body: XElem): String =
      known.getOrElseUpdate(
        body, {
          val count = counts.getOrElse(letters, 0) + 1
          counts(letters) = count
          val name = s"$prefix$letters$count"
          written += body.withAttribute(style("name"), name)
          name
        }
      )

    /** Adds a style whose name the caller chose. */
    def add(body: XElem): Unit = written += body

    def elements: Vector[XElem] = written.result()

  /** Where blocks are written: the body, a header or footer, a note, a cell. */
  private final class Story(val styles: AutoStyles, val body: Boolean)

  /** The space before the next character: whether a space there would follow white space, which
    * OpenDocument collapses, so that the export writes it as `text:s`.
    */
  private final class Spaces(var after: Boolean = true)

  /** Content of a paragraph before its pieces are cut at page and column breaks. */
  private enum Piece:
    case Node(node: XNode)
    case Cut(kind: BreakKind)

  private final class Writer(document: DocumentRead, loaded: Map[MediaReference, Array[Byte]]):

    val losses = new DocxLoss.Report

    private def lose(kind: DocxLossKind, what: String): Unit = losses.add(kind, what)

    private val sheet            = StyleSheet.of(document)
    private val catalog          = NumberingCatalog.of(document)
    private val resolver         = new FormatResolver(sheet, catalog)
    private val sections         = Sections.of(document)
    private val oddEven          = HeaderFooters.oddEven(document)
    private val content          = new AutoStyles("")
    private val inStyles         = new AutoStyles("M")
    private val fonts            = mutable.LinkedHashSet.empty[String]
    private val pictures         = mutable.LinkedHashMap.empty[MediaReference, (String, String)]
    private val sequences        = mutable.LinkedHashSet.empty[String]
    private val notes            = mutable.HashMap.empty[NoteKind, Int]
    private val listStyles       = mutable.LinkedHashMap.empty[NumberingId, (String, XElem)]
    private var frames           = 0
    private var tocs             = 0
    private val defaultParagraph = sheet.default(StyleKind.Paragraph).map(_.styleId)

    /** The page style the next block of the body begins, with the number its pages start at. */
    private var pendingMaster: Option[(String, Option[Int])] = None

    /** A break that ended the paragraph before, which the next paragraph begins with (D-WL250). */
    private var carriedBreak: Option[BreakKind] = None

    /** The paragraph being written in a table cell, as the resolver sees it with its place in the
      * table and without: OpenDocument has no table styles, so what the table style gives its text
      * is written on the text (D-WL256).
      */
    private var inCell: Option[(ParagraphInput, ParagraphInput)] = None

    /** Whether the blocks being written are a cell's own, not those of a note or text box in it. */
    private var cellNow = false

    private def outsideCells[A](write: => A): A =
      val outer = cellNow
      cellNow = false
      try write
      finally cellNow = outer

    /** What a table style gives a run of the paragraph being written, beyond what the paragraph's
      * own levels give it: the marks it adds and an off for each it takes away.
      */
    private def tableMarks(marks: MarkSet): Vector[TextMark] =
      inCell.toVector.flatMap { (placed, plain) =>
        val run     = RunInput(marks)
        val withIt  = resolver.run(placed, run).marks
        val without = resolver.run(plain, run).marks
        withIt.marks.filterNot(mark => without.get(mark.markId).contains(mark)) ++
          without.marks
            .filterNot(mark => withIt.contains(mark.markId))
            .map(mark => MarkOff(mark.markId))
      }

    /** What a table style gives the paragraph being written, beyond its own levels. */
    private def tableBlock: Vector[FormatProperty] =
      inCell.toVector.flatMap { (placed, plain) =>
        val withIt  = resolver.paragraph(placed).format.properties
        val without =
          resolver.paragraph(plain).format.properties.map(found => found.propertyId -> found).toMap
        withIt.filterNot(found => without.get(found.propertyId).contains(found))
      }

    private val fontRecorder: String => Unit = name => fonts += name

    // Word's "Normal" and headings under the names LibreOffice gives its own, where the document has
    // no style of that name (D-WL254).
    private def taken(name: String): Boolean =
      StyleId.parse(name).exists(id => sheet.style(id).nonEmpty)

    private def named(id: StyleId): String =
      if defaultParagraph.contains(id) && !taken(Standard) then Standard
      else
        (1 to 9).find(level => DefaultTemplate.heading(level) == id) match
          case Some(level) if !taken(heading(level)) => heading(level)
          case _                                     => styleName(id)

    // -----------------------------------------------------------------------------------------
    // The package
    // -----------------------------------------------------------------------------------------

    def items: Vector[ZipItem] =
      // The styles first: the master pages' headers and footers take automatic styles of
      // styles.xml, the body those of content.xml.
      val named   = namedStyles
      val masters = masterPages
      sections.headOption.foreach(first =>
        first.setup.numbering.start.foreach(start =>
          pendingMaster = Some(("Standard", Some(start)))
        )
      )
      val body         = bodyContent
      val stylesXml    = stylesDocument(named, masters)
      val contentXml   = contentDocument(body)
      val pictureItems = pictures.toVector.map { case (source, (path, _)) =>
        ZipItem(path, loaded(source), compress = false)
      }
      Vector(
        ZipItem("mimetype", Utf8.encode(TextType), compress = false),
        ZipItem("content.xml", Utf8.encode(XmlWriter.write(contentXml))),
        ZipItem("styles.xml", Utf8.encode(XmlWriter.write(stylesXml))),
        ZipItem("meta.xml", Utf8.encode(XmlWriter.write(metaDocument))),
        ZipItem("settings.xml", Utf8.encode(XmlWriter.write(settingsDocument)))
      ) ++ pictureItems :+
        ZipItem("META-INF/manifest.xml", Utf8.encode(XmlWriter.write(manifestDocument)))

    private def root(name: XName, children: XElem*): XElem =
      XElem(
        name,
        Vector(XAttr(office("version"), Version)),
        children.toVector,
        declared = prefixes
      )

    private def fontDecls: XElem =
      element(office("font-face-decls"))(fonts.toVector.map { name =>
        val family = if name.exists(c => c == ' ' || c == ',') then s"'$name'" else name
        element(style("font-face"), style("name") -> name, svg("font-family") -> family)()
      }*)

    private def contentDocument(body: Vector[XElem]): XElem =
      val tracking = Option.when(TrackChangesNode.isOn(document))(
        element(text("tracked-changes"), text("track-changes") -> "true")()
      )
      val declarations = Option.when(sequences.nonEmpty)(
        element(text("sequence-decls"))(
          sequences.toVector.map(name =>
            element(
              text("sequence-decl"),
              text("display-outline-level") -> "0",
              text("name")                  -> name
            )()
          )*
        )
      )
      root(
        office("document-content"),
        fontDecls,
        element(office("automatic-styles"))(content.elements*),
        element(office("body"))(
          element(office("text"))((tracking.toVector ++ declarations ++ body)*)
        )
      )

    private def stylesDocument(named: Vector[XElem], masters: Vector[(XElem, XElem)]): XElem =
      root(
        office("document-styles"),
        fontDecls,
        element(office("styles"))(
          (named ++ Odf.frameStyles ++ listStyles.values.map(_._2) ++ lineNumbering)*
        ),
        element(office("automatic-styles"))((masters.map(_._1) ++ inStyles.elements)*),
        element(office("master-styles"))(masters.map(_._2)*)
      )

    private def metaDocument: XElem =
      val data   = MetadataNode.of(document)
      val fields = data.toVector.flatMap { found =>
        def item(name: XName, value: String) =
          Option.when(value.nonEmpty)(element(name)(textNode(value)))
        def user(name: String, value: String) =
          Option.when(value.nonEmpty)(
            element(meta("user-defined"), meta("name") -> name)(textNode(value))
          )
        Vector(
          item(dc("title"), found.title),
          item(dc("subject"), found.subject),
          item(dc("description"), found.description),
          item(meta("initial-creator"), found.creator),
          item(dc("creator"), found.creator),
          user("Category", found.category),
          user("Status", found.status),
          user("Company", found.company),
          user("Manager", found.manager)
        ).flatten ++ found.keywords
          .split("[,;]")
          .toVector
          .map(_.trim)
          .filter(_.nonEmpty)
          .map(keyword => element(meta("keyword"))(textNode(keyword)))
      }
      root(
        office("document-meta"),
        element(office("meta"))((element(meta("generator"))(textNode("Ember")) +: fields)*)
      )

    /** Tab stops are measured from the margin, as Ember measures them (D-WL249). */
    private def settingsDocument: XElem =
      root(
        office("document-settings"),
        element(office("settings"))(
          element(config("config-item-set"), config("name") -> "ooo:configuration-settings")(
            element(
              config("config-item"),
              config("name") -> "TabsRelativeToIndent",
              config("type") -> "boolean"
            )(textNode("false"))
          )
        )
      )

    private def manifestDocument: XElem =
      def entry(path: String, kind: String) =
        element(
          manifest("file-entry"),
          manifest("full-path")  -> path,
          manifest("media-type") -> kind
        )()
      XElem(
        manifest("manifest"),
        Vector(XAttr(manifest("version"), Version)),
        (element(
          manifest("file-entry"),
          manifest("full-path")  -> "/",
          manifest("version")    -> Version,
          manifest("media-type") -> TextType
        )() +: (Vector("content.xml", "styles.xml", "meta.xml", "settings.xml")
          .map(entry(_, "text/xml")) ++
          pictures.values.toVector.map((path, kind) => entry(path, kind)))),
        declared = Vector("manifest" -> Manifest)
      )

    // -----------------------------------------------------------------------------------------
    // Named styles
    // -----------------------------------------------------------------------------------------

    private def isCarrier(id: PropertyId): Boolean = id.value.startsWith("ember.docx.")

    private def paragraphChildren(
        block: FormatSet,
        marks: MarkSet,
        extra: OdtProps.Attributes = Vector.empty,
        runExtra: OdtProps.Attributes = Vector.empty
    ): Vector[XElem] =
      val own       = block.properties.filterNot(property => isCarrier(property.propertyId))
      val paragraph = OdtProps.paragraphAttributes(own) ++ extra
      val tabs      = block.get(TabStops).flatMap(OdtProps.tabStops)
      val hyphenate =
        block.get(SuppressHyphenation).map(found => fo("hyphenate") -> (!found.on).toString)
      val lines =
        block.get(SuppressLineNumbers).map(found => text("number-lines") -> (!found.on).toString)
      val runs = OdtProps.textAttributes(marks, fontRecorder) ++ hyphenate ++ runExtra
      Vector(
        Option.when(paragraph.nonEmpty || tabs.nonEmpty || lines.nonEmpty)(
          element(style("paragraph-properties"), (paragraph ++ lines)*)(tabs.toVector*)
        ),
        Option.when(runs.nonEmpty)(element(style("text-properties"), runs*)())
      ).flatten

    private def reportBlock(properties: Vector[FormatProperty]): Unit =
      properties.foreach { property =>
        if isCarrier(property.propertyId) then
          lose(DocxLossKind.PreservedOnly, "what DOCX's import kept of the file")
        else if ReviewProperties.ids(property.propertyId) then
          lose(DocxLossKind.DroppedProperty, "a tracked change of a paragraph, written as accepted")
        else
          property match
            case _: SuppressLineNumbers | _: OutlineLevel | _: Numbering | _: NumberingRestart => ()
            case other if OdtProps.paragraphUnmapped(other)                                    =>
              lose(DocxLossKind.DroppedProperty, other.propertyId.value)
            case _ => ()
      }

    private def reportMarks(marks: MarkSet): Unit =
      marks.marks.foreach { mark =>
        if mark.markId.value.startsWith("ember.docx.") then
          lose(DocxLossKind.PreservedOnly, "what DOCX's import kept of the file")
        else if ReviewMarks.ids(mark.markId) then ()
        else if !OdtProps.textMapped(mark) then
          lose(DocxLossKind.DroppedProperty, mark.markId.value)
      }

    private def namedStyles: Vector[XElem] =
      val defaults = element(style("default-style"), style("family") -> "paragraph")(
        paragraphChildren(
          sheet.defaults.block,
          sheet.defaults.marks,
          // Ember's default tab stops stand every half inch, as Word's (TabLayout.DefaultInterval).
          Vector(style("tab-stop-distance") -> length(TabLayout.DefaultInterval)),
          hyphenationDefault
        )*
      )
      val styles = sheet.styles.flatMap { node =>
        val family = node.kind match
          case StyleKind.Paragraph => Some("paragraph")
          case StyleKind.Character => Some("text")
          case _                   =>
            // The template's own table styles come back with the import (D-WL254).
            if !DefaultTemplate.styles.exists(found => found.copy(id = node.id) == node) then
              lose(
                DocxLossKind.DroppedProperty,
                "a table or list style, written on its tables and lists"
              )
            None
        family.map { found =>
          reportBlock(node.format.block.properties)
          reportMarks(node.format.marks)
          if node.format.block.get(Numbering).nonEmpty then
            lose(DocxLossKind.DroppedProperty, "the numbering of a paragraph style")
          val basedOn =
            node.basedOn.filter(id => sheet.style(id).exists(parent => parent.kind == node.kind))
          val next = node.next.filter(id => sheet.style(id).exists(_.kind == StyleKind.Paragraph))
          element(
            style("style"),
            style("name")         -> named(node.styleId),
            style("display-name") -> (if node.name.nonEmpty && node.name != named(node.styleId) then
                                        node.name
                                      else ""),
            style("family")            -> found,
            style("parent-style-name") -> basedOn.fold("")(named),
            style("next-style-name") -> (if found == "paragraph" then next.fold("")(named) else ""),
            style("default-outline-level") -> node.format.block
              .get(OutlineLevel)
              .fold("")(_.level.toString)
          )(
            (if found == "paragraph" then paragraphChildren(node.format.block, node.format.marks)
             else
               val runs = OdtProps.textAttributes(node.format.marks, fontRecorder)
               Option.when(runs.nonEmpty)(element(style("text-properties"), runs*)()).toVector
            ) *
          )
        }
      }
      defaults +: styles

    /** Automatic hyphenation of the document, where the first section says so (WL9). */
    private def hyphenationDefault: OdtProps.Attributes =
      FirstSectionNode
        .of(document)
        .flatMap(_.setup.get(Hyphenation))
        .filter(_.auto)
        .toVector
        .map(_ => fo("hyphenate") -> "true")

    /** OpenDocument numbers the lines of the whole document as one: the first section that numbers
      * them gives the numbering, and a section that differs is reported (WL9).
      */
    private def lineNumbering: Vector[XElem] =
      val numbered = sections.flatMap(section =>
        section.node
          .flatMap(document.node)
          .collect { case setup: SectionSetupNode => setup.setup }
          .flatMap(_.get(LineNumbering))
      )
      numbered.find(_.countBy > 0).toVector.map { found =>
        if numbered.distinct.length > 1 then
          lose(DocxLossKind.DroppedProperty, "line numbers that differ from section to section")
        if found.start != 1 then lose(DocxLossKind.DroppedProperty, "the first line number")
        element(
          text("linenumbering-configuration"),
          text("number-lines") -> "true",
          text("increment")    -> found.countBy.toString,
          text("offset")       -> length(found.distance.getOrElse(LineNumbering.AutomaticDistance)),
          text("restart-on-page") -> (found.restart == LineNumberRestart.EachPage).toString,
          style("num-format")     -> "1",
          text("number-position") -> "left"
        )()
      }

    // -----------------------------------------------------------------------------------------
    // Page styles
    // -----------------------------------------------------------------------------------------

    private def masterName(index: Int): String =
      if index == 0 then "Standard" else s"Section_$index"

    private def masterPages: Vector[(XElem, XElem)] =
      sections.map { section =>
        val index                                                       = section.index
        val setup                                                       = section.setup
        def story(role: HeaderFooterRole, variant: HeaderFooterVariant) =
          HeaderFooters.storyOf(document, sections, index, role, variant)
        val candidates = Vector(
          (HeaderFooterRole.Header, HeaderFooterVariant.Default, "header"),
          (HeaderFooterRole.Header, HeaderFooterVariant.Even, "header-left"),
          (HeaderFooterRole.Header, HeaderFooterVariant.First, "header-first"),
          (HeaderFooterRole.Footer, HeaderFooterVariant.Default, "footer"),
          (HeaderFooterRole.Footer, HeaderFooterVariant.Even, "footer-left"),
          (HeaderFooterRole.Footer, HeaderFooterVariant.First, "footer-first")
        ).map { (role, variant, local) =>
          val wanted = variant match
            case HeaderFooterVariant.Default => true
            case HeaderFooterVariant.Even    => oddEven
            case HeaderFooterVariant.First   => setup.titlePage
          (role, variant, local, Option.when(wanted)(story(role, variant)))
        }
        val stories = candidates.flatMap { (role, variant, local, wanted) =>
          // A role that some page shows has all its bands, an empty one where a page shows none, as in
          // Word: OpenDocument shows the plain band where a left or first one is missing.
          val shown =
            candidates.exists((other, _, _, found) => other == role && found.exists(_.nonEmpty))
          Option.when(shown && wanted.nonEmpty)(
            role -> element(style(local))(
              wanted.flatten.toVector.flatMap(node =>
                blocks(node.children, new Story(inStyles, body = false))
              )*
            )
          )
        }
        val header  = stories.exists((role, _) => role == HeaderFooterRole.Header)
        val footer  = stories.exists((role, _) => role == HeaderFooterRole.Footer)
        val margins = setup.margins
        if margins.gutter.toEmu != 0 then lose(DocxLossKind.DroppedProperty, "a gutter")
        if setup.verticalAlign != PageAlign.Top then
          lose(DocxLossKind.DroppedProperty, "the vertical alignment of a page")
        val columns       = setup.columns
        val columnElement = Option.when(columns.count > 1)(
          element(
            style("columns"),
            fo("column-count") -> columns.count.toString,
            fo("column-gap")   -> length(columns.space)
          )(
            (Option
              .when(columns.separator)(
                element(
                  style("column-sep"),
                  style("width")  -> "0.5pt",
                  style("color")  -> "#000000",
                  style("height") -> "100%"
                )()
              )
              .toVector ++ Option
              .when(!columns.equal)(columns.widths.zipWithIndex.map { (width, at) =>
                val space = columns.spaces.lift(at).getOrElse(Length.zero)
                element(
                  style("column"),
                  style("rel-width") -> s"${math.max(1, width.toEmu / 635)}*",
                  fo("start-indent") -> "0cm",
                  fo("end-indent")   -> length(space)
                )()
              })
              .getOrElse(Vector.empty))*
          )
        )
        val numberFormat = setup.numbering.format match
          case NumberFormat.LowerRoman  => "i"
          case NumberFormat.UpperRoman  => "I"
          case NumberFormat.LowerLetter => "a"
          case NumberFormat.UpperLetter => "A"
          case _                        => "1"
        def band(local: String, distance: Length, edge: Length, below: Boolean) =
          element(style(local))(
            element(
              style("header-footer-properties"),
              fo("min-height") -> length(
                Length.emu(math.max(0, (edge - distance).toEmu))
              ),
              (if below then fo("margin-bottom") else fo("margin-top")) -> "0cm",
              style("dynamic-spacing")                                  -> "false"
            )()
          )
        val layoutName = s"pm${index + 1}"
        val layout     = element(style("page-layout"), style("name") -> layoutName)(
          (Vector(
            element(
              style("page-layout-properties"),
              fo("page-width")           -> length(setup.size.width),
              fo("page-height")          -> length(setup.size.height),
              style("print-orientation") -> (if setup.size.landscape then "landscape"
                                             else "portrait"),
              style("num-format")   -> numberFormat,
              fo("margin-top")      -> length(if header then margins.header else margins.top),
              fo("margin-bottom")   -> length(if footer then margins.footer else margins.bottom),
              fo("margin-left")     -> length(margins.start),
              fo("margin-right")    -> length(margins.end),
              style("writing-mode") -> "lr-tb"
            )(columnElement.toVector*)
          ) ++ Option.when(header)(
            band("header-style", margins.header, margins.top, below = true)
          ) ++
            Option.when(footer)(
              band("footer-style", margins.footer, margins.bottom, below = false)
            ))*
        )
        val master = element(
          style("master-page"),
          style("name")             -> masterName(index),
          style("page-layout-name") -> layoutName
        )(stories.map(_._2)*)
        (layout, master)
      }

    // -----------------------------------------------------------------------------------------
    // The body
    // -----------------------------------------------------------------------------------------

    private def bodyContent: Vector[XElem] =
      val story = new Story(content, body = true)
      val out   = Vector.newBuilder[XElem]
      reportHead()
      sections.foreach { section =>
        if section.index > 0 then
          section.start match
            case SectionStart.Continuous | SectionStart.NextColumn =>
              lose(DocxLossKind.DroppedProperty, "a section that begins without a new page")
            case SectionStart.OddPage | SectionStart.EvenPage =>
              lose(DocxLossKind.DroppedProperty, "a section that begins on an odd or an even page")
            case SectionStart.NextPage => ()
          pendingMaster = Some((masterName(section.index), section.setup.numbering.start))
        out ++= blocks(section.blocks, story)
      }
      // A page style no block took: an empty last paragraph begins it.
      pendingMaster.foreach { _ =>
        out += element(text("p"), text("style-name") -> masterParagraph(None, story))()
      }
      out.result()

    private def reportHead(): Unit =
      if CommentsNode.threads(document).nonEmpty then lose(DocxLossKind.DroppedContent, "comments")
      if ProtectionNode.of(document).nonEmpty then
        lose(DocxLossKind.DroppedProperty, "the protection of the document")
      if PreservedPartNode.all(document).exists(!_.merged) then
        lose(DocxLossKind.DroppedPart, "the parts DOCX's import kept of the file")
      if document.nodes.exists(_.isInstanceOf[MailMergeNode]) then
        lose(DocxLossKind.DroppedContent, "the recipients of a mail merge")

    /** The style of a paragraph that begins the pending page style and takes nothing else. */
    private def masterParagraph(parent: Option[StyleId], story: Story): String =
      val (master, start) = pendingMaster.get
      pendingMaster = None
      story.styles.name(
        "P",
        element(
          style("style"),
          style("family")            -> "paragraph",
          style("parent-style-name") -> parent.orElse(defaultParagraph).fold("")(named),
          style("master-page-name")  -> master
        )(
          element(
            style("paragraph-properties"),
            style("page-number") -> start.fold("auto")(_.toString)
          )()
        )
      )

    private def blocks(
        ids: Vector[NodeId],
        story: Story,
        align: Option[Align] = None
    ): Vector[XElem] =
      val nodes = ids.flatMap(document.node)
      nodes.zipWithIndex.flatMap { (node, index) =>
        val beforeParagraph = nodes.lift(index + 1).exists {
          case _: ParagraphNode | _: HeadingNode => true
          case _                                 => false
        }
        block(node, story, align, beforeParagraph)
      }

    private def block(
        node: EditorNode,
        story: Story,
        align: Option[Align],
        beforeParagraph: Boolean = false
    ): Vector[XElem] =
      node match
        case paragraph: ParagraphNode =>
          this.paragraph(paragraph, None, story, align, beforeParagraph)
        case heading: HeadingNode =>
          this.paragraph(heading, Some(heading.level.level), story, align, beforeParagraph)
        case list: ListNode          => Vector(this.list(list, story, outer = None))
        case table: TableNode        => Vector(tableElement(table, story))
        case rule: ThematicBreakNode =>
          val line = Border(
            BorderStyle.Single,
            Length.emu(Length.PerPoint * 3 / 4),
            Color.Auto,
            Length.points(1)
          )
          this.paragraph(
            ParagraphNode(rule.id, Vector.empty, rule.format + BorderBottom(line)),
            None,
            story,
            align
          )
        case code: CodeBlockNode =>
          lose(DocxLossKind.DroppedProperty, "a code block, written as a paragraph")
          this.paragraph(ParagraphNode(code.id, code.children), None, story, align)
        case toc: TocNode              => Vector(tableOfContents(toc, story))
        case _: SectionNode            => Vector.empty
        case foreign: ForeignBlockNode =>
          lose(DocxLossKind.DroppedContent, s"a foreign object of ${foreign.payload.format}")
          Vector.empty
        case other: ElementNode =>
          lose(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
          blocks(other.children, story, align)
        case other =>
          lose(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
          Vector.empty

    /** A paragraph or a heading; a page or column break in it begins a new one there, as
      * OpenDocument has no break inside a paragraph. A break that ends it goes to the paragraph
      * after it where there is one, as LibreOffice writes it, and does not leave an empty one
      * (D-WL250).
      */
    private def paragraph(
        node: ElementNode & FormattedNode,
        level: Option[Int],
        story: Story,
        align: Option[Align],
        beforeParagraph: Boolean = false
    ): Vector[XElem] =
      val carried = carriedBreak
      carriedBreak = None
      if ReviewProperties.paragraphDeleted(node.format).nonEmpty && node.children.isEmpty then
        lose(DocxLossKind.DroppedProperty, "a tracked change of a paragraph, written as accepted")
      val styleKey = ParagraphStyles.of(node, sheet)
      val own      = node.format.properties.filterNot(property =>
        property.propertyId == ParagraphStyle.propertyId || isCarrier(property.propertyId) ||
          ReviewProperties.ids(
            property.propertyId
          ) || property.propertyId == Numbering.propertyId ||
          property.propertyId == NumberingRestart.propertyId || property.propertyId == OutlineLevel.propertyId
      )
      reportBlock(node.format.properties)
      if level.isEmpty && node.format.get(OutlineLevel).nonEmpty then
        lose(DocxLossKind.DroppedProperty, "the outline level of a paragraph")
      if node.format.get(Numbering).nonEmpty then
        lose(DocxLossKind.DroppedProperty, "a numbered paragraph outside a list")
      // Tab stops of a paragraph's own replace its style's in OpenDocument: the paragraph writes
      // what both give (5.3.2).
      val tabs = node.format
        .get(TabStops)
        .flatMap(_ =>
          resolver
            .paragraph(ParagraphInput(FormatSet.from(node.format.properties)))
            .format
            .get(TabStops)
        )
      val outer = inCell
      inCell = Option.when(cellNow)(TablePlaces.placeOf(document, node.id)).flatten.map { place =>
        val input = styleKey.fold(node.format)(key => node.format + ParagraphStyle(key))
        (ParagraphInput(input, Some(place)), ParagraphInput(input))
      }
      val base = own.filterNot(_.propertyId == TabStops.propertyId) ++ tabs ++
        align.filter(_ => node.format.get(Alignment).isEmpty).map(Alignment(_))
      val direct = FormatSet.from(
        base ++ tableBlock.filterNot(found => base.exists(_.propertyId == found.propertyId))
      )
      val pieces = inlines(node.children, story, new Spaces())
      inCell = outer
      val all = cut(pieces) match
        case first +: rest => (first._1, first._2.orElse(carried)) +: rest
        case none          => none
      val trailing = all.lastOption.filter((content, before) =>
        all.length > 1 && content.isEmpty && before.nonEmpty
      )
      val segments = if beforeParagraph && trailing.nonEmpty then all.init else all
      if beforeParagraph then carriedBreak = trailing.flatMap(_._2)
      segments.zipWithIndex.map { case ((content, before), index) =>
        val breakBefore = before.map {
          case BreakKind.Column => fo("break-before") -> "column"
          case _                => fo("break-before") -> "page"
        }
        val master = if story.body && index == 0 then pendingMaster else None
        if master.nonEmpty then pendingMaster = None
        val name =
          if direct.isEmpty && breakBefore.isEmpty && master.isEmpty then styleKey.fold("")(named)
          else
            story.styles.name(
              "P",
              element(
                style("style"),
                style("family")            -> "paragraph",
                style("parent-style-name") -> styleKey.fold("")(named),
                style("master-page-name")  -> master.fold("")(_._1)
              )(
                paragraphChildren(
                  direct,
                  MarkSet.empty,
                  breakBefore.toVector ++ master.toVector.map(found =>
                    style("page-number") -> found._2.fold("auto")(_.toString)
                  )
                )*
              )
            )
        level match
          case Some(found) =>
            element(text("h"), text("style-name") -> name, text("outline-level") -> found.toString)(
              content*
            )
          case None => element(text("p"), text("style-name") -> name)(content*)
      }

    /** The pieces of a paragraph between its page and column breaks, each with the break before it.
      */
    private def cut(pieces: Vector[Piece]): Vector[(Vector[XNode], Option[BreakKind])] =
      val out     = Vector.newBuilder[(Vector[XNode], Option[BreakKind])]
      var current = Vector.newBuilder[XNode]
      var before  = Option.empty[BreakKind]
      pieces.foreach {
        case Piece.Node(node) => current += node
        case Piece.Cut(kind)  =>
          out += ((current.result(), before))
          current = Vector.newBuilder[XNode]
          before = Some(kind)
      }
      out += ((current.result(), before))
      out.result()

    // -----------------------------------------------------------------------------------------
    // Inline content
    // -----------------------------------------------------------------------------------------

    /** The marks of a run that its span's style says, and the style. */
    private def spanStyle(own: MarkSet, story: Story): Option[String] =
      reportMarks(own)
      val marks     = tableMarks(own).foldLeft(own)(_ + _)
      val character =
        marks.get(CharacterStyle.markId).collect { case found: CharacterStyle => found.style }
      val direct = MarkSet.from(
        marks.marks.filter(mark =>
          mark.markId != CharacterStyle.markId && !ReviewMarks.ids(mark.markId) &&
            !mark.markId.value.startsWith("ember.docx.")
        )
      )
      val attributes = OdtProps.textAttributes(direct, fontRecorder)
      if attributes.isEmpty then character.map(named)
      else
        Some(
          story.styles.name(
            "T",
            element(
              style("style"),
              style("family")            -> "text",
              style("parent-style-name") -> character.fold("")(named)
            )(element(style("text-properties"), attributes*)())
          )
        )

    private def span(style: Option[String], nodes: Vector[XNode]): Vector[XNode] =
      style.fold(nodes)(name =>
        if nodes.isEmpty then nodes
        else Vector(element(text("span"), text("style-name") -> name)(nodes*))
      )

    /** Text with OpenDocument's spaces, tabs and line ends: a space that follows white space, and
      * one at the end of a run, is `text:s`, which nothing collapses.
      */
    private def characters(value: String, spaces: Spaces): Vector[XNode] =
      val out           = Vector.newBuilder[XNode]
      val buffer        = new java.lang.StringBuilder
      def flush(): Unit =
        if buffer.length > 0 then
          out += XText(buffer.toString)
          buffer.setLength(0)
      def spacesElement(count: Int): XElem =
        element(text("s"), text("c") -> (if count > 1 then count.toString else ""))()
      var at = 0
      while at < value.length do
        val c = value.charAt(at)
        if c == ' ' then
          var count = 0
          while at < value.length && value.charAt(at) == ' ' do
            count += 1
            at += 1
          val atEnd = at == value.length
          if spaces.after || atEnd then
            flush()
            out += spacesElement(count)
          else
            buffer.append(' ')
            if count > 1 then
              flush()
              out += spacesElement(count - 1)
          spaces.after = true
        else if c == '\t' then
          flush()
          out += element(text("tab"))()
          spaces.after = true
          at += 1
        else if c == '\n' || c == '\r' then
          flush()
          out += element(text("line-break"))()
          spaces.after = true
          at += 1
        else
          buffer.append(c)
          spaces.after = false
          at += 1
      flush()
      out.result()

    private def inlines(ids: Vector[NodeId], story: Story, spaces: Spaces): Vector[Piece] =
      val nodes = ids.flatMap(document.node)
      val out   = Vector.newBuilder[Piece]
      var at    = 0
      while at < nodes.length do
        nodes(at) match
          case first: TextNode =>
            // Runs of the same marks are one span.
            val run = Vector.newBuilder[TextNode]
            run += first
            at += 1
            while at < nodes.length && (nodes(at) match
                case next: TextNode => next.marks == first.marks
                case _              => false)
            do
              run += nodes(at).asInstanceOf[TextNode]
              at += 1
            if ReviewMarks.deleted(first.marks).nonEmpty then
              lose(DocxLossKind.DroppedContent, "a tracked deletion, written as accepted")
            else
              if ReviewMarks
                  .inserted(first.marks)
                  .nonEmpty || ReviewMarks.reformatted(first.marks).nonEmpty
              then lose(DocxLossKind.DroppedProperty, "a tracked change, written as accepted")
              val text = run.result().map(_.text).mkString
              span(spanStyle(first.marks, story), characters(text, spaces)).foreach(node =>
                out += Piece.Node(node)
              )
          case other =>
            out ++= inline(other, story, spaces)
            at += 1
      out.result()

    private def marked(node: EditorNode, story: Story, content: Vector[XNode]): Vector[Piece] =
      val marks = node match
        case found: MarkedNode => found.marks
        case _                 => MarkSet.empty
      if ReviewMarks.deleted(marks).nonEmpty then
        lose(DocxLossKind.DroppedContent, "a tracked deletion, written as accepted")
        Vector.empty
      else span(spanStyle(marks, story), content).map(Piece.Node(_))

    private def inline(node: EditorNode, story: Story, spaces: Spaces): Vector[Piece] =
      node match
        case break: BreakNode =>
          break.kind match
            case BreakKind.Page | BreakKind.Column =>
              spaces.after = true
              Vector(Piece.Cut(break.kind))
            case BreakKind.Soft => marked(break, story, characters(" ", spaces))
            case BreakKind.Hard =>
              spaces.after = true
              marked(break, story, Vector(element(text("line-break"))()))
        case link: LinkNode =>
          val inner = inlines(link.children, story, spaces).collect { case Piece.Node(found) =>
            found
          }
          Vector(
            Piece.Node(
              element(
                text("a"),
                xlink("type")   -> "simple",
                xlink("href")   -> link.url.value,
                office("title") -> link.title.getOrElse("")
              )(inner*)
            )
          )
        case image: ImageNode           => marked(image, story, picture(image, story))
        case note: NoteNode             => marked(note, story, Vector(this.note(note, story)))
        case field: FieldNode           => marked(field, story, this.field(field, spaces, story))
        case box: TextBoxNode           => Vector(Piece.Node(textBox(box, story)))
        case foreign: ForeignInlineNode =>
          lose(DocxLossKind.DroppedContent, s"a foreign object of ${foreign.payload.format}")
          Vector.empty
        case other: ElementNode =>
          lose(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
          inlines(other.children, story, spaces)
        case other =>
          lose(DocxLossKind.DroppedContent, other.getClass.getSimpleName)
          Vector.empty

    /** The style of an inline frame, on LibreOffice's graphic style for pictures or frame style for
      * text boxes: LibreOffice reads a picture whose style has neither as a drawing, not as a
      * picture of the text (D-WL251). A turned picture is such a drawing, as LibreOffice writes it
      * (WL11): a picture of the text is turned inside its frame and cut to it. A drawing's style
      * says that it has neither line nor fill.
      */
    private def frameStyle(
        story: Story,
        parent: Option[String],
        more: Vector[(XName, String)] = Vector.empty
    ): String =
      val drawing = Option.when(parent.isEmpty)(
        Vector(draw("stroke") -> "none", svg("stroke-width") -> "0cm", draw("fill") -> "none")
      )
      story.styles.name(
        if parent.isEmpty then "gr" else "fr",
        element(
          style("style"),
          (Vector(style("family") -> "graphic") ++
            parent.map(style("parent-style-name") -> _))*
        )(
          element(
            style("graphic-properties"),
            (drawing.getOrElse(Vector.empty) ++ Vector(
              style("vertical-pos") -> "top",
              style("vertical-rel") -> "baseline",
              fo("margin")          -> "0cm",
              fo("border")          -> "none",
              fo("padding")         -> "0cm"
            ) ++ more)*
          )()
        )
      )

    /** An inline picture as a frame anchored as a character (D-WL251). */
    private def picture(image: ImageNode, story: Story): Vector[XNode] =
      loaded.get(image.source) match
        case None =>
          lose(DocxLossKind.DroppedContent, "a picture whose bytes the media store does not have")
          Vector.empty
        case Some(bytes) =>
          if image.format.get(Floating).nonEmpty then
            lose(
              DocxLossKind.DroppedProperty,
              "the place of a floating picture, written in the line"
            )
          val kind      = Drawings.sniff(bytes).getOrElse("application/octet-stream")
          val (path, _) = pictures.getOrElseUpdate(
            image.source, {
              val extension = kind match
                case "image/png"  => "png"
                case "image/jpeg" => "jpg"
                case "image/gif"  => "gif"
                case "image/bmp"  => "bmp"
                case _            => "bin"
              (s"Pictures/${pictures.size + 1}.$extension", kind)
            }
          )
          val intrinsic = Drawings.intrinsic(bytes)
          val width     = image.width.map(_.value).orElse(intrinsic.map(_._1)).getOrElse(96)
          val height    = image.height.map(_.value).orElse(intrinsic.map(_._2)).getOrElse(96)
          frames += 1
          Vector(
            element(
              draw("frame"),
              (Vector(
                draw("style-name") -> frameStyle(
                  story,
                  Option.unless(image.format.get(PictureRotation).isDefined)(Odf.Graphics),
                  clip(image, intrinsic).toVector
                ),
                draw("name")        -> s"Picture_$frames",
                text("anchor-type") -> "as-char",
                svg("width")        -> length(Length.pixels(width)),
                svg("height")       -> length(Length.pixels(height)),
                draw("z-index")     -> "0"
              ) ++ turn(image, width, height))*
            )(
              (Vector(
                element(
                  draw("image"),
                  xlink("href")     -> path,
                  xlink("type")     -> "simple",
                  xlink("show")     -> "embed",
                  xlink("actuate")  -> "onLoad",
                  draw("mime-type") -> kind
                )()
              ) ++ image.title
                .filter(_.nonEmpty)
                .map(found => element(svg("title"))(textNode(found))) ++
                Option.when(image.alt.nonEmpty)(element(svg("desc"))(textNode(image.alt))))*
            )
          )

    /** A picture's crop as LibreOffice writes it (WL11): `fo:clip`, its sides in lengths of the
      * picture at 96 pixels to the inch. None where the bytes do not say the picture's size or the
      * crop leaves room beside it, which the export reports.
      */
    private def clip(image: ImageNode, intrinsic: Option[(Int, Int)]): Option[(XName, String)] =
      Pictures.crop(image).flatMap { crop =>
        val inward = Vector(crop.left, crop.top, crop.right, crop.bottom).forall(_ >= 0)
        intrinsic.filter(_ => inward) match
          case Some((across, down)) =>
            def side(share: Int, of: Int) =
              length(
                Length
                  .emu(math.round(share.toDouble / PictureCrop.Whole * of * Length.PerPixel).toInt)
              )
            Some(
              fo("clip") ->
                s"rect(${side(crop.top, down)}, ${side(crop.right, across)}, ${side(crop.bottom, down)}, ${side(crop.left, across)})"
            )
          case None =>
            lose(
              DocxLossKind.DroppedProperty,
              "the crop of a picture whose bytes do not say its size, or that leaves room beside it"
            )
            None
      }

    /** A picture's turn as LibreOffice writes it (WL11): `draw:transform`, the turn
      * counterclockwise in radians and the frame's corner where the turn takes it, from the corner
      * of the turned picture's bounds, which stand on the line's baseline.
      */
    private def turn(image: ImageNode, width: Int, height: Int): Vector[(XName, String)] =
      image.format.get(PictureRotation).toVector.map { rotation =>
        val radians         = math.toRadians(rotation.degrees)
        val (w, h)          = (width.toDouble * Length.PerPixel, height.toDouble * Length.PerPixel)
        val (cos, sin)      = (math.cos(radians), math.sin(radians))
        val (across, down)  = Pictures.turned(w, h, rotation.degrees)
        val x               = -w / 2 * cos + h / 2 * sin + across / 2
        val y               = -w / 2 * sin - h / 2 * cos + down / 2 - down
        def at(emu: Double) = length(Length.emu(math.round(emu).toInt))
        val angle           = BigDecimal(-radians).setScale(13, BigDecimal.RoundingMode.HALF_UP)
        draw("transform") ->
          s"rotate (${angle.bigDecimal.stripTrailingZeros.toPlainString}) translate (${at(x)} ${at(y)})"
      }

    private def textBox(box: TextBoxNode, story: Story): XElem =
      if box.format.get(Floating).nonEmpty then
        lose(DocxLossKind.DroppedProperty, "the place of a floating text box, written in the line")
      frames += 1
      element(
        draw("frame"),
        draw("style-name")  -> frameStyle(story, Some(Odf.Frame)),
        draw("name")        -> s"Frame_$frames",
        text("anchor-type") -> "as-char",
        svg("width")        -> length(box.width),
        svg("height")       -> length(box.height),
        draw("z-index")     -> "0"
      )(
        element(draw("text-box"))(
          outsideCells(blocks(box.children, new Story(story.styles, body = false)))*
        )
      )

    private def note(node: NoteNode, story: Story): XElem =
      val number = notes.getOrElse(node.kind, 0) + 1
      notes(node.kind) = number
      val (kind, prefix) = node.kind match
        case NoteKind.Footnote => ("footnote", "ftn")
        case NoteKind.Endnote  => ("endnote", "edn")
      element(text("note"), text("id") -> s"$prefix$number", text("note-class") -> kind)(
        element(text("note-citation"))(textNode(number.toString)),
        element(text("note-body"))(
          outsideCells(blocks(node.children, new Story(story.styles, body = false)))*
        )
      )

    /** A field as OpenDocument's field of the same meaning, else its text (D-WL252). */
    private def field(node: FieldNode, spaces: Spaces, story: Story): Vector[XNode] =
      def value = characters(node.cached, spaces)
      node.field match
        case FieldKind.PageNumber =>
          Vector(element(text("page-number"), text("select-page") -> "current")(value*))
        case FieldKind.PageCount         => Vector(element(text("page-count"))(value*))
        case FieldKind.DateTime(pattern) =>
          Vector(
            element(text("date"), style("data-style-name") -> dateStyle(pattern, story))(value*)
          )
        case FieldKind.DocumentProperty(name) =>
          Ascii.lower(name) match
            case "title"                    => Vector(element(text("title"))(value*))
            case "subject"                  => Vector(element(text("subject"))(value*))
            case "description" | "comments" => Vector(element(text("description"))(value*))
            case "keywords"                 => Vector(element(text("keywords"))(value*))
            case "creator" | "author"       => Vector(element(text("initial-creator"))(value*))
            case _                          =>
              lose(
                DocxLossKind.DroppedProperty,
                "a field of a document property, written as its text"
              )
              value
        case FieldKind.Sequence(name) =>
          val safe = styleName(StyleId.parse(name).getOrElse(StyleId("Sequence")))
          sequences += safe
          Vector(
            element(
              text("sequence"),
              text("name")        -> safe,
              text("formula")     -> s"ooow:$safe+1",
              style("num-format") -> "1"
            )(value*)
          )
        case other =>
          lose(DocxLossKind.DroppedProperty, s"a field, written as its text")
          value

    /** Word's date picture as a data style of OpenDocument (D-WL252); empty for the default. */
    private def dateStyle(pattern: String, story: Story): String =
      val parts = dateParts(pattern)
      if parts.isEmpty then ""
      else
        def long(name: String, on: Boolean) =
          element(number(name), number("style") -> (if on then "long" else ""))()
        story.styles.name(
          "N",
          element(number("date-style"))(parts.map {
            case DatePart.Day(on)            => long("day", on)
            case DatePart.Weekday(on)        => long("day-of-week", on)
            case DatePart.Month(on, textual) =>
              element(
                number("month"),
                number("style")   -> (if on then "long" else ""),
                number("textual") -> (if textual then "true" else "")
              )()
            case DatePart.Year(on)       => long("year", on)
            case DatePart.Hours(on)      => long("hours", on)
            case DatePart.Minutes(on)    => long("minutes", on)
            case DatePart.Seconds(on)    => long("seconds", on)
            case DatePart.AmPm           => element(number("am-pm"))()
            case DatePart.Literal(value) => element(number("text"))(textNode(value))
          }*)
        )

    /** A table of contents as OpenDocument's, its entries as they read now (D-WL252). */
    private def tableOfContents(node: TocNode, story: Story): XElem =
      tocs += 1
      val entries = TocEntries.of(document, node.spec, FieldContext.flow)
      element(
        text("table-of-content"),
        text("name")      -> s"Table_of_Contents_$tocs",
        text("protected") -> "true"
      )(
        element(
          text("table-of-content-source"),
          text("outline-level") -> node.spec.levels.toString
        )((1 to node.spec.levels).map { level =>
          element(text("table-of-content-entry-template"), text("outline-level") -> level.toString)(
            (Vector(
              element(text("index-entry-link-start"))(),
              element(text("index-entry-chapter"))(),
              element(text("index-entry-text"))()
            ) ++ Option
              .when(node.spec.pageNumbers)(
                Vector(
                  element(
                    text("index-entry-tab-stop"),
                    style("type")        -> "right",
                    style("leader-char") -> "."
                  )(),
                  element(text("index-entry-page-number"))()
                )
              )
              .getOrElse(Vector.empty) :+ element(text("index-entry-link-end"))())*
          )
        }*),
        element(text("index-body"))(entries.map { entry =>
          val indent = Length.emu(Length.PerInch / 4 * (entry.level - 1))
          val label  = entry.label.fold("")(_ + " ")
          element(
            text("p"),
            text("style-name") -> story.styles.name(
              "P",
              element(
                style("style"),
                style("family")            -> "paragraph",
                style("parent-style-name") -> defaultParagraph.fold("")(named)
              )(element(style("paragraph-properties"), fo("margin-left") -> length(indent))())
            )
          )(characters(label + entry.text + entry.page.fold("")("\t" + _), new Spaces())*)
        }*)
      )

    // -----------------------------------------------------------------------------------------
    // Lists
    // -----------------------------------------------------------------------------------------

    /** A list with OpenDocument's list style of its numbering definition, or of its kind's
      * definition of a new document (D-WL253).
      */
    private def list(node: ListNode, story: Story, outer: Option[NumberingId]): XElem =
      val (own, depth) = ListNumberings.definitionOf(document, node.id)
      val definitionId = own.getOrElse(
        if node.kind == ListKind.Unordered then DefaultTemplate.Bullets else DefaultTemplate.Numbers
      )
      val definition = catalog
        .definition(definitionId)
        .orElse(DefaultTemplate.definitions.find(_.definition == definitionId))
      val continues = node.format.get(ListNumbering).exists(_.continues)
      val styleAttr =
        if outer.contains(definitionId) then ""
        else listStyle(definitionId, definition, story)
      val levelStart = definition.flatMap(_.levels.lift(math.min(depth, 8))).fold(1)(_.start)
      val items      = node.children.flatMap(document.node).zipWithIndex.map {
        case (item: ListItemNode, index) =>
          val start = Option.when(index == 0 && !continues && node.start != levelStart)(node.start)
          element(text("list-item"), text("start-value") -> start.fold("")(_.toString))(
            item.children.flatMap(document.node).flatMap {
              case nested: ListNode => Vector(list(nested, story, Some(definitionId)))
              case other            => block(other, story, None)
            }*
          )
        case (other, _) =>
          element(text("list-item"))(block(other, story, None)*)
      }
      element(
        text("list"),
        text("style-name")         -> styleAttr,
        text("continue-numbering") -> (if continues then "true" else "")
      )(items*)

    /** The named list style of a numbering definition, under the definition's key: the styles of
      * LibreOffice's list styles panel, which Word's definitions are (D-WL253).
      */
    private def listStyle(
        id: NumberingId,
        definition: Option[NumberingDefinitionNode],
        story: Story
    ): String =
      listStyles
        .getOrElseUpdate(
          id, {
            val name   = styleName(StyleId(id.value))
            val levels = definition.fold(Vector.empty[NumberingLevel])(_.levels).take(10)
            name -> element(
              text("list-style"),
              style("name")         -> name,
              style("display-name") -> definition
                .map(found => Odf.listDisplayName(found.name))
                .filter(found => found.nonEmpty && found != name)
                .getOrElse("")
            )(levels.zipWithIndex.map((level, index) => listLevel(level, index))*)
          }
        )
        ._1

    private def listLevel(level: NumberingLevel, index: Int): XElem =
      val indent =
        level.block.get(IndentStart).map(_.length).getOrElse(Length.emu(457200 * (index + 1)))
      val first  = level.block.get(FirstLineIndent).map(_.length).getOrElse(Length.emu(-228600))
      val follow = level.suffix match
        case LevelSuffix.Tab     => "listtab"
        case LevelSuffix.Space   => "space"
        case LevelSuffix.Nothing => "nothing"
      val properties = element(
        style("list-level-properties"),
        text("list-level-position-and-space-mode") -> "label-alignment"
      )(
        element(
          style("list-level-label-alignment"),
          text("label-followed-by")      -> follow,
          text("list-tab-stop-position") -> (if follow == "listtab" then length(indent) else ""),
          fo("text-indent")              -> length(first),
          fo("margin-left")              -> length(indent)
        )()
      )
      val labelRuns = OdtProps.textAttributes(level.labelMarks, fontRecorder)
      val labelText =
        Option.when(labelRuns.nonEmpty)(element(style("text-properties"), labelRuns*)())
      level.format match
        case NumberFormat.Bullet =>
          val char = level.pattern.headOption
            .filter(c => !(c >= '' && c <= ''))
            .fold("•")(_.toString)
          element(
            text("list-level-style-bullet"),
            text("level")       -> (index + 1).toString,
            text("bullet-char") -> char
          )((properties +: labelText.toVector)*)
        case format =>
          val numbers = format match
            case NumberFormat.LowerLetter => "a"
            case NumberFormat.UpperLetter => "A"
            case NumberFormat.LowerRoman  => "i"
            case NumberFormat.UpperRoman  => "I"
            case NumberFormat.NoNumber    => ""
            case NumberFormat.DecimalZero =>
              lose(DocxLossKind.DroppedProperty, "numbers with a leading zero")
              "1"
            case _ => "1"
          val places = "%([1-9])".r.findAllMatchIn(level.pattern).map(_.group(1).toInt).toVector
          val prefix =
            if places.isEmpty then "" else level.pattern.substring(0, level.pattern.indexOf('%'))
          val suffix =
            if places.isEmpty then ""
            else level.pattern.substring(level.pattern.lastIndexOf('%') + 2)
          val shown = if places.isEmpty then 1 else index + 2 - places.min
          element(
            text("list-level-style-number"),
            text("level")          -> (index + 1).toString,
            style("num-prefix")    -> prefix,
            style("num-suffix")    -> suffix,
            style("num-format")    -> numbers,
            text("display-levels") -> (if shown > 1 then shown.toString else ""),
            text("start-value")    -> (if level.start != 1 then level.start.toString else "")
          )((properties +: labelText.toVector)*)

    // -----------------------------------------------------------------------------------------
    // Tables
    // -----------------------------------------------------------------------------------------

    private def tableElement(node: TableNode, story: Story): XElem =
      val rows  = node.children.flatMap(document.node).collect { case row: TableRowNode => row }
      val cells =
        rows.map(_.children.flatMap(document.node).collect { case cell: TableCellNode => cell })
      val columns    = cells.map(_.length).maxOption.getOrElse(0)
      val tableStyle = node.format.get(TableStyle).map(_.style)
      val resolved   = resolver.table(tableStyle, node.format).format
      if tableStyle.nonEmpty then
        lose(DocxLossKind.DroppedProperty, "a table style, written on its cells and their text")
      val width    = resolved.get(TableWidth).map(_.width)
      val align    = resolved.get(TableAlignment).map(_.align)
      val indent   = resolved.get(TableIndent).map(_.length)
      val widths   = resolved.get(ColumnWidths).map(_.widths).filter(_.length == columns)
      val absolute = width
        .collect { case TableMeasure.Fixed(found) => found }
        .orElse(widths.map(_.foldLeft(Length.zero)(_ + _)))
      val master = if story.body then pendingMaster else None
      if master.nonEmpty then pendingMaster = None
      val tableName = story.styles.name(
        "Table",
        element(
          style("style"),
          style("family")           -> "table",
          style("master-page-name") -> master.fold("")(_._1)
        )(
          element(
            style("table-properties"),
            style("width")     -> absolute.fold("")(length),
            style("rel-width") -> width
              .collect { case TableMeasure.Percent(percent) => s"${math.round(percent)}%" }
              .getOrElse(""),
            table("align") -> ((absolute, align, indent) match
              case (None, _, _)                    => "margins"
              case (_, Some(TableAlign.Center), _) => "center"
              case (_, Some(TableAlign.End), _)    => "right"
              case _                               => "left"),
            fo("margin-left")    -> indent.filter(_ => absolute.nonEmpty).fold("")(length),
            style("page-number") -> master.fold("")(_._2.fold("auto")(_.toString))
          )()
        )
      )
      val columnElements = widths match
        case Some(found) =>
          found.map { columnWidth =>
            element(
              table("table-column"),
              table("style-name") -> story.styles.name(
                "Co",
                element(style("style"), style("family") -> "table-column")(
                  element(
                    style("table-column-properties"),
                    style("column-width") -> length(columnWidth)
                  )()
                )
              )
            )()
          }
        case None =>
          Vector(
            element(
              table("table-column"),
              table("number-columns-repeated") -> (if columns > 1 then columns.toString else "")
            )()
          )
      val borders = resolved.get(TableBorders).getOrElse(TableBorders())
      val margins = resolved.get(TableCellMargins).map(_.space)
      val look    = node.format.get(TableStyleOptions).map(_.look)
      val header  =
        rows.indices.takeWhile(index => rows(index).format.get(RepeatHeaderRow).exists(_.on)).toSet
      val rowElements = rows.indices.map { rowIndex =>
        val row      = rows(rowIndex)
        val place    = TablePlace(rows.length, columns, rowIndex, 0, tableStyle, look, header)
        val rowStyle = resolver.row(place, row.format)
        val height   = rowStyle.get(RowHeight)
        val together = rowStyle.get(RowKeepTogether)
        val rowName  = Option.when(height.nonEmpty || together.nonEmpty)(
          story.styles.name(
            "Ro",
            element(style("style"), style("family") -> "table-row")(
              element(
                style("table-row-properties"),
                (height match
                  case Some(RowHeight(value, HeightRule.Exactly)) =>
                    style("row-height") -> length(value)
                  case Some(RowHeight(value, _)) => style("min-row-height") -> length(value)
                  case None                      => style("min-row-height") -> ""
                ),
                fo("keep-together") -> together.fold("")(found =>
                  if found.on then "always" else "auto"
                )
              )()
            )
          )
        )
        val cellElements = cells(rowIndex).zipWithIndex.map { (cell, columnIndex) =>
          if cell.format.contains(CoveredType.propertyId) then
            element(table("covered-table-cell"))()
          else
            val cellPlace                   = place.copy(column = columnIndex)
            val format                      = resolver.cell(cellPlace, cell.format).format
            val span                        = cell.format.get(ColumnSpan).fold(1)(_.columns)
            val down                        = cell.format.get(RowSpan).fold(1)(_.rows)
            val own                         = format.get(CellBorders).getOrElse(CellBorders())
            val lastRow                     = rowIndex + down >= rows.length
            val lastCol                     = columnIndex + span >= columns
            def side(value: Option[Border]) = value.map(OdtProps.borderValue)
            val top    = own.top.orElse(if rowIndex == 0 then borders.top else None)
            val left   = own.start.orElse(if columnIndex == 0 then borders.start else None)
            val bottom =
              own.bottom.orElse(if lastRow then borders.bottom else borders.insideHorizontal)
            val right    = own.end.orElse(if lastCol then borders.end else borders.insideVertical)
            val space    = format.get(CellMargins).map(_.space).orElse(margins)
            val cellName = story.styles.name(
              "Ce",
              element(style("style"), style("family") -> "table-cell")(
                element(
                  style("table-cell-properties"),
                  fo("background-color") -> format
                    .get(CellShading)
                    .fold("")(found => OdtProps.background(found.fill)),
                  style("vertical-align") -> format.get(CellVerticalAlignment).fold("") { found =>
                    found.align match
                      case VerticalAlign.Center => "middle"
                      case VerticalAlign.Bottom => "bottom"
                      case _                    => "top"
                  },
                  fo("border-top")     -> side(top).getOrElse("none"),
                  fo("border-left")    -> side(left).getOrElse("none"),
                  fo("border-bottom")  -> side(bottom).getOrElse("none"),
                  fo("border-right")   -> side(right).getOrElse("none"),
                  fo("padding-top")    -> space.fold("")(found => length(found.top)),
                  fo("padding-left")   -> space.fold("")(found => length(found.start)),
                  fo("padding-bottom") -> space.fold("")(found => length(found.bottom)),
                  fo("padding-right")  -> space.fold("")(found => length(found.end))
                )()
              )
            )
            val cellAlign = cell.alignment match
              case ColumnAlignment.Center  => Some(Align.Center)
              case ColumnAlignment.Right   => Some(Align.End)
              case ColumnAlignment.Left    => Some(Align.Start)
              case ColumnAlignment.Default => None
            val outerCell = cellNow
            cellNow = true
            val content = blocks(cell.children, new Story(story.styles, body = false), cellAlign)
            cellNow = outerCell
            element(
              table("table-cell"),
              table("style-name")             -> cellName,
              table("number-columns-spanned") -> (if span > 1 then span.toString else ""),
              table("number-rows-spanned")    -> (if down > 1 then down.toString else ""),
              office("value-type")            -> "string"
            )((if content.isEmpty then Vector(element(text("p"))()) else content)*)
        }
        // A row shorter than the grid is filled, as OpenDocument's rows are as long as the table.
        val filled = cellElements ++ Vector.fill(columns - cellElements.length)(
          element(table("table-cell"), office("value-type") -> "string")(element(text("p"))())
        )
        element(table("table-row"), table("style-name") -> rowName.getOrElse(""))(filled*)
      }.toVector
      val (headerRows, bodyRows) = rowElements.splitAt(header.size)
      element(
        table("table"),
        table("name")       -> s"Table_${tableCount()}",
        table("style-name") -> tableName
      )(
        (columnElements ++ Option.when(headerRows.nonEmpty)(
          element(table("table-header-rows"))(headerRows*)
        ) ++
          bodyRows)*
      )

    private var tables            = 0
    private def tableCount(): Int =
      tables += 1
      tables
