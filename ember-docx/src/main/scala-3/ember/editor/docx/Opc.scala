package ember.editor.docx

import scala.concurrent.{ExecutionContext, Future}

/** The name of a part of a package: `/word/document.xml`.
  *
  * A part name is a string with a grammar (ECMA-376 part 2, 6.2.2) and '''never a file path'''.
  * Nothing here or above touches a file system. The grammar is checked all the same, and a name
  * that fails it fails in one of two ways.
  *
  *   - '''A name that could be taken for a path''' ([[DocxError.BadPartName]]): a dot segment, a
  *     backslash, a leading slash on an entry, a drive or a scheme, a separator or a dot behind a
  *     percent escape, a segment that ends in a dot. An archive with such an entry was not made by
  *     a word processor; the package is refused.
  *   - '''A name that merely is no part name''' ([[DocxError.OddPartName]]): a character outside
  *     the grammar, a broken escape. The item is no part and is passed over, as the conventions
  *     say. Word itself writes such items: `[trash]/0000.dat` is in 19 of the 1,543 documents of
  *     LibreOffice's tests.
  */
private[docx] final case class PartName private (value: String):

  /** The name without regard to case, as two part names are compared. */
  def key: String = Ascii.lower(value)

  def directory: String = value.substring(0, value.lastIndexOf('/') + 1)

  def fileName: String = value.substring(value.lastIndexOf('/') + 1)

  def extension: String =
    val name = fileName
    val dot  = name.lastIndexOf('.')
    if dot < 0 then "" else Ascii.lower(name.substring(dot + 1))

