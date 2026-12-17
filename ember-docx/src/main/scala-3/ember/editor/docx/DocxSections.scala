package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.NumberFormat
import ember.editor.section.*

/** What a file said of a section that Ember does not model (DX3, D-WL179): a `w:sectPr` with what
  * Ember does not map of it. The references of its headers and footers stay in it, with their ids:
  * they tie each story of the section to the part it came from, so that the export writes the story
  * back into that part under the same relationship. The twin of [[DocxParagraphExtras]], kept on
  * the section's node beside its page setup.
  */
final case class DocxSectionExtras(xml: String) extends SectionCarrier:
  def propertyId: PropertyId = DocxSectionExtras.propertyId

object DocxSectionExtras extends PropertyType[DocxSectionExtras]:
  val propertyId: PropertyId = PropertyId("ember.docx.section-extras/1")

  def project(property: FormatProperty): Option[DocxSectionExtras] = property match
    case extras: DocxSectionExtras => Some(extras)
    case _                         => None

/** `w:sectPr` to a section's page setup and back (docs/WORD-LEVEL-PLAN.md, appendix B, DX3 step 1):
  * how the section begins, the size and margins of its pages, their numbers, its columns, where its
  * text stands on the page and whether its first page has headers of its own. Everything else of
  * the element stays in the section's carrier and is written back as the file wrote it.
  */
