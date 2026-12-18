package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.document.{PictureCrop, PictureRotation}
import ember.editor.field.{FieldKind, FieldNode, TocNode, TocSpec}
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference, PositivePixels}
import ember.editor.link.{LinkNode, LinkTarget, LinkUrlPolicy}
import ember.editor.list.{ListItemNode, ListKind, ListNode, ListNumbering}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.richtext.{BreakKind, BreakNode, HeadingLevel, HeadingNode, ParagraphNode}
import ember.editor.section.*
import ember.editor.table.{ColumnAlignment, ColumnSpan, Covered, RowSpan, TableCellNode, TableNode, TableRowNode}

import scala.collection.mutable
import scala.util.chaining.*
import scala.concurrent.{ExecutionContext, Future}

/** A document read from an OpenDocument text file, and what the import could not keep. */
final case class OdtImported(document: Document, losses: Vector[DocxLoss])

/** OpenDocument text, ODT and its templates OTT, to an Ember document of the Word profile
  * (docs/WORD-LEVEL-PLAN.md, 5.13): what LibreOffice and other word processors write.
  *
  * The text with its paragraph and character styles and its direct formatting, lists with their
  * list styles as numbering definitions, tables, pictures in the file, links, footnotes and
  * endnotes, fields of pages and of the document, a table of contents, the page styles of the text
  * as sections with their headers and footers, and the metadata. LibreOffice's "Standard" and
  * `Heading_20_1` to `Heading_20_9` are Word's "Normal" and `Heading1` to `Heading9` (D-WL254).
  * What Ember does not map is in the losses: comments, tracked changes (read as accepted), drawings
  * and embedded objects, and the rest that section 5.13 lists. A picture outside the file is never
  * fetched. An encrypted file is [[DocxError.Protected]]; a file that is no text document is
  * [[DocxError.BadPackage]].
  */
