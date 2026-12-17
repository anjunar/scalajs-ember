package ember.editor.docx

/** The names of a WordprocessingML package: namespaces with the prefixes they are known by, content
  * types and relationship types (ECMA-376 part 1, transitional; docs/WORD-LEVEL-PLAN.md, 5.10).
  *
  * The import reads the strict namespaces too and takes them for their transitional twins
  * ([[transitional]]), so that the mapping knows one vocabulary; the export writes transitional, as
  * Word does.
  */
private[docx] object Wml:

  val W   = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  val R   = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
  val WP  = "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
  val A   = "http://schemas.openxmlformats.org/drawingml/2006/main"
  val Pic = "http://schemas.openxmlformats.org/drawingml/2006/picture"
  val M   = "http://schemas.openxmlformats.org/officeDocument/2006/math"
  val V   = "urn:schemas-microsoft-com:vml"
  val O   = "urn:schemas-microsoft-com:office:office"
  val W14 = "http://schemas.microsoft.com/office/word/2010/wordml"
  val W15 = "http://schemas.microsoft.com/office/word/2012/wordml"
  val Mc  = XmlTree.Mc
  val Xml = XmlReader.XmlNamespace
  val CP  = "http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
  val DC  = "http://purl.org/dc/elements/1.1/"

  def w(local: String): XName = XName(W, local)
  def r(local: String): XName = XName(R, local)

  /** The strict namespaces and what they are in transitional. */
  val transitional: Map[String, String] = Map(
    "http://purl.oclc.org/ooxml/wordprocessingml/main"           -> W,
    "http://purl.oclc.org/ooxml/officeDocument/relationships"    -> R,
    "http://purl.oclc.org/ooxml/drawingml/wordprocessingDrawing" -> WP,
    "http://purl.oclc.org/ooxml/drawingml/main"                  -> A,
    "http://purl.oclc.org/ooxml/drawingml/picture"               -> Pic,
    "http://purl.oclc.org/ooxml/drawingml/chart" -> "http://schemas.openxmlformats.org/drawingml/2006/chart",
    "http://purl.oclc.org/ooxml/drawingml/diagram" -> "http://schemas.openxmlformats.org/drawingml/2006/diagram",
    "http://purl.oclc.org/ooxml/officeDocument/math" -> M,
    "http://purl.oclc.org/ooxml/officeDocument/customXml" -> "http://schemas.openxmlformats.org/officeDocument/2006/customXml",
    "http://purl.oclc.org/ooxml/officeDocument/sharedTypes" -> "http://schemas.openxmlformats.org/officeDocument/2006/sharedTypes",
    "http://purl.oclc.org/ooxml/schemaLibrary/main" -> "http://schemas.openxmlformats.org/schemaLibrary/2006/main"
  )

  /** Namespace to the prefix the standard and Word itself use for it. */
  val prefixes: Map[String, String] = Map(
    W                                                                           -> "w",
    R                                                                           -> "r",
    WP                                                                          -> "wp",
    A                                                                           -> "a",
    Pic                                                                         -> "pic",
    "http://schemas.openxmlformats.org/drawingml/2006/chart"                    -> "c",
    "http://schemas.openxmlformats.org/drawingml/2006/diagram"                  -> "dgm",
    "http://schemas.openxmlformats.org/drawingml/2006/lockedCanvas"             -> "lc",
    M                                                                           -> "m",
    Mc                                                                          -> "mc",
    "http://schemas.openxmlformats.org/schemaLibrary/2006/main"                 -> "sl",
    V                                                                           -> "v",
    O                                                                           -> "o",
    "urn:schemas-microsoft-com:office:word"                                     -> "w10",
    "http://schemas.microsoft.com/office/word/2006/wordml"                      -> "wne",
    W14                                                                         -> "w14",
    W15                                                                         -> "w15",
    "http://schemas.microsoft.com/office/word/2015/wordml/symex"                -> "w16se",
    "http://schemas.microsoft.com/office/word/2016/wordml/cid"                  -> "w16cid",
    "http://schemas.microsoft.com/office/word/2018/wordml"                      -> "w16",
    "http://schemas.microsoft.com/office/word/2018/wordml/cex"                  -> "w16cex",
    "http://schemas.microsoft.com/office/word/2020/wordml/sdtdatahash"          -> "w16sdtdh",
    "http://schemas.microsoft.com/office/word/2023/wordml/word16du"             -> "w16du",
    "http://schemas.microsoft.com/office/word/2024/wordml/sdtformatlock"        -> "w16sdtfl",
    "http://schemas.microsoft.com/office/word/2010/wordprocessingDrawing"       -> "wp14",
    "http://schemas.microsoft.com/office/word/2010/wordprocessingShape"         -> "wps",
    "http://schemas.microsoft.com/office/word/2010/wordprocessingGroup"         -> "wpg",
    "http://schemas.microsoft.com/office/word/2010/wordprocessingCanvas"        -> "wpc",
    "http://schemas.microsoft.com/office/word/2010/wordprocessingInk"           -> "wpi",
    "http://schemas.microsoft.com/office/drawing/2010/main"                     -> "a14",
    "http://schemas.microsoft.com/office/drawing/2014/main"                     -> "a16",
    "http://schemas.microsoft.com/office/drawing/2010/picture"                  -> "pic14",
    "http://schemas.microsoft.com/office/drawing/2014/chartex"                  -> "cx",
    "http://schemas.microsoft.com/office/drawing/2016/SVG/main"                 -> "asvg",
    CP                                                                          -> "cp",
    DC                                                                          -> "dc",
    "http://purl.org/dc/terms/"                                                 -> "dcterms",
    "http://purl.org/dc/dcmitype/"                                              -> "dcmitype",
    "http://www.w3.org/2001/XMLSchema-instance"                                 -> "xsi",
    "http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" -> "ep",
    "http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes"      -> "vt"
  )

  /** The namespaces of ECMA-376 itself, which a reader of the standard understands. Every other
    * namespace a part uses is an extension, and the export declares it ignorable (`mc:Ignorable`),
    * as Word does, so that a reader that does not know it passes it by.
    */
  val standard: Set[String] = Set(
    W,
    R,
    WP,
    A,
    Pic,
    "http://schemas.openxmlformats.org/drawingml/2006/chart",
    "http://schemas.openxmlformats.org/drawingml/2006/diagram",
    "http://schemas.openxmlformats.org/drawingml/2006/lockedCanvas",
    M,
    Mc,
    "http://schemas.openxmlformats.org/schemaLibrary/2006/main",
    V,
    O,
    "urn:schemas-microsoft-com:office:word",
    "http://schemas.microsoft.com/office/word/2006/wordml",
    Xml
  )

  /** The namespaces Ember understands: what it maps, and what it carries knowingly. A namespace a
    * document requires (`mc:MustUnderstand`) that is not among them ends the import.
    */
  val understood: Set[String] = standard ++ Set(W14, W15)

  // -------------------------------------------------------------------------------------------
  // Content types
  // -------------------------------------------------------------------------------------------

  private val wml = "application/vnd.openxmlformats-officedocument.wordprocessingml."

  val MainType        = wml + "document.main+xml"
  val TemplateType    = wml + "template.main+xml"
  val MacroMainType   = "application/vnd.ms-word.document.macroEnabled.main+xml"
  val MacroTemplate   = "application/vnd.ms-word.template.macroEnabledTemplate.main+xml"
  val StylesType      = wml + "styles+xml"
  val NumberingType   = wml + "numbering+xml"
  val SettingsType    = wml + "settings+xml"
  val FontTableType   = wml + "fontTable+xml"
  val WebSettingsType = wml + "webSettings+xml"
  val HeaderType      = wml + "header+xml"
  val FooterType      = wml + "footer+xml"
  val FootnotesType   = wml + "footnotes+xml"
  val EndnotesType    = wml + "endnotes+xml"
  val ThemeType       = "application/vnd.openxmlformats-officedocument.theme+xml"
  val CoreType        = "application/vnd.openxmlformats-package.core-properties+xml"
  val ExtendedType    = "application/vnd.openxmlformats-officedocument.extended-properties+xml"

  /** The content types of a main part Ember reads. */
  val mainTypes: Set[String] = Set(MainType, TemplateType, MacroMainType, MacroTemplate)

  // -------------------------------------------------------------------------------------------
  // Relationship types
  // -------------------------------------------------------------------------------------------

  private val rel       = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
  private val strictRel = "http://purl.oclc.org/ooxml/officeDocument/relationships/"

  val OfficeDocumentRel = rel + "officeDocument"
  val StylesRel         = rel + "styles"
  val NumberingRel      = rel + "numbering"
  val SettingsRel       = rel + "settings"
  val FontTableRel      = rel + "fontTable"
  val ThemeRel          = rel + "theme"
  val WebSettingsRel    = rel + "webSettings"
  val HyperlinkRel      = rel + "hyperlink"
  val ImageRel          = rel + "image"
  val HeaderRel         = rel + "header"
  val FooterRel         = rel + "footer"
  val FootnotesRel      = rel + "footnotes"
  val EndnotesRel       = rel + "endnotes"
  val StylesWithEffects = "http://schemas.microsoft.com/office/2007/relationships/stylesWithEffects"
  val CoreRel           =
    "http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties"
  val ExtendedRel = rel + "extended-properties"
  val VbaRel      = "http://schemas.microsoft.com/office/2006/relationships/vbaProject"

  /** A relationship type in its transitional spelling: the strict one mapped over. */
  def relationshipKind(kind: String): String =
    if kind.startsWith(strictRel) then rel + kind.substring(strictRel.length) else kind

  val ExtendedNs = "http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"

  /** Relationships to parts of macros, which are neither run nor carried (5.10, security). */
  val macroKinds: Set[String] = Set(
    VbaRel,
    "http://schemas.microsoft.com/office/2006/relationships/keyMapCustomizations",
    "http://schemas.microsoft.com/office/2006/relationships/attachedToolbars",
    "http://schemas.microsoft.com/office/2006/relationships/wordVbaData"
  )

  /** Relationships of the main part to what content names by its id: written back only while a
    * fragment still names them, so that a deleted picture leaves the file with its carrier.
    */
  val contentKinds: Set[String] =
    Set(
      "image",
      "header",
      "footer",
      "hyperlink",
      "oleObject",
      "package",
      "chart",
      "diagramData",
      "diagramLayout",
      "diagramQuickStyle",
      "diagramColors",
      "control",
      "video",
      "audio",
      "subDocument",
      "aFChunk"
    ).map(rel + _) ++ Set(
      "http://schemas.microsoft.com/office/2007/relationships/diagramDrawing",
      "http://schemas.microsoft.com/office/2007/relationships/media",
      "http://schemas.microsoft.com/office/2007/relationships/hdphoto"
    )

  /** A strict tree in transitional names: elements, attributes, declarations and the namespaces of
    * markup compatibility's lists.
    */
  def normalise(element: XElem): XElem =
    def name(value: XName): XName =
      transitional.get(value.namespace).fold(value)(namespace => value.copy(namespace = namespace))
    def tokens(value: String): String =
      XmlTree
        .tokens(value)
        .map { token =>
          val close = token.indexOf('}')
          if token.startsWith("{") && close > 0 then
            transitional
              .get(token.substring(1, close))
              .fold(token)(ns => s"{$ns}${token.substring(close + 1)}")
          else token
        }
        .mkString(" ")
    element.copy(
      name = name(element.name),
      attributes = element.attributes.map { attribute =>
        val renamed = attribute.copy(name = name(attribute.name))
        if XmlTree.isList(element.name, attribute.name) then
          renamed.copy(value = tokens(attribute.value))
        else renamed
      },
      children = element.children.map {
        case child: XElem => normalise(child)
        case text         => text
      },
      declared = element.declared.map((prefix, namespace) =>
        prefix -> transitional.getOrElse(namespace, namespace)
      )
    )

  /** A part as the mapping reads it: without the whitespace that only lays out its markup, and
    * without the marks of Word's own sessions, `w:rsid…`, `w14:paraId` and `w14:textId`, which are
    * wrong after the first edit (appendix B). Whitespace is layout where it stands between
    * elements: text of WordprocessingML, DrawingML and math stands in elements of its own (`w:t`,
    * `a:t`, `m:t`), which hold no element. An element that says `xml:space="preserve"` keeps all of
    * its text. So the fragments Ember keeps are the same whatever the file's indentation, and the
    * same after a round trip (F-DX1-4).
    */
  def clean(element: XElem): XElem =
    val keepSpace  = element.attr(XName(Xml, "space")).contains("preserve")
    val elements   = element.children.exists(_.isInstanceOf[XElem])
    val attributes =
      if element.attributes.exists(session) then element.attributes.filterNot(session)
      else element.attributes
    element.copy(
      attributes = attributes,
      children = element.children.flatMap {
        case child: XElem        => Some(clean(child))
        case text @ XText(value) =>
          if elements && !keepSpace && value.forall(c =>
              c == ' ' || c == '\t' || c == '\n' || c == '\r'
            )
          then None
          else Some(text)
      }
    )

  /** Whether an attribute is a mark of one of Word's sessions. */
  def session(attribute: XAttr): Boolean =
    (attribute.name.namespace == W && attribute.name.local.startsWith("rsid")) ||
      (attribute.name.namespace == W14 &&
        (attribute.name.local == "paraId" || attribute.name.local == "textId"))

  /** Whether a tree is in the strict namespaces. */
  def isStrict(element: XElem): Boolean = transitional.contains(element.name.namespace)

  /** The first namespace a tree requires (`mc:MustUnderstand`) that Ember does not understand. */
  def notUnderstood(element: XElem): Option[String] =
    element.descendants
      .flatMap { node =>
        node.attr(XName(Mc, "MustUnderstand")).toVector.flatMap(XmlTree.namespacesOf)
      }
      .find(namespace =>
        !understood(namespace) && !understood(transitional.getOrElse(namespace, namespace))
      )