private[docx] object DocxSections:

  import Field.{element, value}

  /** CT_SectPr: the order of a section's properties. Headers and footers are one choice of the
    * schema, in the order the file has them, which Word mixes.
    */
  val order: Map[String, Int] = Props.ranks(
    "headerReference footnotePr endnotePr type pgSz pgMar paperSrc pgBorders " +
      "lnNumType pgNumType cols formProt vAlign noEndnote titlePg textDirection bidi rtlGutter " +
      "docGrid printerSettings sectPrChange"
  ) + ("footerReference" -> 0)

  private val starts: Vector[(String, SectionStart)] = Vector(
    "nextPage"   -> SectionStart.NextPage,
    "continuous" -> SectionStart.Continuous,
    "evenPage"   -> SectionStart.EvenPage,
    "oddPage"    -> SectionStart.OddPage,
    "nextColumn" -> SectionStart.NextColumn
  )

  private val pageFormats: Vector[(String, NumberFormat)] = Vector(
    "decimal"     -> NumberFormat.Decimal,
    "decimalZero" -> NumberFormat.DecimalZero,
    "lowerLetter" -> NumberFormat.LowerLetter,
    "upperLetter" -> NumberFormat.UpperLetter,
    "lowerRoman"  -> NumberFormat.LowerRoman,
    "upperRoman"  -> NumberFormat.UpperRoman
  )

  private val aligns: Vector[(String, PageAlign)] = Vector(
    "top"    -> PageAlign.Top,
    "center" -> PageAlign.Center,
    "both"   -> PageAlign.Justify,
    "bottom" -> PageAlign.Bottom
  )

  private def twips(e: XElem, name: String): Option[Length] =
    e.attr(Wml.w(name)).flatMap(Values.twips)

  private def text(length: Length): String = Values.twipsText(length)

  private def magnitude(length: Length): Length = if length.isNegative then -length else length

  /** `w:type`: how the section begins; Word's default is a new page. */
  val typeField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "type"
    def owns(value: FormatProperty) = value.propertyId == SectionBreak.propertyId
    def read(e: XElem)              = value(e) match
      case None       => Vector(SectionBreak(SectionStart.NextPage))
      case Some(name) => starts.find(_._1 == name).map(found => SectionBreak(found._2)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(SectionBreak.project).headOption.flatMap { found =>
        starts.find(_._2 == found.start).map(pair => element(local, "val" -> pair._1))
      }

  /** `w:pgSz`: Word's `orient` only follows the two lengths, as [[PageSize]] says. */
  val sizeField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "pgSz"
    def owns(value: FormatProperty) = value.propertyId == PageSize.propertyId
    def read(e: XElem)              =
      (for
        width  <- twips(e, "w")
        height <- twips(e, "h")
        if width.toEmu > 0 && height.toEmu > 0
      yield PageSize(width, height)).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(PageSize.project).headOption.map { size =>
        val lengths = Vector("w" -> text(size.width), "h" -> text(size.height))
        element(local, (if size.landscape then lengths :+ ("orient" -> "landscape") else lengths)*)
      }

  /** `w:pgMar`. A negative top or bottom margin, which Word keeps from growing with the header, is
    * the margin of its size: the file's element is written back while the value is the same.
    */
  val marginsField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "pgMar"
    def owns(value: FormatProperty) = value.propertyId == PageMargins.propertyId
    def read(e: XElem)              =
      def at(names: String*): Length =
        names.iterator
          .flatMap(name => twips(e, name))
          .nextOption()
          .map(magnitude)
          .getOrElse(Length.zero)
      Vector(
        PageMargins(
          top = at("top"),
          bottom = at("bottom"),
          start = at("left", "start"),
          end = at("right", "end"),
          header = at("header"),
          footer = at("footer"),
          gutter = at("gutter")
        )
      )
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(PageMargins.project).headOption.map { margins =>
        element(
          local,
          "top"    -> text(margins.top),
          "right"  -> text(margins.end),
          "bottom" -> text(margins.bottom),
          "left"   -> text(margins.start),
          "header" -> text(margins.header),
          "footer" -> text(margins.footer),
          "gutter" -> text(margins.gutter)
        )
      }

  /** `w:pgNumType`: the format of the page numbers and where they start again. A format Ember does
    * not have stays in the carrier.
    */
  val numberingField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "pgNumType"
    def owns(value: FormatProperty) = value.propertyId == PageNumbering.propertyId
    def read(e: XElem)              =
      val format = e.attr(Wml.w("fmt")) match
        case None       => Some(NumberFormat.Decimal)
        case Some(name) => pageFormats.find(_._1 == name).map(_._2)
      val start = e.attr(Wml.w("start")).map(Values.int(_).filter(_ >= 0))
      (format, start) match
        case (Some(found), None)              => Vector(PageNumbering(found))
        case (Some(found), Some(Some(first))) => Vector(PageNumbering(found, Some(first)))
        case _                                => Vector.empty
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(PageNumbering.project).headOption.map { numbering =>
        val format = Option
          .when(numbering.format != NumberFormat.Decimal)(numbering.format)
          .flatMap(found => pageFormats.find(_._2 == found))
          .map(pair => "fmt" -> pair._1)
        element(local, (format.toVector ++ numbering.start.map(n => "start" -> n.toString))*)
      }

  /** Word's space between columns where `w:cols` gives none: half an inch. */
  private val defaultSpace: Length = Length.twips(720)

  /** `w:cols`: equal columns by their number, or each with its width and the space after it. */
  val columnsField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "cols"
    def owns(value: FormatProperty) = value.propertyId == SectionColumns.propertyId
    def read(e: XElem)              =
      val columns   = e.elements.filter(_.name == Wml.w("col"))
      val space     = twips(e, "space").filterNot(_.isNegative).getOrElse(defaultSpace)
      val separator = e.attr(Wml.w("sep")).exists(found => Values.onOff(Some(found)))
      val unequal   =
        columns.nonEmpty && e.attr(Wml.w("equalWidth")).exists(found => !Values.onOff(Some(found)))
      if unequal then
        val widths = columns.flatMap(twips(_, "w"))
        val spaces =
          columns.init.map(twips(_, "space").filterNot(_.isNegative).getOrElse(Length.zero))
        Option
          .when(
            widths.length == columns.length && widths.forall(_.toEmu > 0) && columns.length <= 45
          )(SectionColumns(columns.length, space, separator, widths, spaces))
          .toVector
      else
        val count = e.attr(Wml.w("num")).map(Values.int) match
          case None        => Some(1)
          case Some(found) => found
        count
          .filter(n => n >= 1 && n <= 45)
          .map(n => SectionColumns(n, space, separator))
          .toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(SectionColumns.project).headOption.map { columns =>
        val attributes = Vector("space" -> text(columns.space)) ++
          Option.when(columns.count > 1 || !columns.equal)("num" -> columns.count.toString) ++
          Option.when(columns.separator)("sep" -> "1") ++
          Option.when(!columns.equal)("equalWidth" -> "0")
        val each =
          if columns.equal then Vector.empty
          else
            columns.widths.indices.toVector.map { index =>
              element(
                "col",
                (Vector("w" -> text(columns.widths(index))) ++
                  columns.spaces.lift(index).map(space => "space" -> text(space)))*
              )
            }
        element(local, attributes*).copy(children = each)
      }

  /** `w:vAlign`: where the text stands between the top and the bottom margin. */
  val alignField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "vAlign"
    def owns(value: FormatProperty) = value.propertyId == PageVerticalAlignment.propertyId
    def read(e: XElem)              =
      value(e)
        .flatMap(name => aligns.find(_._1 == name))
        .map(pair => PageVerticalAlignment(pair._2))
        .toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values.flatMap(PageVerticalAlignment.project).headOption.flatMap { found =>
        aligns.find(_._2 == found.align).map(pair => element(local, "val" -> pair._1))
      }

  private val restarts: Vector[(String, LineNumberRestart)] = Vector(
    "newPage"    -> LineNumberRestart.EachPage,
    "newSection" -> LineNumberRestart.EachSection,
    "continuous" -> LineNumberRestart.Continuous
  )

  /** `w:lnNumType`: line numbers (WL9). A missing `countBy` numbers no line, as in LibreOffice, and
    * `start` counts from 0, a first line numbered 1 having none (D-WL216). An element without line
    * numbers is written back only where the file had one; a value Ember cannot read leaves the
    * element in the carrier.
    */
  val lineNumbersField: Field[FormatProperty] = new Field[FormatProperty]:
    val local                       = "lnNumType"
    def owns(value: FormatProperty) = value.propertyId == LineNumbering.propertyId
    def read(e: XElem)              =
      def number(name: String): Option[Option[Int]] = e.attr(Wml.w(name)) match
        case None      => Some(None)
        case Some(raw) => raw.trim.toIntOption.map(Some(_))
      (for
        countBy  <- number("countBy")
        start    <- number("start")
        distance <- e.attr(Wml.w("distance")) match
          case None    => Some(None)
          case Some(_) => twips(e, "distance").map(Some(_))
        restart <- e.attr(Wml.w("restart")) match
          case None       => Some(LineNumberRestart.EachPage)
          case Some(name) => restarts.find(_._1 == name).map(_._2)
        value <-
          try Some(LineNumbering(countBy.getOrElse(0), start.getOrElse(0) + 1, distance, restart))
          catch case _: EditorContractViolation => None
      yield value).toVector
    def write(values: Vector[FormatProperty], original: Option[XElem]) =
      values
        .flatMap(LineNumbering.project)
        .headOption
        .filter(found => found != LineNumbering.off || original.isDefined)
        .map { found =>
          val attributes = Vector(
            Some("countBy"                        -> found.countBy.toString),
            Option.when(found.start != 1)("start" -> (found.start - 1).toString),
            found.distance.map(distance => "distance" -> text(distance)),
            restarts
              .find(_._2 == found.restart)
              .filter(_._2 != LineNumberRestart.EachPage)
              .map(pair => "restart" -> pair._1)
          ).flatten
          element(local, attributes*)
        }

  /** The properties of a section Ember maps, in the order of CT_SectPr. */
  val fields: Vector[Field[FormatProperty]] = Vector(
    typeField,
    sizeField,
    marginsField,
    lineNumbersField,
    numberingField,
    columnsField,
    alignField,
    Field.switch("titlePg", TitlePage, TitlePage(_), _.on)
  )

  /** The fields of a section: the first begins the document, and how it begins stays in its
    * carrier.
    */
  private def fieldsOf(first: Boolean): Vector[Field[FormatProperty]] =
    if first then fields.filterNot(_ eq typeField) else fields

  def isReference(element: XElem): Boolean =
    element.name == Wml.w("headerReference") || element.name == Wml.w("footerReference")

  /** The role and variant a header or footer reference names. */
  def slotOf(reference: XElem): Option[(HeaderFooterRole, HeaderFooterVariant)] =
    val role =
      if reference.name == Wml.w("headerReference") then Some(HeaderFooterRole.Header)
      else if reference.name == Wml.w("footerReference") then Some(HeaderFooterRole.Footer)
      else None
    val variant = reference.attr(Wml.w("type")) match
      case None | Some("default") => Some(HeaderFooterVariant.Default)
      case Some("first")          => Some(HeaderFooterVariant.First)
      case Some("even")           => Some(HeaderFooterVariant.Even)
      case Some(_)                => None
    role.zip(variant)

  /** A reference to a header or footer under a relationship of the main part. */
  def reference(role: HeaderFooterRole, variant: HeaderFooterVariant, id: String): XElem =
    val local = role match
      case HeaderFooterRole.Header => "headerReference"
      case HeaderFooterRole.Footer => "footerReference"
    val kind = variant match
      case HeaderFooterVariant.Default => "default"
      case HeaderFooterVariant.First   => "first"
      case HeaderFooterVariant.Even    => "even"
    XElem(Wml.w(local), Vector(XAttr(Wml.w("type"), kind), XAttr(Wml.r("id"), id)))

  /** The page setup a `w:sectPr` gives, with the carrier of the rest. */
  def read(sectPr: XElem, first: Boolean, fragment: XElem => String): Vector[FormatProperty] =
    val own   = fieldsOf(first)
    val clean = sectPr.copy(attributes = BodyReader.kept(sectPr.attributes))
    Props.values(Some(clean), own) :+
      DocxSectionExtras(fragment(Props.residue(clean, own, order)))

  /** `read`, the setup of a section after the first, with what its `w:sectPr` leaves out where that
    * is not what the section before has: Word takes a missing element as its default, Ember a
    * missing property as the section before's (D-WL79), so a section that leaves out its title page
    * after one that has it says that it has none. An element `sectPr` has whose value Ember cannot
    * read is no gap: it stays in the carrier, and the section keeps what it inherits.
    */
  def filled(
      read: Vector[FormatProperty],
      before: PageSetup,
      sectPr: XElem
  ): Vector[FormatProperty] =
    val ids                 = read.map(_.propertyId).toSet
    def left(local: String) = sectPr.child(Wml.w(local)).isEmpty
    val gaps                = Vector(
      Option.when(
        left("cols") &&
          (before.columns.count != 1 || !before.columns.equal || before.columns.separator)
      )(SectionColumns(1, defaultSpace)),
      Option.when(left("pgNumType") && before.numbering != PageNumbering())(PageNumbering()),
      Option.when(left("vAlign") && before.verticalAlign != PageAlign.Top)(
        PageVerticalAlignment(PageAlign.Top)
      ),
      Option.when(left("titlePg") && before.titlePage)(TitlePage(false))
    ).flatten.filterNot(property => ids(property.propertyId))
    read ++ gaps

  /** The carrier's element of a section's setup. */
  def carrierOf(setup: FormatSet, limits: DocxLimits): Option[XElem] =
    setup
      .get(DocxSectionExtras.propertyId)
      .collect { case extras: DocxSectionExtras => extras.xml }
      .flatMap(xml => XmlTree.parse(xml, limits).toOption)

  /** A `w:sectPr` for these values, merged with the carrier the file had, its header and footer
    * references `references`.
    */
  def write(
      values: Vector[FormatProperty],
      carrier: Option[XElem],
      references: Vector[XElem],
      first: Boolean
  ): XElem =
    val original      = carrier.toVector.flatMap(_.elements).filterNot(isReference)
    val (children, _) = Field.merge(original, values, fieldsOf(first), order)
    carrier.getOrElse(element("sectPr")).copy(children = references ++ children)

  /** The values a section made in Ember says of its pages: its whole setup, without what Word takes
    * as given where an element is missing.
    */
  def effective(setup: PageSetup, start: Option[SectionStart]): Vector[FormatProperty] =
    Vector(
      start.filter(_ != SectionStart.NextPage).map(SectionBreak(_)),
      Some(setup.size),
      Some(setup.margins),
      Option.when(setup.numbering != PageNumbering())(setup.numbering),
      Option.when(setup.columns != SectionColumns.one)(setup.columns),
      Option.when(setup.verticalAlign != PageAlign.Top)(PageVerticalAlignment(setup.verticalAlign)),
      Option.when(setup.titlePage)(TitlePage(true))
    ).flatten

  /** The name of the element that stands where a section ends, until the export puts the section's
    * properties into the paragraph before it.
    */
  val Break: XName = XName("urn:ember:docx:section", "break")

  /** `elements` with every section break placed: its `w:sectPr` in the paragraph before it, or in a
    * paragraph of its own where none stands before it, as Word ends a section only with a paragraph
    * (DX3). Content controls and custom XML around blocks are entered.
    */
  def attach(elements: Vector[XElem]): Vector[XElem] =
    if !elements.exists(holdsBreak) then elements
    else
      val out           = Vector.newBuilder[XElem]
      var last          = Option.empty[XElem]
      def flush(): Unit =
        last.foreach(out += _)
        last = None
      elements.foreach { element =>
        if element.name == Break then
          val sectPr = element.elements.headOption.getOrElse(Field.element("sectPr"))
          last match
            case Some(paragraph) if paragraph.name == Wml.w("p") && !endsSection(paragraph) =>
              last = Some(withSection(paragraph, sectPr))
            case _ =>
              flush()
              last = Some(withSection(XElem(Wml.w("p")), sectPr))
        else
          flush()
          last = Some(entered(element))
      }
      flush()
      out.result()

  private def holdsBreak(element: XElem): Boolean =
    element.name == Break || ((element.name == Wml
      .w("sdt") || element.name == Wml.w("sdtContent") ||
      element.name == Wml.w("customXml")) && element.elements.exists(holdsBreak))

  private def entered(element: XElem): XElem =
    if !holdsBreak(element) then element
    else if element.name == Wml.w("sdt") then
      element.copy(children = element.children.map {
        case content: XElem if content.name == Wml.w("sdtContent") =>
          content.copy(children = attach(content.elements))
        case other => other
      })
    else element.copy(children = attach(element.elements))

  private def endsSection(paragraph: XElem): Boolean =
    paragraph.child(Wml.w("pPr")).exists(_.child(Wml.w("sectPr")).isDefined)

  private def withSection(paragraph: XElem, sectPr: XElem): XElem =
    paragraph.child(Wml.w("pPr")) match
      case Some(pPr) =>
        val sorted = Props.sorted(pPr.children :+ sectPr, Props.paragraphOrder)
        paragraph.copy(children = paragraph.children.map {
          case found: XElem if found eq pPr => pPr.copy(children = sorted)
          case other                        => other
        })
      case None =>
        paragraph.copy(children =
          XElem(Wml.w("pPr"), children = Vector(sectPr)) +: paragraph.children
        )

  // -------------------------------------------------------------------------------------------
  // The document's settings
  // -------------------------------------------------------------------------------------------

  /** CT_Settings: the order of the settings. */
  val settingsOrder: Map[String, Int] = Props.ranks(
    "writeProtection view zoom removePersonalInformation removeDateAndTime doNotDisplayPageBoundaries " +
      "displayBackgroundShape printPostScriptOverText printFractionalCharacterWidth printFormsData " +
      "embedTrueTypeFonts embedSystemFonts saveSubsetFonts saveFormsData mirrorMargins alignBordersAndEdges " +
      "bordersDoNotSurroundHeader bordersDoNotSurroundFooter gutterAtTop hideSpellingErrors hideGrammaticalErrors " +
      "activeWritingStyle proofState formsDesign attachedTemplate linkStyles stylePaneFormatFilter " +
      "stylePaneSortMethod documentType mailMerge revisionView trackRevisions doNotTrackMoves " +
      "doNotTrackFormatting documentProtection autoFormatOverride styleLockTheme styleLockQFSet defaultTabStop " +
      "autoHyphenation consecutiveHyphenLimit hyphenationZone doNotHyphenateCaps showEnvelope summaryLength " +
      "clickAndTypeStyle defaultTableStyle evenAndOddHeaders bookFoldRevPrinting bookFoldPrinting " +
      "bookFoldPrintingSheets drawingGridHorizontalSpacing drawingGridVerticalSpacing " +
      "displayHorizontalDrawingGridEvery displayVerticalDrawingGridEvery doNotUseMarginsForDrawingGridOrigin " +
      "drawingGridHorizontalOrigin drawingGridVerticalOrigin doNotShadeFormData noPunctuationKerning " +
      "characterSpacingControl printTwoOnOne strictFirstAndLastChars noLineBreaksAfter noLineBreaksBefore " +
      "savePreviewPicture doNotValidateAgainstSchema saveInvalidXml ignoreMixedContent " +
      "alwaysShowPlaceholderText doNotDemarcateInvalidXml saveXmlDataOnly useXSLTWhenSaving saveThroughXslt " +
      "showXMLTags alwaysMergeEmptyNamespace updateFields hdrShapeDefaults footnotePr endnotePr compat docVars " +
      "rsids mathPr attachedSchema themeFontLang clrSchemeMapping doNotIncludeSubdocsInStats " +
      "doNotAutoCompressPictures forceUpgrade captions readModeInkLockDown smartTagType schemaLibrary " +
      "shapeDefaults doNotEmbedSmartTags decimalSymbol listSeparator"
  )

  /** Whether the settings say that even pages have headers and footers of their own. */
  def oddEven(settings: Option[XElem]): Boolean =
    settings
      .flatMap(_.child(Wml.w("evenAndOddHeaders")))
      .exists(found => Values.onOff(value(found)))

  /** `settings` saying whether even pages have their own headers and footers: the file's element
    * while it says the same, else one in the settings' order or none.
    */
  def withOddEven(settings: XElem, on: Boolean): XElem =
    if oddEven(Some(settings)) == on then settings
    else
      val kept = settings.children.filter {
        case found: XElem => found.name != Wml.w("evenAndOddHeaders")
        case _            => true
      }
      settings.copy(children =
        if on then inserted(kept, element("evenAndOddHeaders"), settingsOrder) else kept
      )

  // The settings of hyphenation, in their order.
  private val hyphenationSettings =
    Vector("autoHyphenation", "consecutiveHyphenLimit", "hyphenationZone", "doNotHyphenateCaps")

  /** The document's hyphenation as the settings say it (WL9), `None` where they say nothing of it.
    * A zone or a limit Ember cannot read is Word's default, and the file's element stays as it
    * stands while the document's hyphenation is unchanged.
    */
  def hyphenation(settings: Option[XElem]): Option[Hyphenation] =
    settings.flatMap { found =>
      def child(local: String): Option[XElem] = found.child(Wml.w(local))
      Option.when(hyphenationSettings.exists(child(_).isDefined))(
        Hyphenation(
          auto = child("autoHyphenation").exists(element => Values.onOff(value(element))),
          zone = child("hyphenationZone")
            .flatMap(value)
            .flatMap(Values.twips)
            .filterNot(_.toEmu < 0),
          limit = child("consecutiveHyphenLimit")
            .flatMap(value)
            .flatMap(Values.int)
            .filter(n => n >= 0 && n <= 32767)
            .getOrElse(0),
          caps = !child("doNotHyphenateCaps").exists(element => Values.onOff(value(element)))
        )
      )
    }

  /** `settings` saying the document's hyphenation: the file's elements while they say the same,
    * else Word's form of it in the settings' order.
    */
  def withHyphenation(settings: XElem, wanted: Hyphenation): XElem =
    if hyphenation(Some(settings)).getOrElse(Hyphenation.off) == wanted then settings
    else
      val kept = settings.children.filter {
        case found: XElem => !hyphenationSettings.exists(local => found.name == Wml.w(local))
        case _            => true
      }
      val written = Vector(
        Option.when(wanted.auto)(element("autoHyphenation")),
        Option.when(wanted.limit > 0)(
          element("consecutiveHyphenLimit", "val" -> wanted.limit.toString)
        ),
        wanted.zone.map(zone => element("hyphenationZone", "val" -> Values.twipsText(zone))),
        Option.when(!wanted.caps)(element("doNotHyphenateCaps"))
      ).flatten
      settings.copy(children = written.foldLeft(kept)(inserted(_, _, settingsOrder)))

  /** `element` among `children` before the first that the order puts after it, the others as they
    * stand.
    */
  def inserted(children: Vector[XNode], element: XElem, order: Map[String, Int]): Vector[XNode] =
    val rank = order.getOrElse(element.name.local, order.size)
    val at   = children.indexWhere {
      case found: XElem =>
        found.name.namespace != Wml.W || order.getOrElse(found.name.local, order.size) > rank
      case _ => false
    }
    if at < 0 then children :+ element else (children.take(at) :+ element) ++ children.drop(at)