object OdtImport:

  import Odf.*

  /** Reads `bytes` as a document of `schema`.
    *
    * @param media
    *   where the pictures of the file go; the document holds references
    * @param generator
    *   the node ids of the new document
    * @param links
    *   which link targets become links; a link it refuses stays as its text
    */
  def read(
      bytes: Array[Byte],
      schema: Schema,
      media: DocxMediaStore,
      generator: NodeIdGenerator,
      links: LinkUrlPolicy = LinkUrlPolicy.default,
      limits: DocxLimits = DocxLimits.default
  )(using ExecutionContext): Future[Either[DocxError, OdtImported]] =
    Step
      .of(ZipArchive.open(bytes, limits))
      .flatMap(archive => new Package(archive, schema, media, generator, links, limits).read)
      .run

  private val Rotate = """rotate\s*\(\s*([-+0-9.eE]+)\s*\)""".r
  private val Rect   = """rect\s*\((.*)\)""".r

  /** The turn of a `draw:transform`, clockwise in degrees: ODF turns counterclockwise. */
  private def rotation(transform: String): Option[Double] =
    Rotate
      .findFirstMatchIn(transform)
      .flatMap(_.group(1).toDoubleOption)
      .filter(radians => !radians.isNaN && !radians.isInfinite)
      .map(radians => -math.toDegrees(radians))

  /** The crop of an `fo:clip` on a picture of `across` by `down` pixels: `rect(top, right, bottom,
    * left)`, `auto` for nothing cut.
    */
  private def crop(clip: String, across: Int, down: Int): Option[PictureCrop] =
    Rect.findFirstMatchIn(clip.trim).flatMap { found =>
      val sides = found.group(1).split("[,\\s]+").toVector.filter(_.nonEmpty).map { side =>
        if Ascii.lower(side) == "auto" then Some(0.0)
        else Odf.parseLength(side).map(_.toEmu.toDouble / Length.PerPixel)
      }
      sides match
        case Vector(Some(top), Some(right), Some(bottom), Some(left)) if across > 0 && down > 0 =>
          PictureCrop.ofShares(left / across, top / down, right / across, bottom / down)
        case _ => None
    }

  /** The path of a picture inside the package, or `None` for one outside it. */
  private def internal(href: String): Option[String] =
    val path = href.stripPrefix("./")
    Option.when(
      path.nonEmpty && !path.contains(":") && !path
        .startsWith("/") && !path.split('/').contains("..")
    )(path)

  private final class Package(
      archive: ZipArchive,
      schema: Schema,
      media: DocxMediaStore,
      generator: NodeIdGenerator,
      links: LinkUrlPolicy,
      limits: DocxLimits
  )(using ExecutionContext):

    private val losses = new DocxLoss.Report

    private def bytesOf(name: String): Step[Option[Array[Byte]]] =
      archive.entry(name) match
        case None        => Step.pure(None)
        case Some(entry) => Step.from(archive.read(entry)).map(Some(_))

    private def xmlOf(name: String): Step[Option[XElem]] =
      bytesOf(name).flatMap {
        case None        => Step.pure(None)
        case Some(bytes) =>
          Step.of(Utf8.decode(bytes).flatMap(XmlTree.parse(_, limits))).map(Some(_))
      }

    def read: Step[OdtImported] =
      for
        mimetype <- bytesOf("mimetype")
        listing  <- xmlOf("META-INF/manifest.xml")
        _        <- Step.of(check(mimetype, listing))
        found    <- xmlOf("content.xml")
        content  <- Step.of(found.toRight(DocxError.MissingPart("content.xml")))
        styles   <- xmlOf("styles.xml")
        metaTree <- xmlOf("meta.xml")
        settings <- xmlOf("settings.xml")
        stored   <- pictures(Vector(content) ++ styles)
        document <- Step.of(
          new Builder(
            schema,
            generator,
            links,
            content,
            styles,
            metaTree,
            settings,
            stored,
            losses
          ).build
        )
      yield OdtImported(document, losses.result)

    /** A text document or template, and not encrypted. */
    private def check(
        mimetype: Option[Array[Byte]],
        listing: Option[XElem]
    ): Either[DocxError, Unit] =
      val declared = mimetype
        .flatMap(bytes => Utf8.decode(bytes).toOption)
        .map(_.trim)
        .orElse(
          listing
            .flatMap(
              _.childrenNamed(manifest("file-entry"))
                .find(_.attr(manifest("full-path")).contains("/"))
            )
            .flatMap(_.attr(manifest("media-type")))
        )
      if listing.exists(_.descendants.exists(_.name == manifest("encryption-data"))) then
        Left(DocxError.Protected)
      else
        declared match
          case Some(TextType) | Some(TemplateType) => Right(())
          case Some(other) => Left(DocxError.BadPackage(s"not an OpenDocument text but `$other`"))
          case None => Left(DocxError.BadPackage("no mimetype and no manifest that names one"))

    /** The pictures of the package in the media store, by their path, with the size their bytes say
      * (WL11: a crop is a length of it). A picture of a kind Ember does not show stays out, and the
      * import reports it where a frame names it.
      */
    private def pictures(roots: Vector[XElem]): Step[Map[String, Stored]] =
      val paths = roots
        .flatMap(_.descendants.filter(_.name == draw("image")).flatMap(_.attr(xlink("href"))))
        .flatMap(internal)
        .distinct
      Step
        .traverse(paths) { path =>
          archive.entry(path) match
            case None        => Step.pure(None)
            case Some(entry) =>
              Step.from(archive.read(entry)).flatMap { bytes =>
                Drawings.sniff(bytes) match
                  case None       => Step.pure(None)
                  case Some(kind) =>
                    Step
                      .from(media.store(bytes, kind, path))
                      .map(reference => Some(path -> Stored(reference, Drawings.intrinsic(bytes))))
              }
        }
        .map(_.flatten.toMap)

  /** The automatic styles of one file of the package: content.xml's for the body, styles.xml's for
    * the headers and footers.
    */
  /** A picture of the package in the media store, and its size in pixels where its bytes say it. */
  private final case class Stored(reference: MediaReference, size: Option[(Int, Int)])

  private final class Scope(root: Option[XElem]):
    val automatic: Vector[XElem] =
      root.flatMap(_.child(office("automatic-styles"))).toVector.flatMap(_.elements)
    private val styles: Map[(String, String), XElem] =
      automatic
        .filter(_.name == style("style"))
        .flatMap(found =>
          for
            family <- found.attr(style("family"))
            name   <- found.attr(style("name"))
          yield (family, name) -> found
        )
        .toMap
    def auto(family: String, name: String): Option[XElem] = styles.get((family, name))
    val lists: Map[String, XElem]                         =
      automatic
        .filter(_.name == text("list-style"))
        .flatMap(found => found.attr(style("name")).map(_ -> found))
        .toMap
    val data: Map[String, XElem] =
      automatic
        .filter(found => found.name == number("date-style") || found.name == number("time-style"))
        .flatMap(found => found.attr(style("name")).map(_ -> found))
        .toMap

  /** The formatting of a paragraph as its style says it. */
  private final case class ParagraphRead(
      style: Option[StyleId],
      direct: Vector[FormatProperty],
      marks: MarkSet,
      columnBefore: Boolean,
      pageAfter: Boolean,
      columnAfter: Boolean,
      master: Option[String],
      pageNumber: Option[Int]
  )

  private final class Builder(
      schema: Schema,
      generator: NodeIdGenerator,
      links: LinkUrlPolicy,
      content: XElem,
      styles: Option[XElem],
      metaTree: Option[XElem],
      settings: Option[XElem],
      pictures: Map[String, Stored],
      losses: DocxLoss.Report
  ):

    private def lose(kind: DocxLossKind, what: String): Unit = losses.add(kind, what)

    // -----------------------------------------------------------------------------------------
    // Ids and nodes
    // -----------------------------------------------------------------------------------------

    private val taken = mutable.HashSet.empty[NodeId]
    private val nodes = mutable.ArrayBuffer.empty[EditorNode]

    private def nextId(): NodeId =
      val id = generator.next(taken.contains)
      taken += id
      id

    private def add(node: EditorNode): NodeId =
      nodes += node
      node.id

    private val sectioned = schema.knows(SectionNode.typeId) &&
      schema.knows(FirstSectionNode.typeId) && schema.knows(HeaderFooterNode.typeId)
    private val fielded = schema.knows(FieldNode.typeId)
    private val tocs    = schema.knows(TocNode.typeId)
    private val noted   = schema.knows(NoteNode.typeId)
    private val imaged  = schema.knows(ImageNode.typeId)
    private val boxes   = sectioned && schema.knows(TextBoxNode.typeId)
    private val listed  = schema.knows(ListNode.typeId)
    private val tabled  = schema.knows(TableNode.typeId)
    private val linked  = schema.knows(LinkNode.typeId)

    private val contentScope = new Scope(Some(content))
    private val stylesScope  = new Scope(styles)

    // -----------------------------------------------------------------------------------------
    // Fonts and named styles
    // -----------------------------------------------------------------------------------------

    private def unquote(value: String): String =
      value.trim.stripPrefix("'").stripSuffix("'").stripPrefix("\"").stripSuffix("\"")

    private val families: Map[String, String] =
      (Vector(content) ++ styles)
        .flatMap(
          _.child(office("font-face-decls")).toVector.flatMap(_.childrenNamed(style("font-face")))
        )
        .flatMap(face =>
          face
            .attr(style("name"))
            .map(name => name -> face.attr(svg("font-family")).map(unquote).getOrElse(name))
        )
        .toMap

    private val fonts: String => Option[String] = families.get

    private val officeStyles: Vector[XElem] =
      styles.flatMap(_.child(office("styles"))).toVector.flatMap(_.elements)

    private def named(family: String): Vector[XElem] =
      officeStyles.filter(found =>
        found.name == style("style") && found.attr(style("family")).contains(family)
      )

    private val namedParagraphs = named("paragraph")
    private val namedTexts      = named("text")
    private val paragraphByName =
      namedParagraphs.flatMap(found => found.attr(style("name")).map(_ -> found)).toMap
    private val paragraphNames = paragraphByName.keySet

    /** LibreOffice's default and heading styles as Word's, where the file has no style of Word's
      * name (D-WL254).
      */
    private val paragraphIds: Map[String, StyleId] =
      paragraphNames.toVector.flatMap { name =>
        val builtIn =
          if name == Standard && !paragraphNames(DefaultTemplate.Normal.value) then
            Some(DefaultTemplate.Normal)
          else
            headingLevel(name)
              .filter(level => !paragraphNames(DefaultTemplate.heading(level).value))
              .map(DefaultTemplate.heading)
        builtIn.orElse(styleId(name)).map(name -> _)
      }.toMap

    private val textIds: Map[String, StyleId] =
      val used = paragraphIds.values.toSet
      namedTexts
        .flatMap(_.attr(style("name")))
        .flatMap(name =>
          styleId(name).map(id => name -> (if used(id) then StyleId(id.value + "Char") else id))
        )
        .toMap

    private val defaultParagraph: Option[StyleId] =
      paragraphIds
        .get(Standard)
        .orElse(Option.when(paragraphNames(DefaultTemplate.Normal.value))(DefaultTemplate.Normal))

    /** Whether tab stops are measured from the paragraph's indent, as LibreOffice's own documents
      * measure them, and not from the margin, as Ember does (D-WL249).
      */
    private val relativeTabs: Boolean = settings.exists(
      _.descendants.exists(item =>
        item.name == config("config-item") &&
          item.attr(config("name")).contains("TabsRelativeToIndent") && item.text.trim == "true"
      )
    )

    private def indentOf(name: String, seen: Set[String] = Set.empty): Option[Length] =
      if seen(name) then None
      else
        paragraphByName.get(name).flatMap { found =>
          found
            .child(style("paragraph-properties"))
            .flatMap(_.attr(fo("margin-left")))
            .flatMap(parseLength)
            .orElse(found.attr(style("parent-style-name")).flatMap(indentOf(_, seen + name)))
        }

    private def paragraphProperties(
        element: Option[XElem],
        parent: Option[String]
    ): Vector[FormatProperty] =
      element.fold(Vector.empty[FormatProperty]) { found =>
        val read = OdtProps.readParagraph(found)
        if !relativeTabs then read
        else
          val indent = read
            .collectFirst { case IndentStart(length) => length }
            .orElse(parent.flatMap(indentOf(_)))
            .getOrElse(Length.zero)
          if indent.toEmu == 0 then read
          else
            read.map {
              case TabStops(stops, cleared) =>
                TabStops(
                  stops.map(stop => stop.copy(position = stop.position + indent)),
                  cleared.map(_ + indent)
                )
              case other => other
            }
      }

    private def lineFlags(paragraph: Option[XElem], runs: Option[XElem]): Vector[FormatProperty] =
      runs.flatMap(OdtProps.readHyphenate).toVector ++
        paragraph
          .flatMap(_.attr(text("number-lines")))
          .flatMap(parseBoolean)
          .map(on => SuppressLineNumbers(!on))

    /** Marks laid over marks: a mark takes the place of its "off" and an "off" of its mark. */
    private def overlay(base: MarkSet, marks: Iterable[TextMark]): MarkSet =
      marks.foldLeft(base) { (set, mark) =>
        mark match
          case off: MarkOff => (set - off.target) + off
          case other        => (set - MarkOff.idOf(other.markId)) + other
      }

    private def marksOf(element: Option[XElem]): MarkSet =
      element.fold(MarkSet.empty)(found => overlay(MarkSet.empty, OdtProps.readText(found, fonts)))

    private def decoded(name: String): String =
      "_([0-9a-fA-F]{1,6})_".r.replaceAllIn(
        name,
        found =>
          val code = Integer.parseInt(found.group(1), 16)
          scala.util.matching.Regex.quoteReplacement(
            if Character.isValidCodePoint(code) then new String(Character.toChars(code))
            else found.matched
          )
      )

    private def displayName(found: XElem, id: StyleId, name: String): String =
      found
        .attr(style("display-name"))
        .filter(_.nonEmpty)
        .orElse(
          Option
            .when(name != id.value)(DefaultTemplate.styles.find(_.styleId == id).map(_.name))
            .flatten
            .filter(_.nonEmpty)
        )
        .getOrElse(decoded(name))

    // A style of Word's template keeps the template's place in the gallery; a style of the file's own
    // is shown there, as OpenDocument knows no gallery (D-WL254).
    private def fromTemplate(node: StyleNode): StyleNode =
      DefaultTemplate.styles.find(_.styleId == node.styleId) match
        case Some(found) =>
          node.copy(
            gallery = found.gallery,
            priority = found.priority,
            hidden = found.hidden,
            linked = found.linked
          )
        case None => node.copy(gallery = true)

    private val styleNodes: Vector[StyleNode] =
      val paragraphs = namedParagraphs.flatMap { found =>
        for
          name <- found.attr(style("name"))
          id   <- paragraphIds.get(name)
        yield
          val paragraph = found.child(style("paragraph-properties"))
          val runs      = found.child(style("text-properties"))
          val parent    = found.attr(style("parent-style-name"))
          val outline   = found
            .attr(style("default-outline-level"))
            .flatMap(_.toIntOption)
            .filter(level => level >= 1 && level <= 9)
            .map(OutlineLevel(_))
          if found.attr(style("list-style-name")).exists(_.nonEmpty) then
            lose(DocxLossKind.DroppedProperty, "the list style of a paragraph style")
          StyleNode
            .of(
              id,
              StyleKind.Paragraph,
              name = displayName(found, id, name),
              basedOn = parent.flatMap(paragraphIds.get).filter(_ != id),
              next = found.attr(style("next-style-name")).flatMap(paragraphIds.get),
              isDefault = defaultParagraph.contains(id),
              format = StyleFormat(
                block = FormatSet.from(
                  paragraphProperties(paragraph, parent) ++ outline ++ lineFlags(paragraph, runs)
                ),
                marks = marksOf(runs)
              )
            )
            .pipe(fromTemplate)
      }
      val characters = namedTexts.flatMap { found =>
        for
          name <- found.attr(style("name"))
          id   <- textIds.get(name)
        yield StyleNode
          .of(
            id,
            StyleKind.Character,
            name = displayName(found, id, name),
            basedOn = found.attr(style("parent-style-name")).flatMap(textIds.get).filter(_ != id),
            isDefault = id == DefaultTemplate.DefaultParagraphFont,
            format = StyleFormat(marks = marksOf(found.child(style("text-properties"))))
          )
          .pipe(fromTemplate)
      }
      val read = paragraphs ++ characters
      // Word's table styles beside the file's, for the gallery: OpenDocument has none (D-WL254).
      val all = read ++ DefaultTemplate.styles.filter(found =>
        found.kind == StyleKind.Table && !read.exists(_.styleId == found.styleId)
      )
      all.map(node => node.copy(linked = node.linked.filter(id => all.exists(_.styleId == id))))

    private val defaults: StyleFormat =
      officeStyles
        .find(found =>
          found.name == style("default-style") && found.attr(style("family")).contains("paragraph")
        )
        .fold(StyleFormat.empty) { found =>
          StyleFormat(
            block = FormatSet.from(
              found
                .child(style("paragraph-properties"))
                .toVector
                .flatMap(OdtProps.readParagraph)
                .filter {
                  case _: TabStops | _: PageBreakBefore => false
                  case _                                => true
                }
            ),
            marks = marksOf(found.child(style("text-properties")))
          )
        }

    private val hyphenation: Option[Hyphenation] =
      officeStyles
        .find(found =>
          found.name == style("default-style") && found.attr(style("family")).contains("paragraph")
        )
        .flatMap(_.child(style("text-properties")))
        .flatMap(_.attr(fo("hyphenate")))
        .filter(_ == "true")
        .map(_ => Hyphenation(auto = true))

    private val sheet = StyleSheet(defaults, styleNodes)

    // -----------------------------------------------------------------------------------------
    // List styles
    // -----------------------------------------------------------------------------------------

    private val namedLists: Vector[XElem] = officeStyles.filter(_.name == text("list-style"))

    private val namedListIds: Map[String, NumberingId] =
      namedLists
        .flatMap(found =>
          found.attr(style("name")).flatMap(name => NumberingId.parse(name).map(name -> _))
        )
        .toMap

    private val usedDefinitions = mutable.HashSet.from(namedListIds.values)

    private def automaticListIds(scope: Scope, suffix: String): Map[String, NumberingId] =
      scope.lists.keys.toVector.sorted.flatMap { name =>
        NumberingId.parse(name).map { found =>
          val id = if usedDefinitions(found) then NumberingId(found.value + suffix) else found
          usedDefinitions += id
          name -> id
        }
      }.toMap

    private val contentListIds = automaticListIds(contentScope, "-content")
    private val stylesListIds  = automaticListIds(stylesScope, "-pages")

    private def listIdOf(name: String, scope: Scope): Option[NumberingId] =
      (if scope eq contentScope then contentListIds else stylesListIds)
        .get(name)
        .orElse(namedListIds.get(name))

    private def levelOf(element: XElem): NumberingLevel =
      val index      = element.attr(text("level")).flatMap(_.toIntOption).getOrElse(1) - 1
      val properties = element.child(style("list-level-properties"))
      val alignment  = properties.flatMap(_.child(style("list-level-label-alignment")))
      val (indent, first, suffix) = alignment match
        case Some(found) =>
          val follow = found.attr(text("label-followed-by")) match
            case Some("space")   => LevelSuffix.Space
            case Some("nothing") => LevelSuffix.Nothing
            case _               => LevelSuffix.Tab
          (
            found.attr(fo("margin-left")).flatMap(parseLength),
            found.attr(fo("text-indent")).flatMap(parseLength),
            follow
          )
        case None =>
          val before = properties
            .flatMap(_.attr(text("space-before")))
            .flatMap(parseLength)
            .getOrElse(Length.zero)
          val width = properties
            .flatMap(_.attr(text("min-label-width")))
            .flatMap(parseLength)
            .getOrElse(Length.zero)
          (Some(before + width), Some(-width), LevelSuffix.Tab)
      val block = FormatSet.from(
        indent.filterNot(_.isNegative).map(IndentStart(_)).toVector ++ first.map(FirstLineIndent(_))
      )
      val label = marksOf(element.child(style("text-properties")))
      element.name match
        case XName(_, "list-level-style-number") =>
          val format = element.attr(style("num-format")).getOrElse("1") match
            case "1" => NumberFormat.Decimal
            case "a" => NumberFormat.LowerLetter
            case "A" => NumberFormat.UpperLetter
            case "i" => NumberFormat.LowerRoman
            case "I" => NumberFormat.UpperRoman
            case ""  => NumberFormat.NoNumber
            case _   =>
              lose(
                DocxLossKind.DroppedProperty,
                "a kind of number Ember does not have, read as 1, 2, 3"
              )
              NumberFormat.Decimal
          val shown = element
            .attr(text("display-levels"))
            .flatMap(_.toIntOption)
            .map(found => math.max(1, math.min(found, index + 1)))
            .getOrElse(1)
          val prefix  = element.attr(style("num-prefix")).getOrElse("")
          val after   = element.attr(style("num-suffix")).getOrElse("")
          val numbers = ((index + 2 - shown) to (index + 1)).map(level => s"%$level").mkString(".")
          NumberingLevel(
            format,
            pattern =
              if format == NumberFormat.NoNumber then prefix + after else prefix + numbers + after,
            start =
              element.attr(text("start-value")).flatMap(_.toIntOption).filter(_ >= 0).getOrElse(1),
            suffix = suffix,
            labelMarks = label,
            block = block
          )
        case XName(_, "list-level-style-bullet") =>
          NumberingLevel(
            NumberFormat.Bullet,
            pattern = element.attr(text("bullet-char")).filter(_.nonEmpty).getOrElse("•"),
            suffix = suffix,
            labelMarks = label,
            block = block
          )
        case _ =>
          lose(DocxLossKind.DroppedProperty, "a picture as a list's bullet, read as a bullet")
          NumberingLevel(NumberFormat.Bullet, pattern = "•", suffix = suffix, block = block)

    private def levelsOf(element: XElem): Vector[NumberingLevel] =
      val levels = element.elements
        .filter(
          _.attr(text("level")).flatMap(_.toIntOption).exists(level => level >= 1 && level <= 9)
        )
        .sortBy(_.attr(text("level")).flatMap(_.toIntOption).getOrElse(1))
        .map(levelOf)
      if levels.nonEmpty then levels else Vector(NumberingLevel(NumberFormat.Bullet, pattern = "•"))

    private val fileDefinitions: Vector[NumberingDefinitionNode] =
      val all = namedLists.flatMap(found =>
        found.attr(style("name")).flatMap(namedListIds.get).map(_ -> found)
      ) ++
        contentScope.lists.toVector
          .sortBy(_._1)
          .flatMap((name, found) => contentListIds.get(name).map(_ -> found)) ++
        stylesScope.lists.toVector
          .sortBy(_._1)
          .flatMap((name, found) => stylesListIds.get(name).map(_ -> found))
      all.map((id, found) =>
        NumberingDefinitionNode.of(
          id,
          levelsOf(found),
          found.attr(style("display-name")).getOrElse("")
        )
      )

    // The template's definitions beside the file's, so that the toolbar's lists have theirs.
    private val definitions: Vector[NumberingDefinitionNode] =
      fileDefinitions ++ DefaultTemplate.definitions.filterNot(found =>
        fileDefinitions.exists(_.definition == found.definition)
      )

    private val definitionById: Map[NumberingId, NumberingDefinitionNode] =
      definitions.map(found => found.definition -> found).toMap

    // -----------------------------------------------------------------------------------------
    // Pages
    // -----------------------------------------------------------------------------------------

    private val masters: Vector[XElem] =
      styles
        .flatMap(_.child(office("master-styles")))
        .toVector
        .flatMap(_.childrenNamed(style("master-page")))
    private val masterByName: Map[String, XElem] =
      masters.flatMap(found => found.attr(style("name")).map(_ -> found)).toMap
    private val layouts: Map[String, XElem] =
      stylesScope.automatic
        .filter(_.name == style("page-layout"))
        .flatMap(found => found.attr(style("name")).map(_ -> found))
        .toMap
    private val defaultMaster: Option[String] =
      if masterByName.contains(Standard) then Some(Standard)
      else masters.headOption.flatMap(_.attr(style("name")))

    private def visible(element: Option[XElem]): Boolean =
      element.exists(found => !found.attr(style("display")).contains("false"))

    private def band(master: XElem, local: String): Option[XElem] =
      master
        .child(style(local))
        .orElse(if local.endsWith("-first") then master.child(loext(local)) else None)

    private val oddEven: Boolean =
      masters.exists(master =>
        visible(band(master, "header-left")) || visible(band(master, "footer-left"))
      )

    private def numberFormatOf(master: String): NumberFormat =
      masterByName
        .get(master)
        .flatMap(_.attr(style("page-layout-name")))
        .flatMap(layouts.get)
        .flatMap(_.child(style("page-layout-properties")))
        .flatMap(_.attr(style("num-format"))) match
        case Some("i") => NumberFormat.LowerRoman
        case Some("I") => NumberFormat.UpperRoman
        case Some("a") => NumberFormat.LowerLetter
        case Some("A") => NumberFormat.UpperLetter
        case _         => NumberFormat.Decimal

    /** A page style as a section's setup. OpenDocument's top margin ends where the header begins;
      * Word's, where the text begins (D-WL255).
      */
    private def setupOf(name: String): Vector[FormatProperty] =
      masterByName.get(name).toVector.flatMap { master =>
        val layout                 = master.attr(style("page-layout-name")).flatMap(layouts.get)
        val properties             = layout.flatMap(_.child(style("page-layout-properties")))
        def at(attribute: XName)   = properties.flatMap(_.attr(attribute))
        def size(attribute: XName) = at(attribute).flatMap(parseLength).filterNot(_.isNegative)
        def bandOf(local: String)  =
          layout.flatMap(_.child(style(local))).flatMap(_.child(style("header-footer-properties")))
        def height(found: Option[XElem]) =
          found
            .flatMap(found => found.attr(fo("min-height")).orElse(found.attr(svg("height"))))
            .flatMap(parseLength)
            .filterNot(_.isNegative)
            .getOrElse(Length.zero)
        def space(found: Option[XElem], attribute: XName) =
          found
            .flatMap(_.attr(attribute))
            .flatMap(parseLength)
            .filterNot(_.isNegative)
            .getOrElse(Length.zero)
        val header = Vector("header", "header-left", "header-first")
          .exists(local => visible(band(master, local)))
        val footer = Vector("footer", "footer-left", "footer-first")
          .exists(local => visible(band(master, local)))
        val first  = visible(band(master, "header-first")) || visible(band(master, "footer-first"))
        val top    = size(fo("margin-top")).getOrElse(Length.zero)
        val bottom = size(fo("margin-bottom")).getOrElse(Length.zero)
        val headerBand = bandOf("header-style")
        val footerBand = bandOf("footer-style")
        val margins    = PageMargins(
          top = if header then top + height(headerBand) + space(headerBand, fo("margin-bottom"))
          else top,
          bottom = if footer then bottom + height(footerBand) + space(footerBand, fo("margin-top"))
          else bottom,
          start = size(fo("margin-left")).getOrElse(Length.zero),
          end = size(fo("margin-right")).getOrElse(Length.zero),
          header = if header then top else Length.emu(Length.PerInch / 2),
          footer = if footer then bottom else Length.emu(Length.PerInch / 2)
        )
        val pageSize =
          for
            width  <- size(fo("page-width")).filter(_.toEmu > 0)
            height <- size(fo("page-height")).filter(_.toEmu > 0)
          yield PageSize(width, height)
        val columns = properties.flatMap(_.child(style("columns"))).flatMap { found =>
          found
            .attr(fo("column-count"))
            .flatMap(_.toIntOption)
            .filter(count => count > 1 && count <= 45)
            .map { count =>
              SectionColumns(
                count,
                found
                  .attr(fo("column-gap"))
                  .flatMap(parseLength)
                  .filterNot(_.isNegative)
                  .getOrElse(SectionColumns.one.space),
                separator = found
                  .child(style("column-sep"))
                  .exists(sep => !sep.attr(style("style")).contains("none"))
              )
            }
        }
        pageSize.toVector ++ Vector(margins) ++ columns ++ Vector(TitlePage(first))
      }

    private type StoryKey = (HeaderFooterRole, HeaderFooterVariant)

    private val storyBands = Vector(
      ("header", HeaderFooterRole.Header, HeaderFooterVariant.Default),
      ("header-left", HeaderFooterRole.Header, HeaderFooterVariant.Even),
      ("header-first", HeaderFooterRole.Header, HeaderFooterVariant.First),
      ("footer", HeaderFooterRole.Footer, HeaderFooterVariant.Default),
      ("footer-left", HeaderFooterRole.Footer, HeaderFooterVariant.Even),
      ("footer-first", HeaderFooterRole.Footer, HeaderFooterVariant.First)
    )

    /** What the pages of a page style show of each story that counts in Word: the plain header
      * where the page style has no band of its own for left or first pages or hides it, as
      * OpenDocument shows it; left pages only when odd and even pages differ, first pages only
      * where the page style has a first page of its own.
      */
    private def shownBy(name: String): Vector[(StoryKey, Option[XElem])] =
      masterByName.get(name).toVector.flatMap { master =>
        def shown(local: String) = band(master, local).filter(found => visible(Some(found)))
        val title                = shown("header-first").nonEmpty || shown("footer-first").nonEmpty
        storyBands.flatMap { (local, role, variant) =>
          val plain = shown(if role == HeaderFooterRole.Header then "header" else "footer")
          variant match
            case HeaderFooterVariant.Default => Some((role, variant) -> plain)
            case HeaderFooterVariant.Even    =>
              Option.when(oddEven)((role, variant) -> shown(local).orElse(plain))
            case HeaderFooterVariant.First =>
              Option.when(title)((role, variant) -> shown(local).orElse(plain))
        }
      }

    /** What Word shows so far of each story: a section goes on with the stories of the one before.
      */
    private val shownSoFar = mutable.Map.empty[StoryKey, Option[XElem]]

    private val automaticByName: Map[String, XElem] =
      stylesScope.automatic.flatMap(found => found.attr(style("name")).map(_ -> found)).toMap

    private val fieldElements = Set(
      "page-number",
      "page-count",
      "page-continuation",
      "date",
      "time",
      "sequence",
      "title",
      "subject",
      "description",
      "keywords",
      "initial-creator",
      "creator",
      "author-name",
      "author-initials",
      "user-defined",
      "chapter",
      "file-name",
      "bookmark-ref",
      "reference-ref",
      "sequence-ref",
      "note-ref",
      "word-count",
      "character-count",
      "paragraph-count"
    )

    /** A band as it reads: what a field shows and the names of automatic styles do not count, as
      * LibreOffice writes each page style with the field values of its own pages.
      */
    private def canonical(element: XElem): XElem =
      val attributes = element.attributes.map { attribute =>
        if attribute.name.local.endsWith("style-name") then
          automaticByName
            .get(attribute.value)
            .fold(attribute)(found =>
              attribute.copy(value =
                canonical(
                  found.copy(attributes = found.attributes.filterNot(_.name == style("name")))
                ).toString
              )
            )
        else attribute
      }
      val children =
        if element.name.namespace == Text && fieldElements(element.name.local) then Vector.empty
        else
          element.children.map {
            case found: XElem => canonical(found)
            case other        => other
          }
      element.copy(attributes = attributes, children = children)

    private def sameStory(a: Option[XElem], b: Option[XElem]): Boolean = (a, b) match
      case (Some(one), Some(other)) =>
        one.elements.length == other.elements.length &&
        one.elements.lazyZip(other.elements).forall((x, y) => canonical(x).same(canonical(y)))
      case (None, None) => true
      case _            => false

    /** The headers and footers of a section with this page style: those whose content differs from
      * what Word carries over from the section before, an empty one where the page style shows none
      * and Word would carry one over (D-WL255).
      */
    private def storiesOf(name: String): Vector[NodeId] =
      shownBy(name).flatMap { (key, found) =>
        if sameStory(found, shownSoFar.getOrElse(key, None)) then None
        else
          shownSoFar(key) = found
          val read     = found.toVector.flatMap(band => blocks(band.elements, stylesScope))
          val children = if read.nonEmpty then read else Vector(emptyParagraph())
          Some(add(HeaderFooterNode(nextId(), key._1, key._2, children)))
      }

    private val lineNumbering: Option[LineNumbering] =
      officeStyles
        .find(_.name == text("linenumbering-configuration"))
        .filter(_.attr(text("number-lines")).forall(_ == "true"))
        .map { found =>
          LineNumbering(
            countBy = found
              .attr(text("increment"))
              .flatMap(_.toIntOption)
              .filter(n => n >= 1 && n <= 100)
              .getOrElse(1),
            distance = found.attr(text("offset")).flatMap(parseLength).filterNot(_.isNegative),
            restart =
              if found.attr(text("restart-on-page")).contains("true") then
                LineNumberRestart.EachPage
              else LineNumberRestart.Continuous
          )
        }

    // -----------------------------------------------------------------------------------------
    // Paragraphs
    // -----------------------------------------------------------------------------------------

    private def emptyParagraph(): NodeId =
      val inner = add(TextNode(nextId(), "", MarkSet.empty))
      add(ParagraphNode(nextId(), Vector(inner)))

    private def paragraphStyle(name: Option[String], scope: Scope): ParagraphRead =
      val none = ParagraphRead(
        defaultParagraph,
        Vector.empty,
        MarkSet.empty,
        false,
        false,
        false,
        None,
        None
      )
      name match
        case None        => none
        case Some(found) =>
          scope.auto("paragraph", found) match
            case Some(auto) =>
              val parent    = auto.attr(style("parent-style-name"))
              val paragraph = auto.child(style("paragraph-properties"))
              val runs      = auto.child(style("text-properties"))
              val before    = paragraph.flatMap(_.attr(fo("break-before")))
              val after     = paragraph.flatMap(_.attr(fo("break-after")))
              ParagraphRead(
                parent.flatMap(paragraphIds.get).orElse(defaultParagraph),
                paragraphProperties(paragraph, parent) ++ lineFlags(paragraph, runs),
                marksOf(runs),
                before.contains("column"),
                after.contains("page"),
                after.contains("column"),
                auto.attr(style("master-page-name")).filter(_.nonEmpty),
                paragraph
                  .flatMap(_.attr(style("page-number")))
                  .flatMap(_.toIntOption)
                  .filter(_ >= 0)
              )
            case None =>
              none.copy(
                style = paragraphIds.get(found).orElse(defaultParagraph),
                master = paragraphByName
                  .get(found)
                  .flatMap(_.attr(style("master-page-name")))
                  .filter(_.nonEmpty)
              )

    private def paragraph(
        element: XElem,
        scope: Scope,
        heading: Boolean,
        pageBefore: Boolean
    ): Vector[NodeId] =
      val read   = paragraphStyle(element.attr(text("style-name")), scope)
      val inline = new Inlines(scope)
      inline.read(element.children, read.marks)
      val content = inline.result
      val breaks  =
        Option
          .when(read.columnBefore)(add(BreakNode(nextId(), BreakKind.Column, read.marks)))
          .toVector ++
          content ++
          Option.when(read.pageAfter)(add(BreakNode(nextId(), BreakKind.Page, read.marks))) ++
          Option.when(read.columnAfter)(add(BreakNode(nextId(), BreakKind.Column, read.marks)))
      val children =
        if breaks.nonEmpty then breaks else Vector(add(TextNode(nextId(), "", read.marks)))
      val direct = read.direct.filterNot(property =>
        pageBefore && property.propertyId == PageBreakBefore.propertyId
      ) ++
        Option.when(pageBefore)(PageBreakBefore(true))
      val format = FormatSet.from(direct)
      val id     = nextId()
      val level  = element
        .attr(text("outline-level"))
        .flatMap(_.toIntOption)
        .map(found => math.max(1, math.min(found, 9)))
      val node =
        if !heading || read.style.flatMap(ParagraphStyles.headingLevelOf(_, sheet)).nonEmpty then
          ParagraphStyles.block(id, children, format, read.style, sheet)
        else
          HeadingLevel.values.find(found => level.getOrElse(1) == found.level) match
            case Some(found) =>
              HeadingNode(
                id,
                children,
                found,
                read.style
                  .filterNot(defaultParagraph.contains)
                  .fold(format)(style => format + ParagraphStyle(style))
              )
            case None =>
              ParagraphStyles.block(
                id,
                children,
                format + OutlineLevel(level.getOrElse(1)),
                read.style,
                sheet
              )
      Vector(add(node))

    // -----------------------------------------------------------------------------------------
    // Inline content
    // -----------------------------------------------------------------------------------------

    private val propertyFields: Map[String, String] = Map(
      "title"           -> "title",
      "subject"         -> "subject",
      "description"     -> "description",
      "keywords"        -> "keywords",
      "initial-creator" -> "creator",
      "creator"         -> "creator"
    )

    private val userProperties = Set("category", "status", "company", "manager")

    // Fields of OpenDocument that Ember reads as the text they show.
    private val textFields = Set(
      "chapter",
      "file-name",
      "template-name",
      "author-name",
      "author-initials",
      "sender-firstname",
      "sender-lastname",
      "sender-initials",
      "sender-title",
      "sender-position",
      "sender-email",
      "sender-phone-private",
      "sender-fax",
      "sender-company",
      "sender-phone-work",
      "sender-street",
      "sender-city",
      "sender-postal-code",
      "sender-country",
      "sender-state-or-province",
      "variable-get",
      "variable-set",
      "variable-input",
      "user-field-get",
      "user-field-input",
      "sequence-ref",
      "expression",
      "text-input",
      "drop-down",
      "placeholder",
      "conditional-text",
      "hidden-text",
      "reference-ref",
      "bookmark-ref",
      "note-ref",
      "page-variable-get",
      "page-variable-set",
      "page-continuation",
      "editing-cycles",
      "editing-duration",
      "creation-date",
      "creation-time",
      "print-date",
      "print-time",
      "printed-by",
      "modification-date",
      "modification-time",
      "word-count",
      "character-count",
      "paragraph-count",
      "table-count",
      "image-count",
      "object-count",
      "sheet-name",
      "database-display",
      "database-name",
      "database-next",
      "database-row-number",
      "database-row-select",
      "script",
      "execute-macro",
      "dde-connection",
      "measure",
      "table-formula",
      "bibliography-mark",
      "meta-field"
    )

    // Marks in the text that Ember does not keep.
    private val quiet = Set(
      "soft-page-break",
      "change",
      "change-start",
      "change-end",
      "toc-mark",
      "toc-mark-start",
      "toc-mark-end",
      "alphabetical-index-mark",
      "alphabetical-index-mark-start",
      "alphabetical-index-mark-end",
      "user-index-mark",
      "user-index-mark-start",
      "user-index-mark-end",
      "reference-mark",
      "reference-mark-start",
      "reference-mark-end"
    )

    /** The date and time picture of a data style. */
    private def patternOf(name: Option[String], scope: Scope): String =
      val style = name.flatMap(found =>
        scope.data
          .get(found)
          .orElse(
            officeStyles.find(element =>
              (element.name == number("date-style") || element.name == number("time-style")) &&
                element.attr(Odf.style("name")).contains(found)
            )
          )
      )
      style.fold("yyyy-MM-dd") { found =>
        def long(element: XElem) = element.attr(number("style")).contains("long")
        val parts                = found.elements.flatMap { element =>
          element.name match
            case XName(Number, "day")         => Some(DatePart.Day(long(element)))
            case XName(Number, "day-of-week") => Some(DatePart.Weekday(long(element)))
            case XName(Number, "month")       =>
              Some(DatePart.Month(long(element), element.attr(number("textual")).contains("true")))
            case XName(Number, "year")    => Some(DatePart.Year(long(element)))
            case XName(Number, "hours")   => Some(DatePart.Hours(long(element)))
            case XName(Number, "minutes") => Some(DatePart.Minutes(long(element)))
            case XName(Number, "seconds") => Some(DatePart.Seconds(long(element)))
            case XName(Number, "am-pm")   => Some(DatePart.AmPm)
            case XName(Number, "text")    => Some(DatePart.Literal(element.text))
            case _                        => None
        }
        val pattern = datePattern(parts, parts.contains(DatePart.AmPm))
        if pattern.isEmpty then "yyyy-MM-dd" else pattern
      }

    /** The inline content of one paragraph: OpenDocument's white space collapsed as its readers
      * collapse it, the runs of one formatting as one text node.
      */
    private final class Inlines(scope: Scope):
      private var out      = Vector.newBuilder[NodeId]
      private val pending  = new java.lang.StringBuilder
      private var marksNow = MarkSet.empty
      // White space at the start of a paragraph and after white space is no content.
      private var afterSpace = true

      def result: Vector[NodeId] =
        flush()
        out.result()

      private def flush(): Unit =
        if pending.length > 0 then
          out += add(TextNode(nextId(), pending.toString, marksNow))
          pending.setLength(0)

      private def append(value: String, marks: MarkSet): Unit =
        if value.nonEmpty then
          if marks != marksNow then
            flush()
            marksNow = marks
          pending.append(value)

      private def node(make: NodeId => EditorNode): Unit =
        flush()
        out += add(make(nextId()))
        afterSpace = false

      private def collect(body: => Unit): Vector[NodeId] =
        flush()
        val saved = out
        out = Vector.newBuilder[NodeId]
        body
        flush()
        val inner = out.result()
        out = saved
        inner

      private def characters(value: String, marks: MarkSet): Unit =
        val builder = new java.lang.StringBuilder
        value.foreach { c =>
          if c == ' ' || c == '\t' || c == '\n' || c == '\r' then
            if !afterSpace then
              builder.append(' ')
              afterSpace = true
          else
            builder.append(c)
            afterSpace = false
        }
        append(builder.toString, marks)

      def read(children: Vector[XNode], marks: MarkSet): Unit =
        children.foreach {
          case found: XText => characters(found.value, marks)
          case found: XElem => element(found, marks)
        }

      private def literal(value: String, marks: MarkSet): Unit =
        append(value, marks)
        afterSpace = false

      private def field(kind: FieldKind, element: XElem, marks: MarkSet): Unit =
        if fielded then node(FieldNode(_, kind, marks, element.text))
        else literal(element.text, marks)

      private def element(element: XElem, marks: MarkSet): Unit =
        element.name match
          case XName(Text, local) =>
            local match
              case "s" =>
                val count = element
                  .attr(text("c"))
                  .flatMap(_.toIntOption)
                  .map(found => math.max(1, math.min(found, 1000)))
                  .getOrElse(1)
                literal(" " * count, marks)
              case "tab"         => literal("\t", marks)
              case "line-break"  => node(BreakNode(_, BreakKind.Hard, marks))
              case "span"        => read(element.children, spanMarks(element, marks))
              case "a"           => link(element, marks)
              case "note"        => note(element, marks)
              case "page-number" =>
                if element.attr(text("select-page")).exists(_ != "current") then
                  lose(DocxLossKind.DroppedProperty, "the number of the page before or after")
                field(FieldKind.PageNumber, element, marks)
              case "page-count"    => field(FieldKind.PageCount, element, marks)
              case "date" | "time" =>
                if element.attr(text("fixed")).contains("true") then literal(element.text, marks)
                else
                  field(
                    FieldKind.DateTime(patternOf(element.attr(style("data-style-name")), scope)),
                    element,
                    marks
                  )
              case "sequence" =>
                element.attr(text("name")).filter(_.nonEmpty) match
                  case Some(name) => field(FieldKind.Sequence(name), element, marks)
                  case None       => literal(element.text, marks)
              case "user-defined" =>
                element.attr(text("name")).map(_.trim.toLowerCase).filter(userProperties) match
                  case Some(name) => field(FieldKind.DocumentProperty(name), element, marks)
                  case None       =>
                    lose(DocxLossKind.DroppedProperty, "a field of OpenDocument, read as its text")
                    literal(element.text, marks)
              case other if propertyFields.contains(other) =>
                field(FieldKind.DocumentProperty(propertyFields(other)), element, marks)
              case other if textFields(other) =>
                lose(DocxLossKind.DroppedProperty, "a field of OpenDocument, read as its text")
                literal(element.text, marks)
              case "bookmark" | "bookmark-start" | "bookmark-end" =>
                lose(DocxLossKind.DroppedProperty, "bookmarks")
              case other if quiet(other) => ()
              case "ruby"                =>
                lose(DocxLossKind.DroppedProperty, "the reading of ruby text")
                element.child(text("ruby-base")).foreach(found => read(found.children, marks))
              case "hidden-paragraph" =>
                lose(DocxLossKind.DroppedProperty, "a field of OpenDocument, read as its text")
              case _ => read(element.children, marks)
          case XName(Draw, "frame") => frame(element, marks)
          case XName(Draw, "custom-shape" | "rect")
              if element.elements.exists(found => textual(found.name)) =>
            // LibreOffice writes a Word text box it read from DOCX as a shape with text (D-WL251).
            lose(DocxLossKind.DroppedProperty, "the outline of a shape, read as a text box")
            frame(
              element.copy(
                name = draw("frame"),
                children = Vector(
                  XElem(
                    draw("text-box"),
                    children = element.elements.filter(found => textual(found.name))
                  )
                )
              ),
              marks
            )
          case XName(Draw, "a") =>
            lose(DocxLossKind.DroppedProperty, "the link of a picture")
            read(element.children, marks)
          case XName(Office, "annotation") =>
            lose(DocxLossKind.DroppedContent, "comments")
          case XName(Office, "annotation-end") => ()
          case XName(Draw, _)                  => lose(DocxLossKind.DroppedContent, "a drawing")
          case _                               => read(element.children, marks)

      private def spanMarks(element: XElem, marks: MarkSet): MarkSet =
        element.attr(text("style-name")) match
          case None       => marks
          case Some(name) =>
            scope.auto("text", name) match
              case Some(auto) =>
                val character = auto.attr(style("parent-style-name")).flatMap(textIds.get)
                val styled = character.fold(marks)(id => overlay(marks, Vector(CharacterStyle(id))))
                overlay(
                  styled,
                  auto.child(style("text-properties")).toVector.flatMap(OdtProps.readText(_, fonts))
                )
              case None =>
                textIds.get(name).fold(marks)(id => overlay(marks, Vector(CharacterStyle(id))))

      private def link(element: XElem, marks: MarkSet): Unit =
        val href   = element.attr(xlink("href")).getOrElse("")
        val target = if linked then links.parse(href).toOption else None
        target match
          case Some(url) =>
            val inner = collect(read(element.children, marks))
            if inner.nonEmpty then
              out += add(
                LinkNode(
                  nextId(),
                  inner,
                  LinkTarget(url, element.attr(office("title")).filter(_.nonEmpty))
                )
              )
          case None =>
            if href.nonEmpty then
              lose(DocxLossKind.DroppedProperty, "a link the link policy refuses, read as its text")
            read(element.children, marks)

      private def note(element: XElem, marks: MarkSet): Unit =
        if !noted then lose(DocxLossKind.DroppedContent, "a footnote or an endnote")
        else
          val kind =
            if element.attr(text("note-class")).contains("endnote") then NoteKind.Endnote
            else NoteKind.Footnote
          val read  = blocks(element.child(text("note-body")).toVector.flatMap(_.elements), scope)
          val story = if read.nonEmpty then read else Vector(emptyParagraph())
          node(NoteNode(_, kind, story, marks))

      private def textual(name: XName): Boolean =
        name == text("p") || name == text("h") || name == text("list") || name == table("table")

      // A picture's turn and crop as LibreOffice writes them (WL11): `draw:transform`'s `rotate`, and
      // `fo:clip` in the frame's automatic style, in lengths of the picture at 96 pixels to the inch.
      private def look(element: XElem, size: Option[(Int, Int)]): Vector[FormatProperty] =
        val turn = element
          .attr(draw("transform"))
          .flatMap(OdtImport.rotation)
          .flatMap(PictureRotation.ofDegrees)
        val crop =
          for
            name           <- element.attr(draw("style-name"))
            found          <- scope.auto("graphic", name)
            properties     <- found.child(style("graphic-properties"))
            clip           <- properties.attr(fo("clip"))
            (across, down) <- size
            crop           <- OdtImport.crop(clip, across, down)
          yield crop
        turn.toVector ++ crop.toVector

      private def frame(element: XElem, marks: MarkSet): Unit =
        val anchor = element.attr(text("anchor-type")).getOrElse("paragraph")
        val width  = element.attr(svg("width")).flatMap(parseLength).filter(_.toEmu > 0)
        val height = element
          .attr(svg("height"))
          .orElse(element.attr(fo("min-height")))
          .flatMap(parseLength)
          .filter(_.toEmu > 0)
        val image   = element.child(draw("image"))
        val textBox = element.child(draw("text-box"))
        if element.child(draw("object")).nonEmpty || element.child(draw("object-ole")).nonEmpty then
          lose(
            DocxLossKind.DroppedContent,
            if image.nonEmpty then "an embedded object, read as its picture"
            else "an embedded object"
          )
        (image, textBox) match
          case (None, Some(box)) =>
            if !boxes then lose(DocxLossKind.DroppedContent, "a text box")
            else
              if anchor != "as-char" then
                lose(
                  DocxLossKind.DroppedProperty,
                  "the place of a floating text box, read in the line"
                )
              val read  = blocks(box.elements, scope)
              val story = if read.nonEmpty then read else Vector(emptyParagraph())
              node(
                TextBoxNode(
                  _,
                  width.getOrElse(Length.emu(Length.PerInch * 2)),
                  height.getOrElse(Length.emu(Length.PerInch)),
                  story
                )
              )
          case (Some(picture), _) =>
            val href = picture.attr(xlink("href")).getOrElse("")
            internal(href).flatMap(pictures.get) match
              case Some(Stored(reference, size)) if imaged =>
                if anchor != "as-char" then
                  lose(
                    DocxLossKind.DroppedProperty,
                    "the place of a floating picture, read in the line"
                  )
                def pixels(length: Option[Length]) =
                  length.flatMap(found =>
                    PositivePixels.parse(
                      math.max(1, math.round(found.toEmu.toDouble / Length.PerPixel).toInt)
                    )
                  )
                node(
                  ImageNode(
                    _,
                    reference,
                    element.child(svg("desc")).map(_.text).getOrElse(""),
                    element.child(svg("title")).map(_.text).filter(_.nonEmpty),
                    pixels(width),
                    pixels(height),
                    FormatSet.from(look(element, size)),
                    marks
                  )
                )
              case Some(_) => lose(DocxLossKind.DroppedContent, "a picture")
              case None    =>
                if internal(href).isEmpty && href.nonEmpty then
                  lose(DocxLossKind.DroppedContent, "a picture outside the file, never fetched")
                else lose(DocxLossKind.DroppedContent, "a picture of a kind Ember does not show")
          case (None, None) => lose(DocxLossKind.DroppedContent, "a drawing")

    // -----------------------------------------------------------------------------------------
    // Blocks
    // -----------------------------------------------------------------------------------------

    private val indexes = Set(
      "alphabetical-index",
      "illustration-index",
      "table-index",
      "object-index",
      "user-index",
      "bibliography"
    )

    private val declarations = Set(
      "sequence-decls",
      "variable-decls",
      "user-field-decls",
      "dde-connection-decls",
      "alphabetical-index-auto-mark-file",
      "soft-page-break"
    )

    private def blocks(elements: Vector[XElem], scope: Scope): Vector[NodeId] =
      elements.flatMap(block(_, scope, pageBefore = false))

    private def block(element: XElem, scope: Scope, pageBefore: Boolean): Vector[NodeId] =
      element.name match
        case XName(Text, "p")       => paragraph(element, scope, heading = false, pageBefore)
        case XName(Text, "h")       => paragraph(element, scope, heading = true, pageBefore)
        case XName(Text, "list")    => list(element, scope, 0, None)
        case XName(Table, "table")  => tableOf(element, scope)
        case XName(Text, "section") =>
          lose(DocxLossKind.DroppedProperty, "a section of the text, read as its content")
          blocks(element.elements, scope)
        case XName(Text, "table-of-content")      => tableOfContents(element, scope)
        case XName(Text, local) if indexes(local) =>
          lose(DocxLossKind.DroppedProperty, "an index, read as its text")
          element.child(text("index-body")).toVector.flatMap(body => blocks(body.elements, scope))
        case XName(Text, "index-title")        => blocks(element.elements, scope)
        case XName(Text, "numbered-paragraph") =>
          lose(
            DocxLossKind.DroppedProperty,
            "a numbered paragraph outside a list, read without its number"
          )
          blocks(element.elements, scope)
        case XName(Text, "tracked-changes") =>
          if element.elements.nonEmpty then
            lose(DocxLossKind.DroppedProperty, "tracked changes, read as accepted")
          Vector.empty
        case XName(Text, local) if declarations(local) => Vector.empty
        case XName(Office, "forms")                    => Vector.empty
        case XName(Draw, _)                            =>
          // A frame anchored to the page stands among the blocks: it goes into a paragraph of its own.
          val inline = new Inlines(scope)
          inline.read(Vector(element), MarkSet.empty)
          val content = inline.result
          if content.isEmpty then Vector.empty
          else Vector(add(ParagraphNode(nextId(), content)))
        case XName(_, local) =>
          lose(DocxLossKind.DroppedContent, s"an element `$local` of OpenDocument")
          Vector.empty

    private def tableOfContents(element: XElem, scope: Scope): Vector[NodeId] =
      if !tocs then
        lose(DocxLossKind.DroppedProperty, "a table of contents, read as its text")
        element.child(text("index-body")).toVector.flatMap(body => blocks(body.elements, scope))
      else
        val source = element.child(text("table-of-content-source"))
        val levels = source
          .flatMap(_.attr(text("outline-level")))
          .flatMap(_.toIntOption)
          .map(found => math.max(1, math.min(found, 9)))
          .getOrElse(3)
        val templates =
          source.toVector.flatMap(_.childrenNamed(text("table-of-content-entry-template")))
        val pages =
          templates.isEmpty || templates.exists(_.child(text("index-entry-page-number")).nonEmpty)
        val linksOn =
          templates.isEmpty || templates.exists(_.child(text("index-entry-link-start")).nonEmpty)
        Vector(add(TocNode(nextId(), TocSpec(levels, pages, linksOn))))

    // -----------------------------------------------------------------------------------------
    // Lists
    // -----------------------------------------------------------------------------------------

    /** The list style a paragraph's style names, its automatic style's or its named one's. */
    private def listStyleOfParagraph(element: XElem, scope: Scope): Option[String] =
      element.attr(text("style-name")).flatMap { name =>
        scope
          .auto("paragraph", name)
          .flatMap(auto =>
            auto
              .attr(style("list-style-name"))
              .orElse(
                auto.attr(style("parent-style-name")).flatMap(parent => namedListStyle(parent))
              )
          )
          .orElse(namedListStyle(name))
          .filter(_.nonEmpty)
      }

    private def namedListStyle(name: String): Option[String] =
      namedParagraphs
        .find(_.attr(style("name")).contains(name))
        .flatMap(_.attr(style("list-style-name")))

    /** A list without a style of its own takes the one its first paragraph's style names, as
      * OpenDocument says of `text:list`.
      */
    private def firstParagraphList(element: XElem, scope: Scope): Option[String] =
      element.elements
        .find(found => found.name == text("list-item") || found.name == text("list-header"))
        .flatMap(_.elements.headOption)
        .flatMap { first =>
          if first.name == text("p") || first.name == text("h") then
            listStyleOfParagraph(first, scope)
          else if first.name == text("list") then firstParagraphList(first, scope)
          else None
        }

    private def list(
        element: XElem,
        scope: Scope,
        depth: Int,
        outer: Option[NumberingId]
    ): Vector[NodeId] =
      val own = element
        .attr(text("style-name"))
        .orElse(Option.when(depth == 0)(firstParagraphList(element, scope)).flatten)
        .flatMap(listIdOf(_, scope))
      if depth > 0 && own.nonEmpty && own != outer then
        lose(DocxLossKind.DroppedProperty, "a list inside a list of another list style")
      val definition =
        (if depth == 0 then own else outer.orElse(own)).getOrElse(DefaultTemplate.Numbers)
      val entries = element.elements.filter(found =>
        found.name == text("list-item") || found.name == text("list-header")
      )
      def contentOf(entry: XElem): Vector[NodeId] =
        entry.elements.flatMap { child =>
          if child.name == text("list") then list(child, scope, depth + 1, Some(definition))
          else block(child, scope, pageBefore = false)
        }
      if !listed then
        lose(DocxLossKind.DroppedProperty, "lists, read as their paragraphs")
        entries.flatMap(contentOf)
      else if entries.isEmpty then Vector.empty
      else
        if entries.exists(_.name == text("list-header")) then
          lose(DocxLossKind.DroppedProperty, "an entry of a list without a number, read with one")
        if entries.drop(1).exists(_.attr(text("start-value")).nonEmpty) then
          lose(DocxLossKind.DroppedProperty, "a number an entry inside a list starts at")
        val level = definitionById.get(definition).flatMap(_.levels.lift(math.min(depth, 8)))
        val kind  = level.map(_.format) match
          case Some(NumberFormat.Bullet | NumberFormat.NoNumber) => ListKind.Unordered
          case _                                                 => ListKind.Ordered
        val continues = element.attr(text("continue-numbering")).contains("true") ||
          element.attr(text("continue-list")).exists(_.nonEmpty)
        val start = entries.headOption
          .flatMap(_.attr(text("start-value")))
          .flatMap(_.toIntOption)
          .filter(_ >= 1)
          .getOrElse(math.max(1, level.fold(1)(_.start)))
        val items = entries.map { entry =>
          val content  = contentOf(entry)
          val children = if content.nonEmpty then content else Vector(emptyParagraph())
          add(ListItemNode(nextId(), children))
        }
        val format =
          if depth == 0 then FormatSet.of(ListNumbering(definition, continues)) else FormatSet.empty
        Vector(add(ListNode(nextId(), items, kind, start, format = format)))

    // -----------------------------------------------------------------------------------------
    // Tables
    // -----------------------------------------------------------------------------------------

    private def repeated(element: XElem, attribute: XName, most: Int): Int =
      element
        .attr(attribute)
        .flatMap(_.toIntOption)
        .map(found => math.max(1, math.min(found, most)))
        .getOrElse(1)

    private def columnsIn(elements: Vector[XElem]): Vector[XElem] =
      elements.flatMap { found =>
        found.name match
          case XName(Table, "table-column") =>
            Vector.fill(repeated(found, table("number-columns-repeated"), 1024))(found)
          case XName(Table, "table-columns" | "table-header-columns" | "table-column-group") =>
            columnsIn(found.elements)
          case _ => Vector.empty
      }

    private def rowsIn(elements: Vector[XElem], header: Boolean): Vector[(XElem, Boolean)] =
      elements.flatMap { found =>
        found.name match
          case XName(Table, "table-header-rows") => rowsIn(found.elements, header = true)
          case XName(Table, "table-rows" | "table-row-group") => rowsIn(found.elements, header)
          case XName(Table, "table-row")                      =>
            Vector.fill(repeated(found, table("number-rows-repeated"), 100))((found, header))
          case _ => Vector.empty
      }

    private def cellFormat(cell: XElem, scope: Scope): Vector[FormatProperty] =
      cell
        .attr(table("style-name"))
        .flatMap(scope.auto("table-cell", _))
        .flatMap(_.child(style("table-cell-properties")))
        .toVector
        .flatMap { found =>
          def at(attribute: XName) = found.attr(attribute)
          def side(name: String)   =
            at(fo(s"border-$name"))
              .orElse(at(fo("border")))
              .flatMap(OdtProps.readBorder(_, None))
              .filter(_.style != BorderStyle.Nil)
          def padding(name: String) =
            at(fo(s"padding-$name"))
              .orElse(at(fo("padding")))
              .flatMap(parseLength)
              .filterNot(_.isNegative)
          val borders = CellBorders(side("top"), side("bottom"), side("left"), side("right"))
          val spaces  = Vector(padding("top"), padding("left"), padding("bottom"), padding("right"))
          Vector(
            at(fo("background-color"))
              .filter(_ != "transparent")
              .flatMap(parseColor)
              .map(CellShading(_)),
            at(style("vertical-align")).collect {
              case "top"    => CellVerticalAlignment(VerticalAlign.Top)
              case "middle" => CellVerticalAlignment(VerticalAlign.Center)
              case "bottom" => CellVerticalAlignment(VerticalAlign.Bottom)
            },
            Option.when(borders != CellBorders())(borders),
            Option.when(spaces.exists(_.nonEmpty))(
              CellMargins(
                CellSpace(
                  spaces(0).getOrElse(Length.zero),
                  spaces(1).getOrElse(Length.zero),
                  spaces(2).getOrElse(Length.zero),
                  spaces(3).getOrElse(Length.zero)
                )
              )
            )
          ).flatten
        }

    private def tableOf(element: XElem, scope: Scope): Vector[NodeId] =
      val rows  = rowsIn(element.elements, header = false)
      val cells = rows.map((row, _) =>
        row.elements
          .filter(found =>
            found.name == table("table-cell") || found.name == table("covered-table-cell")
          )
          .flatMap(found =>
            Vector.fill(repeated(found, table("number-columns-repeated"), 64))(found)
          )
      )
      def contentOf(cell: XElem): Vector[NodeId] = blocks(cell.elements, scope)
      if !tabled then
        lose(DocxLossKind.DroppedContent, "tables, read as their paragraphs")
        cells.flatten.filter(_.name == table("table-cell")).flatMap(contentOf)
      else if rows.isEmpty then Vector.empty
      else
        val count  = cells.map(_.length).max
        val widths = columnsIn(element.elements).map(column =>
          column
            .attr(table("style-name"))
            .flatMap(scope.auto("table-column", _))
            .flatMap(_.child(style("table-column-properties")))
            .flatMap(_.attr(style("column-width")))
            .flatMap(parseLength)
            .filter(_.toEmu > 0)
        )
        val columnWidths =
          Option
            .when(widths.length == count && count > 0 && widths.forall(_.nonEmpty))(widths.flatten)
        val properties = element
          .attr(table("style-name"))
          .flatMap(scope.auto("table", _))
          .flatMap(_.child(style("table-properties")))
        def at(attribute: XName) = properties.flatMap(_.attr(attribute))
        val align                = at(table("align"))
        val margins              = align.contains("margins")
        val absolute             = at(style("width")).flatMap(parseLength).filter(_.toEmu > 0)
        val sum                  = columnWidths.map(_.foldLeft(Length.zero)(_ + _))
        val width                =
          if margins then None
          else
            at(style("rel-width"))
              .flatMap(parsePercent)
              .filter(_ > 0)
              .map(percent => TableWidth(TableMeasure.Percent(percent)))
              .orElse(
                absolute
                  .filterNot(found =>
                    sum.exists(total => math.abs(total.toEmu - found.toEmu) <= Length.PerTwip * 20)
                  )
                  .map(found => TableWidth(TableMeasure.Fixed(found)))
              )
        val alignment = align.collect {
          case "center" => TableAlignment(TableAlign.Center)
          case "right"  => TableAlignment(TableAlign.End)
        }
        val indent = Option
          .when(align.contains("left"))(
            at(fo("margin-left")).flatMap(parseLength).filter(_.toEmu > 0)
          )
          .flatten
          .map(TableIndent(_))
        val rowIds = rows.indices.map { index =>
          val (row, header) = rows(index)
          val rowProperties = row
            .attr(table("style-name"))
            .flatMap(scope.auto("table-row", _))
            .flatMap(_.child(style("table-row-properties")))
          val height = rowProperties
            .flatMap(found =>
              found
                .attr(style("row-height"))
                .flatMap(parseLength)
                .filter(_.toEmu > 0)
                .map(RowHeight(_, HeightRule.Exactly))
                .orElse(
                  found
                    .attr(style("min-row-height"))
                    .flatMap(parseLength)
                    .filter(_.toEmu > 0)
                    .map(RowHeight(_))
                )
            )
          val together = rowProperties
            .flatMap(_.attr(fo("keep-together")))
            .filter(_ == "always")
            .map(_ => RowKeepTogether(true))
          val cellIds = cells(index).map { cell =>
            if cell.name == table("covered-table-cell") then
              add(TableCellNode(nextId(), Vector(emptyParagraph()), format = FormatSet.of(Covered)))
            else
              val content = contentOf(cell)
              val spans   = Vector(
                Option.when(repeated(cell, table("number-columns-spanned"), 1000) > 1)(
                  ColumnSpan(repeated(cell, table("number-columns-spanned"), 1000))
                ),
                Option.when(repeated(cell, table("number-rows-spanned"), 10000) > 1)(
                  RowSpan(repeated(cell, table("number-rows-spanned"), 10000))
                )
              ).flatten
              add(
                TableCellNode(
                  nextId(),
                  if content.nonEmpty then content else Vector(emptyParagraph()),
                  format = FormatSet.from(cellFormat(cell, scope) ++ spans)
                )
              )
          } ++ Vector.fill(count - cells(index).length)(
            add(TableCellNode(nextId(), Vector(emptyParagraph())))
          )
          add(
            TableRowNode(
              nextId(),
              cellIds,
              FormatSet.from(
                height.toVector ++ together ++ Option.when(header)(RepeatHeaderRow(true))
              )
            )
          )
        }.toVector
        Vector(
          add(
            TableNode(
              nextId(),
              rowIds,
              header = false,
              Vector.fill(count)(ColumnAlignment.Default),
              FormatSet.from(
                width.toVector ++ alignment ++ indent ++ columnWidths.map(ColumnWidths(_))
              )
            )
          )
        )

    // -----------------------------------------------------------------------------------------
    // The body and its sections
    // -----------------------------------------------------------------------------------------

    /** The page style a block of the body begins, and the number its first page has. */
    private def masterOf(element: XElem): (Option[String], Option[Int]) =
      element.name match
        case XName(Text, "p" | "h") =>
          val read = paragraphStyle(element.attr(text("style-name")), contentScope)
          (read.master, read.pageNumber)
        case XName(Table, "table") =>
          val found = element.attr(table("style-name")).flatMap(contentScope.auto("table", _))
          (
            found.flatMap(_.attr(style("master-page-name"))).filter(_.nonEmpty),
            found
              .flatMap(_.child(style("table-properties")))
              .flatMap(_.attr(style("page-number")))
              .flatMap(_.toIntOption)
              .filter(_ >= 0)
          )
        case _ => (None, None)

    private def flattened(elements: Vector[XElem]): Vector[XElem] =
      elements.flatMap { found =>
        if found.name == text("section") then
          lose(DocxLossKind.DroppedProperty, "a section of the text, read as its content")
          flattened(found.elements)
        else Vector(found)
      }

    private def body(): (Vector[NodeId], Option[FirstSectionNode]) =
      val elements = flattened(
        content.child(office("body")).flatMap(_.child(office("text"))).toVector.flatMap(_.elements)
      )
      val contentful = (found: XElem) =>
        found.name match
          case XName(Text, "p" | "h" | "list" | "table-of-content") => true
          case XName(Table, "table")                                => true
          case _                                                    => false
      val firstIndex   = elements.indexWhere(contentful)
      val top          = Vector.newBuilder[NodeId]
      var current      = Option.empty[String]
      var first        = Option.empty[(Option[String], Option[Int])]
      var firstStories = Option.empty[Vector[NodeId]]
      elements.zipWithIndex.foreach { (element, index) =>
        val (master, start) = masterOf(element)
        if index == firstIndex then
          current = master.orElse(defaultMaster)
          first = Some((current, start))
          firstStories =
            Some(if sectioned then current.toVector.flatMap(storiesOf) else Vector.empty)
          top ++= block(element, contentScope, pageBefore = false)
        else
          master match
            case Some(name) if sectioned && (!current.contains(name) || start.nonEmpty) =>
              current = Some(name)
              top += add(
                SectionNode(
                  nextId(),
                  FormatSet.from(
                    setupOf(name) ++ Vector(
                      PageNumbering(numberFormatOf(name), start)
                    ) ++ lineNumbering
                  ),
                  storiesOf(name)
                )
              )
              top ++= block(element, contentScope, pageBefore = false)
            case Some(_) => top ++= block(element, contentScope, pageBefore = true)
            case None    => top ++= block(element, contentScope, pageBefore = false)
      }
      val (firstMaster, firstStart) = first.getOrElse((defaultMaster, None))
      val section                   =
        if !sectioned then
          if masters.exists(master =>
              Vector("header", "footer").exists(local => visible(master.child(style(local))))
            )
          then lose(DocxLossKind.DroppedContent, "pages, headers and footers")
          None
        else
          Some(
            FirstSectionNode(
              FirstSectionNode.fixedId,
              FormatSet.from(
                firstMaster.toVector.flatMap(setupOf) ++
                  firstMaster.map(name => PageNumbering(numberFormatOf(name), firstStart)) ++
                  Option.when(oddEven)(OddEvenPages(true)) ++ hyphenation ++ lineNumbering
              ),
              firstStories.getOrElse(firstMaster.toVector.flatMap(storiesOf))
            )
          )
      val blocks = top.result()
      (if blocks.nonEmpty then blocks else Vector(emptyParagraph()), section)

    // -----------------------------------------------------------------------------------------
    // Metadata and the document
    // -----------------------------------------------------------------------------------------

    private def metadata: Option[MetadataNode] =
      metaTree.flatMap(_.child(office("meta"))).flatMap { found =>
        def one(name: XName) = found.child(name).map(_.text.trim).filter(_.nonEmpty)
        val keywords = found.childrenNamed(meta("keyword")).map(_.text.trim).filter(_.nonEmpty)
        val users    = found
          .childrenNamed(meta("user-defined"))
          .flatMap(user => user.attr(meta("name")).map(_.trim.toLowerCase -> user.text.trim))
          .filter((name, value) => userProperties(name) && value.nonEmpty)
        val values = Vector(
          "title"       -> one(dc("title")),
          "subject"     -> one(dc("subject")),
          "description" -> one(dc("description")),
          "creator"     -> one(meta("initial-creator")).orElse(one(dc("creator"))),
          "keywords"    -> Option.when(keywords.nonEmpty)(keywords.mkString(", "))
        ).collect { case (name, Some(value)) => name -> value } ++ users
        Option.when(values.nonEmpty)(MetadataNode.of(values.toMap))
      }

    def build: Either[DocxError, Document] =
      taken ++= Vector(
        StyleSheetNode.fixedId,
        NumberingSheetNode.fixedId,
        MetadataNode.fixedId,
        FirstSectionNode.fixedId
      )
      taken ++= styleNodes.map(_.id) ++ definitions.map(_.id)
      if officeStyles
          .find(_.name == text("outline-style"))
          .exists(
            _.childrenNamed(text("outline-level-style"))
              .exists(_.attr(style("num-format")).exists(_.nonEmpty))
          )
      then lose(DocxLossKind.DroppedProperty, "the numbers of headings")
      // Ember's default tab stops stand every half inch, as Word's (TabLayout.DefaultInterval).
      officeStyles
        .find(found =>
          found.name == style("default-style") && found.attr(style("family")).contains("paragraph")
        )
        .flatMap(_.child(style("paragraph-properties")))
        .flatMap(_.attr(style("tab-stop-distance")))
        .flatMap(parseLength)
        .filter(distance =>
          math.abs(distance.toEmu - TabLayout.DefaultInterval.toEmu) > Length.PerTwip
        )
        .foreach(_ => lose(DocxLossKind.DroppedProperty, "the distance of default tab stops"))
      val sheetNode      = StyleSheetNode.of(defaults, styleNodes)
      val numberingSheet = NumberingSheetNode.of(definitions)
      val (top, section) = body()
      val data           = metadata
      val headId         = nextId()
      val rootId         = nextId()
      val head           = HeadNode(
        headId,
        Vector(sheetNode.id, numberingSheet.id) ++ data.map(_.id) ++ section.map(_.id)
      )
      val all = Vector(RootNode(rootId, top), head, sheetNode, numberingSheet) ++ styleNodes ++
        definitions ++ data ++ section ++ nodes
      Document
        .build(schema, rootId, all, Some(headId))
        .left
        .map(violations =>
          DocxError.BadPackage(
            s"the mapped document is not valid: ${violations.headOption.fold("")(_.toString.take(200))}"
          )
        )