private[docx] object PartName:

  private def isUnreserved(character: Char): Boolean =
    (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z') ||
      (character >= '0' && character <= '9') || "-._~".indexOf(character) >= 0

  private def isSubDelimiter(character: Char): Boolean = "!$&'()*+,;=".indexOf(character) >= 0

  private def isHex(character: Char): Boolean =
    (character >= '0' && character <= '9') || (character >= 'a' && character <= 'f') || (character >= 'A' && character <= 'F')

  def parse(text: String): Either[DocxError, PartName] =
    def bad(why: String) = Left(DocxError.BadPartName(why))
    if text.isEmpty || text.charAt(0) != '/' then bad("that does not start with a slash")
    else if text.length == 1 || text.endsWith("/") then bad("that ends with a slash")
    else if text.indexOf('\\') >= 0 then bad("with a backslash")
    else
      val segments = text.substring(1).split("/", -1)
      var problem  = Option.empty[String]
      // What is merely odd is remembered and reported only if nothing is bad.
      var odd = Option.empty[String]
      segments.foreach { segment =>
        if problem.isEmpty then
          if segment.isEmpty then problem = Some("with an empty segment")
          else if segment.forall(_ == '.') then problem = Some("with a dot segment")
          else if segment.endsWith(".") then problem = Some("with a segment that ends in a dot")
          else
            var index = 0
            while problem.isEmpty && index < segment.length do
              val character = segment.charAt(index)
              if character == '%' then
                if index + 2 >= segment.length || !isHex(segment.charAt(index + 1)) || !isHex(
                    segment.charAt(index + 2)
                  )
                then odd = odd.orElse(Some("with a broken percent escape"))
                else
                  val code = Integer.parseInt(segment.substring(index + 1, index + 3), 16)
                  // An escaped slash, backslash or dot would be a separator or a dot segment in disguise.
                  if code == '/' || code == '\\' || code == '.' || code < 0x20 || code == 0x7f then
                    problem = Some("with an escaped separator, dot or control character")
                  index += 2
              else if !(isUnreserved(character) || isSubDelimiter(
                  character
                ) || character == ':' || character == '@')
              then odd = odd.orElse(Some("with a character a part name may not have"))
              index += 1
      }
      // A colon in the first segment is how a drive or a scheme would begin.
      if problem.isEmpty && segments.head.indexOf(':') >= 0 then
        problem = Some("that begins like a drive or a scheme")
      problem match
        case Some(why) => bad(why)
        case None      =>
          odd.fold[Either[DocxError, PartName]](Right(new PartName(text)))(why =>
            Left(DocxError.OddPartName(why))
          )

  /** The part name of a ZIP item: a slash before the item's name. `None` for an item whose name is
    * no part name and no danger either: it is no part.
    */
  def ofEntry(name: String): Either[DocxError, Option[PartName]] =
    if name.startsWith("/") then
      Left(DocxError.BadPartName("of an entry whose name starts with a slash"))
    else
      parse("/" + name) match
        case Right(part)                    => Right(Some(part))
        case Left(_: DocxError.OddPartName) => Right(None)
        case Left(error)                    => Left(error)

  /** The target a relationship of `source` writes for `part`: relative to the source's folder, as
    * Word writes it (`styles.xml`, `media/image1.png`, `../customXml/item1.xml`), and for the
    * package without the leading slash (`word/document.xml`).
    */
  def relative(source: Option[PartName], part: PartName): String =
    val from =
      source.fold(Vector.empty[String])(_.directory.split("/").iterator.filter(_.nonEmpty).toVector)
    val to     = part.value.split("/").iterator.filter(_.nonEmpty).toVector
    val folder = to.dropRight(1)
    var common = 0
    while common < from.length && common < folder.length && from(common) == folder(common) do
      common += 1
    (Vector.fill(from.length - common)("..") ++ to.drop(common)).mkString("/")

  /** The part of this name; throws for a name that is not one. For names written in code. */
  def unsafe(text: String): PartName =
    parse(text).getOrElse(throw new IllegalArgumentException(s"Not a part name: $text"))

  /** A relationship's target, read against the part that names it (ECMA-376 part 2, 6.5.3.4): a
    * relative reference, resolved, with any fragment dropped. A target that climbs out of the
    * package is refused.
    */
  def resolve(source: Option[PartName], target: String): Either[DocxError, PartName] =
    val hash      = target.indexOf('#')
    val reference = if hash < 0 then target else target.substring(0, hash)
    if reference.isEmpty then Left(DocxError.OddPartName("of a relationship that names no part"))
    else if reference.indexOf('\\') >= 0 then Left(DocxError.BadPartName("with a backslash"))
    // A colon before the first slash is how a drive or a scheme begins: not a part of this package.
    else if reference.indexOf(':') >= 0 && (reference.indexOf('/') < 0 || reference.indexOf(
        ':'
      ) < reference.indexOf('/'))
    then Left(DocxError.BadPartName("that begins like a drive or a scheme"))
    else
      val base  = if reference.startsWith("/") then "" else source.fold("/")(_.directory)
      val stack = scala.collection.mutable.ArrayBuffer.empty[String]
      var out   = false
      (base + reference).split("/", -1).zipWithIndex.foreach { (segment, index) =>
        if index == 0 then () // the empty string before the leading slash
        else if segment == "." then ()
        else if segment == ".." then
          if stack.isEmpty then out = true else stack.remove(stack.length - 1)
        else stack += segment
      }
      if out then Left(DocxError.BadPartName("of a relationship that leaves the package"))
      else parse(stack.mkString("/", "/", ""))

/** One relationship of a package or of a part. An external target is kept as the text it is and
  * never followed. So is a target inside the package that names no part (an empty one, or one with
  * a character no part name has): the relationship dangles.
  *
  * @param raw
  *   the target as the file wrote it, for a relationship written back unchanged
  */
private[docx] final case class Relationship(
    id: String,
    kind: String,
    target: Either[String, PartName],
    external: Boolean = false,
    raw: String = ""
)

/** A package after the Open Packaging Conventions, over a [[ZipArchive]]: parts with content types,
  * and relationships between them (docs/WORD-LEVEL-PLAN.md, 5.10, layer 3).
  */
private[docx] final class OpcPackage private (
    archive: ZipArchive,
    val parts: Vector[PartName],
    entries: Map[String, ZipEntry],
    defaults: Map[String, String],
    overrides: Map[String, String],
    limits: DocxLimits,
    /** The items of the archive whose names are no part names: they are no parts (F-WL4-9). */
    val passedOver: Int
):

  def contains(part: PartName): Boolean = entries.contains(part.key)

  def contentType(part: PartName): Option[String] =
    overrides.get(part.key).orElse(defaults.get(part.extension))

  def read(part: PartName)(using ExecutionContext): Step[Array[Byte]] =
    entries.get(part.key) match
      case None        => Step.fail(DocxError.MissingPart("part that a relationship names"))
      case Some(entry) => Step.from(archive.read(entry))

  /** A part as text: strict UTF-8. A part in UTF-16, which the conventions allow and no word
    * processor writes, is refused by its byte order mark.
    */
  def readText(part: PartName)(using ExecutionContext): Step[String] =
    read(part).flatMap(bytes => Step.of(OpcPackage.text(bytes)))

  /** A part as an XML tree. */
  def readXml(part: PartName)(using ExecutionContext): Step[XElem] =
    readText(part).flatMap(text => Step.of(XmlTree.parse(text, limits)))

  /** The relationships of a part, or of the package itself for `None`. A part without a
    * relationships part has none.
    */
  def relationships(source: Option[PartName])(using ExecutionContext): Step[Vector[Relationship]] =
    PartName.parse(OpcPackage.relationshipsName(source)) match
      case Left(error)                    => Step.fail(error)
      case Right(part) if !contains(part) => Step.pure(Vector.empty)
      case Right(part)                    =>
        readXml(part).flatMap(tree => Step.of(OpcPackage.readRelationships(tree, source)))

  /** The part the package is a document of: the target of its `officeDocument` relationship. */
  def mainDocument(using ExecutionContext): Step[PartName] =
    relationships(None).flatMap { all =>
      all
        .find(relationship => OpcPackage.officeDocument.contains(relationship.kind))
        .map(_.target) match
        case Some(Right(part)) if contains(part) => Step.pure(part)
        case Some(Right(_)) => Step.fail(DocxError.MissingPart("main document part"))
        case Some(Left(_))  =>
          Step.fail(DocxError.BadPackage("the main document is an external target"))
        case None => Step.fail(DocxError.MissingPart("officeDocument relationship"))
    }

private[docx] object OpcPackage:

  val ContentTypesNamespace  = "http://schemas.openxmlformats.org/package/2006/content-types"
  val RelationshipsNamespace = "http://schemas.openxmlformats.org/package/2006/relationships"
  val RelationshipsType      = "application/vnd.openxmlformats-package.relationships+xml"

  /** The transitional and the strict name of the relationship to the main part. */
  val officeDocument: Set[String] = Set(
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument",
    "http://purl.oclc.org/ooxml/officeDocument/relationships/officeDocument"
  )

  private val contentTypes = "[Content_Types].xml"

  def text(bytes: Array[Byte]): Either[DocxError, String] =
    val utf16 = bytes.length >= 2 &&
      ((bytes(0) == 0xfe.toByte && bytes(1) == 0xff.toByte) || (bytes(0) == 0xff.toByte && bytes(
        1
      ) == 0xfe.toByte))
    if utf16 then Left(DocxError.Xml(XmlProblem.UnsupportedEncoding, 0)) else Utf8.decode(bytes)

  /** The name of the relationships part of a part, or of the package for `None`. */
  def relationshipsName(source: Option[PartName]): String = source match
    case None       => "/_rels/.rels"
    case Some(part) => part.directory + "_rels/" + part.fileName + ".rels"

  def open(bytes: Array[Byte], limits: DocxLimits = DocxLimits.default)(using
      ExecutionContext
  ): Step[OpcPackage] =
    Step.of(ZipArchive.open(bytes, limits)).flatMap { archive =>
      val items = archive.entries.filterNot(_.name.endsWith("/"))
      items.find(_.name == contentTypes) match
        // An OpenDocument file is a ZIP too, and its first item says so.
        case None if items.exists(_.name == "mimetype") => Step.fail(DocxError.OpenDocument)
        case None        => Step.fail(DocxError.MissingPart("[Content_Types].xml"))
        case Some(types) =>
          val named =
            items.filterNot(_ eq types).map(entry => PartName.ofEntry(entry.name).map(_ -> entry))
          named.collectFirst { case Left(error) => error } match
            case Some(error) => Step.fail(error)
            case None        =>
              val parts      = named.collect { case Right((Some(part), entry)) => part -> entry }
              val passedOver = named.count {
                case Right((None, _)) => true
                case _                => false
              }
              Step
                .from(archive.read(types))
                .flatMap(content => Step.of(Utf8.decode(content)))
                .flatMap(text => Step.of(XmlTree.parse(text, limits)))
                .flatMap(tree => Step.of(readContentTypes(tree)))
                .map { (defaults, overrides) =>
                  new OpcPackage(
                    archive,
                    parts.map(_._1),
                    parts.map((name, entry) => name.key -> entry).toMap,
                    defaults,
                    overrides,
                    limits,
                    passedOver
                  )
                }
    }

  private def readContentTypes(
      root: XElem
  ): Either[DocxError, (Map[String, String], Map[String, String])] =
    if root.name != XName(ContentTypesNamespace, "Types") then
      Left(DocxError.BadPackage("content types without a Types root"))
    else
      val defaults  = Map.newBuilder[String, String]
      val overrides = Map.newBuilder[String, String]
      var problem   = Option.empty[DocxError]
      root.elements.foreach { element =>
        if element.name == XName(ContentTypesNamespace, "Default") then
          (element.plain("Extension"), element.plain("ContentType")) match
            case (Some(extension), Some(kind)) => defaults += Ascii.lower(extension) -> kind
            case _                             =>
              problem = problem.orElse(
                Some(DocxError.BadPackage("a content type default without its attributes"))
              )
        else if element.name == XName(ContentTypesNamespace, "Override") then
          (element.plain("PartName"), element.plain("ContentType")) match
            case (Some(name), Some(kind)) =>
              PartName.parse(name) match
                case Right(part) => overrides += part.key -> kind
                // An override for a name that is no part name names no part: it says nothing.
                case Left(_: DocxError.OddPartName) => ()
                case Left(error)                    => problem = problem.orElse(Some(error))
            case _ =>
              problem = problem.orElse(
                Some(DocxError.BadPackage("a content type override without its attributes"))
              )
      }
      problem.toLeft((defaults.result(), overrides.result()))

  def readRelationships(
      root: XElem,
      source: Option[PartName]
  ): Either[DocxError, Vector[Relationship]] =
    val found   = Vector.newBuilder[Relationship]
    var problem = Option.empty[DocxError]
    root.elements.foreach { element =>
      if element.name == XName(RelationshipsNamespace, "Relationship") then
        (element.plain("Id"), element.plain("Type"), element.plain("Target")) match
          case (Some(id), Some(kind), Some(target)) =>
            if element.plain("TargetMode").contains("External") then
              found += Relationship(id, kind, Left(target), external = true, raw = target)
            else
              PartName.resolve(source, target) match
                case Right(part) => found += Relationship(id, kind, Right(part), raw = target)
                case Left(_: DocxError.OddPartName) =>
                  found += Relationship(id, kind, Left(target), raw = target)
                case Left(error) => problem = problem.orElse(Some(error))
          case _ =>
            problem =
              problem.orElse(Some(DocxError.BadPackage("a relationship without its attributes")))
    }
    problem.toLeft(found.result())

/** One part to be written: its name, its content type and its bytes. */
private[docx] final case class OutputPart(name: PartName, contentType: String, content: Array[Byte])

/** Writes a package: the parts, `[Content_Types].xml` and the relationships parts, as a ZIP
  * (docs/WORD-LEVEL-PLAN.md, 5.10).
  *
  * Content types are written as Word writes them: defaults for `rels` and `xml` and for the
  * pictures by extension, overrides for every other part. The order of the items is
  * `[Content_Types].xml`, the package's relationships, then the parts in the order given.
  */
private[docx] object PackageWriter:

  private val standardByExtension: Map[String, String] = Map(
    "png"  -> "image/png",
    "jpeg" -> "image/jpeg",
    "jpg"  -> "image/jpeg",
    "gif"  -> "image/gif",
    "bmp"  -> "image/bmp",
    "tiff" -> "image/tiff",
    "tif"  -> "image/tiff",
    "emf"  -> "image/x-emf",
    "wmf"  -> "image/x-wmf",
    "svg"  -> "image/svg+xml"
  )

  /** Data that is compressed already: stored, not deflated again. */
  private val compressed: Set[String] =
    Set("png", "jpeg", "jpg", "gif", "zip", "docx", "xlsx", "pptx")

  def write(
      parts: Vector[OutputPart],
      relationships: Map[Option[PartName], Vector[Relationship]]
  )(using ExecutionContext): Future[Either[DocxError, Array[Byte]]] =
    val types = contentTypes(parts)
    val rels  = relationships.toVector
      .filter(_._2.nonEmpty)
      .sortBy((source, _) => source.fold("")(_.value))
      .map { (source, all) =>
        ZipItem(
          relationshipsName(source).stripPrefix("/"),
          Utf8.encode(XmlWriter.write(relationshipsXml(source, all)))
        )
      }
    val (packageRels, partRels) = rels.partition(_.name == "_rels/.rels")
    val items                   =
      Vector(ZipItem("[Content_Types].xml", Utf8.encode(XmlWriter.write(types)))) ++ packageRels ++
        parts.map(part =>
          ZipItem(part.name.value.stripPrefix("/"), part.content, !compressed(part.name.extension))
        ) ++
        partRels
    ZipWriter.write(items)

  private def relationshipsName(source: Option[PartName]): String =
    OpcPackage.relationshipsName(source)

  private def contentTypes(parts: Vector[OutputPart]): XElem =
    val ns         = OpcPackage.ContentTypesNamespace
    val extensions = parts.map(_.name.extension).toSet
    val defaults   = Vector("rels" -> OpcPackage.RelationshipsType, "xml" -> "application/xml") ++
      standardByExtension.toVector
        .sortBy(_._1)
        .filter((extension, kind) =>
          extensions(extension) && parts
            .exists(part => part.name.extension == extension && part.contentType == kind)
        )
    val byDefault = defaults.toMap
    val overrides =
      parts.filterNot(part => byDefault.get(part.name.extension).contains(part.contentType))
    XElem(
      XName(ns, "Types"),
      children = defaults.map((extension, kind) =>
        XElem(
          XName(ns, "Default"),
          Vector(XAttr(XName("", "Extension"), extension), XAttr(XName("", "ContentType"), kind))
        )
      ) ++ overrides.map(part =>
        XElem(
          XName(ns, "Override"),
          Vector(
            XAttr(XName("", "PartName"), part.name.value),
            XAttr(XName("", "ContentType"), part.contentType)
          )
        )
      ),
      declared = Vector("" -> ns)
    )

  private def relationshipsXml(source: Option[PartName], all: Vector[Relationship]): XElem =
    val ns = OpcPackage.RelationshipsNamespace
    XElem(
      XName(ns, "Relationships"),
      children = all.map { relationship =>
        val target = relationship.target match
          case Right(part) => PartName.relative(source, part)
          case Left(text)  => text
        XElem(
          XName(ns, "Relationship"),
          Vector(
            XAttr(XName("", "Id"), relationship.id),
            XAttr(XName("", "Type"), relationship.kind),
            XAttr(XName("", "Target"), target)
          ) ++ Option.when(relationship.external)(XAttr(XName("", "TargetMode"), "External"))
        )
      },
      declared = Vector("" -> ns)
    )
