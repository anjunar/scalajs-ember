package ember.editor.docx

import ember.editor.core.*
import org.w3c.dom.bootstrap.DOMImplementationRegistry
import org.w3c.dom.ls.{DOMImplementationLS, LSInput, LSResourceResolver}
import org.xml.sax.{ErrorHandler, SAXParseException}

import java.io.StringReader
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.{Callable, Executors, TimeUnit}
import javax.xml.XMLConstants
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.{Schema, SchemaFactory}
import scala.concurrent.duration.Duration
import scala.concurrent.{Await, ExecutionContext}
import scala.jdk.CollectionConverters.*

/** The exported files against the transitional schemas of ECMA-376 Part 4 (docs/WORD-LEVEL-PLAN.md,
  * 9, WL7): every XML part of a package whose root a schema of that part declares.
  *
  * `ember-docxJVM/Test/runMain ember.editor.docx.SchemaCheck <schemas> [<folder>...] [--details
  * <file>] [--threads <n>]`
  *
  * `<schemas>` is the folder of the transitional XML schemas, outside the repository. The schemas
  * are read from it alone: an import of anything else stops the check, so nothing is fetched from
  * the network. Ember's own files are checked first: new documents of the profile, empty and with a
  * picture, a table and lists made in Ember, and the hand-made fixture after a round trip. Then
  * every `.docx` of the folders, the original and its export, so that what was wrong before Ember
  * touched the file tells from what Ember made wrong.
  *
  * Every file is read with Ember's own bounded reader. The validator sees only what Ember wrote:
  * the part as Ember's tree after markup compatibility (ECMA-376 Part 3): what a namespace the
  * schemas do not define and the part declares ignorable is taken out, an alternative content gives
  * its first choice the schemas understand, or else its fallback. What it prints is counts by kind
  * of error, never a name or a word of a file. `--details` writes one line per error with the
  * file's name and the validator's message, which may quote values: for a public corpus only.
  */
object SchemaCheck:

  /** `--review`: the corpus read with the review (DX4), comments and changes mapped. */
  @volatile private var review = false

  private def readSchema: ember.editor.core.Schema =
    if review then DocxReviewSpec.schema else DocxRoundTripSpec.schema

  private val Mc = "http://schemas.openxmlformats.org/markup-compatibility/2006"

  /** The schemas of the parts a package can hold, by the namespace of their root. */
  final class Schemas(folder: Path):

    private val ls = DOMImplementationRegistry
      .newInstance()
      .getDOMImplementation("LS")
      .asInstanceOf[DOMImplementationLS]

    /** The `xml:` attributes the schemas name without importing the schema that declares them. */
    private val xmlSchema =
      """<xsd:schema xmlns:xsd="http://www.w3.org/2001/XMLSchema" targetNamespace="http://www.w3.org/XML/1998/namespace">
        |<xsd:attribute name="space"><xsd:simpleType><xsd:restriction base="xsd:NCName">
        |<xsd:enumeration value="default"/><xsd:enumeration value="preserve"/></xsd:restriction></xsd:simpleType></xsd:attribute>
        |<xsd:attribute name="lang" type="xsd:string"/><xsd:attribute name="base" type="xsd:anyURI"/>
        |<xsd:attribute name="id" type="xsd:ID"/></xsd:schema>""".stripMargin

    private def text(name: String): String =
      val raw = Files.readString(folder.resolve(name))
      if raw.contains("ref=\"xml:") then
        val at = raw.indexOf('>', raw.indexOf("<xsd:schema")) + 1
        raw.substring(0, at) +
          "<xsd:import namespace=\"http://www.w3.org/XML/1998/namespace\"/>" + raw.substring(at)
      else raw

    private def input(content: String, id: String): LSInput =
      val in = ls.createLSInput()
      in.setStringData(content)
      in.setSystemId(id)
      in

    private val resolver = new LSResourceResolver:
      def resolveResource(
          kind: String,
          namespace: String,
          publicId: String,
          systemId: String,
          base: String
      ): LSInput =
        if namespace == XMLConstants.XML_NS_URI then input(xmlSchema, "xml.xsd")
        else
          val name = Option(systemId).map(id => id.substring(id.lastIndexOf('/') + 1))
          name.filter(n => n.endsWith(".xsd") && Files.isRegularFile(folder.resolve(n))) match
            case Some(found) => input(text(found), found)
            case None        =>
              throw new IllegalStateException(s"no local schema for $namespace at $systemId")

    private def load(name: String): Schema =
      val factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
      factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
      factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
      factory.setResourceResolver(resolver)
      val source = new StreamSource(new StringReader(text(name)))
      source.setSystemId(name)
      factory.newSchema(source)

    /** The root namespaces the check knows, with the schema of each: one set of schemas for each
      * thread, as the JDK's validator keeps the counts of a bounded repetition (`maxOccurs="3"`) in
      * the grammar it shares, and two threads at once gave errors neither file has.
      */
    def byRoot: Map[String, Schema] = perThread.get

    private val perThread: ThreadLocal[Map[String, Schema]] = ThreadLocal.withInitial(() => loadAll)

    private def loadAll: Map[String, Schema] =
      Vector(
        "http://schemas.openxmlformats.org/wordprocessingml/2006/main" -> "wml.xsd",
        "http://schemas.openxmlformats.org/drawingml/2006/main"        -> "dml-main.xsd",
        "http://schemas.openxmlformats.org/drawingml/2006/chart"       -> "dml-chart.xsd",
        "http://schemas.openxmlformats.org/drawingml/2006/diagram"     -> "dml-diagram.xsd",
        "http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" ->
          "shared-documentPropertiesExtended.xsd",
        "http://schemas.openxmlformats.org/officeDocument/2006/custom-properties" ->
          "shared-documentPropertiesCustom.xsd",
        "http://schemas.openxmlformats.org/officeDocument/2006/customXml" ->
          "shared-customXmlDataProperties.xsd",
        "http://schemas.openxmlformats.org/officeDocument/2006/bibliography" ->
          "shared-bibliography.xsd"
      ).map((namespace, file) => namespace -> load(file)).toMap

    /** The namespaces the schemas define: the ones markup compatibility keeps. */
    val understood: Set[String] =
      Files
        .list(folder)
        .iterator
        .asScala
        .filter(_.getFileName.toString.endsWith(".xsd"))
        .flatMap(file =>
          "targetNamespace=\"([^\"]+)\"".r.findAllMatchIn(Files.readString(file)).map(_.group(1))
        )
        .toSet + XMLConstants.XML_NS_URI

    /** The validator's messages for this part, at most `limit` of them. */
    def validate(
        schema: Schema,
        xml: String,
        limit: Int = 50,
        columns: Boolean = false
    ): Vector[String] =
      val validator = schema.newValidator()
      validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
      validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
      val errors = Vector.newBuilder[String]
      var count  = 0
      validator.setErrorHandler(new ErrorHandler:
        def warning(e: SAXParseException): Unit = ()
        def error(e: SAXParseException): Unit   =
          count += 1
          if count <= limit then
            errors += (if columns then s"${e.getMessage} (column ${e.getColumnNumber})"
                       else e.getMessage)
        def fatalError(e: SAXParseException): Unit = error(e))
      try validator.validate(new StreamSource(new StringReader(xml)))
      catch case _: SAXParseException => ()
      errors.result()

  /** Markup compatibility (ECMA-376 Part 3) for a consumer that understands `understood`. Ember's
    * reader holds the values of these attributes resolved, `{namespace}` or `{namespace}local`.
    */
  def compatible(root: XElem, understood: Set[String]): XElem =
    def mc(local: String)                                  = XName(Mc, local)
    def qualified(token: String): Option[(String, String)] =
      val end = token.indexOf('}')
      Option.when(token.startsWith("{") && end > 0)(
        token.substring(1, end) -> token.substring(end + 1)
      )
    def go(element: XElem, ignorable: Set[String], processed: Set[(String, String)]): XElem =
      val ignorableHere = ignorable ++ element
        .attr(mc("Ignorable"))
        .toVector
        .flatMap(XmlTree.namespacesOf)
        .filterNot(understood)
      val processedHere = processed ++ element
        .attr(mc("ProcessContent"))
        .toVector
        .flatMap(XmlTree.tokens)
        .flatMap(qualified)
      val attributes = element.attributes.filterNot(attribute =>
        attribute.name.namespace == Mc || ignorableHere(attribute.name.namespace)
      )
      def children(nodes: Vector[XNode]): Vector[XNode] =
        nodes.flatMap {
          case text: XText                                          => Vector(text)
          case child: XElem if child.name == mc("AlternateContent") =>
            val choice = child.elements
              .filter(_.name == XmlTree.Choice)
              .find(branch =>
                branch
                  .attr(XName("", "Requires"))
                  .toVector
                  .flatMap(XmlTree.tokens)
                  .forall(token => qualified(token).exists((ns, _) => understood(ns)))
              )
              .orElse(child.elements.find(_.name == mc("Fallback")))
            choice.toVector.flatMap(branch => children(branch.children))
          case child: XElem if ignorableHere(child.name.namespace) =>
            if processedHere((child.name.namespace, child.name.local)) ||
              processedHere((child.name.namespace, "*"))
            then children(child.children)
            else Vector.empty
          case child: XElem => Vector(go(child, ignorableHere, processedHere))
        }
      element.copy(attributes = attributes, children = children(element.children))
    go(root, Set.empty, Set.empty)

  /** One part's errors: the original's and the export's. */
  final case class PartResult(
      part: String,
      root: String,
      checked: Boolean,
      original: Option[Vector[String]],
      exported: Vector[String]
  )

  final case class Outcome(file: String, stage: String, error: String, parts: Vector[PartResult])

  private given ExecutionContext = ExecutionContext.parasitic

  private def await[A](future: scala.concurrent.Future[A]): A = Await.result(future, Duration.Inf)

  private def xmlParts(bytes: Array[Byte]): Map[String, XElem] =
    await(OpcPackage.open(bytes).run) match
      case Left(_)    => Map.empty
      case Right(pkg) =>
        pkg.parts
          .filterNot(_.value.endsWith(".rels"))
          .filter(part =>
            pkg.contentType(part).exists(kind => kind.endsWith("+xml") || kind.endsWith("/xml"))
          )
          .flatMap(part => await(pkg.readXml(part).run).toOption.map(part.value -> _))
          .toMap

  private def check(schemas: Schemas, tree: XElem): (Boolean, Vector[String]) =
    schemas.byRoot.get(tree.name.namespace) match
      case None         => (false, Vector.empty)
      case Some(schema) =>
        (true, schemas.validate(schema, XmlWriter.write(compatible(tree, schemas.understood))))

  /** The parts of an export, and of the file it came from where there is one. */
  def parts(schemas: Schemas, original: Option[Array[Byte]], exported: Array[Byte]) =
    val before = original.map(xmlParts).getOrElse(Map.empty)
    xmlParts(exported).toVector.sortBy(_._1).map { (name, tree) =>
      val (checked, errors) = check(schemas, tree)
      val was = Option.when(checked)(before.get(name).map(check(schemas, _)._2)).flatten
      PartResult(name, tree.name.namespace, checked, was, errors)
    }

  def run(schemas: Schemas, file: Path): Outcome =
    try
      val bytes = Files.readAllBytes(file)
      val media = DocxMediaStore.inMemory()
      await(
        DocxImport.read(bytes, readSchema, media, NodeIdGenerator.sequential("n"))
      ) match
        case Left(error)     => Outcome(file.toString, "import", error.kind, Vector.empty)
        case Right(imported) =>
          await(DocxExport.write(imported.document, media)) match
            case Left(error) => Outcome(file.toString, "export", error.kind, Vector.empty)
            case Right(out)  =>
              Outcome(file.toString, "done", "", parts(schemas, Some(bytes), out.bytes))
    catch
      case error: Throwable =>
        Outcome(file.toString, "crash", error.getClass.getName, Vector.empty)

  /** The kind of an error: its code and the first name it quotes, without values. */
  def kind(message: String): String =
    val code = message.takeWhile(_ != ':')
    val name = "'\\{\"[^\"]*\":([^}']+)\\}'|'([A-Za-z0-9]+:[A-Za-z0-9]+)'".r
      .findFirstMatchIn(message)
      .map(m => Option(m.group(1)).getOrElse(m.group(2)))
    (code +: name.toVector).mkString(" ")

  def main(args: Array[String]): Unit =
    // The validator's messages in English, whatever the machine's language.
    java.util.Locale.setDefault(java.util.Locale.ENGLISH)
    val schemas = Schemas(Paths.get(args.head))
    var folders = Vector.empty[Path]
    var details = Option.empty[Path]
    var threads = math.max(1, Runtime.getRuntime.availableProcessors / 2)
    var rest    = args.toList.tail
    while rest.nonEmpty do
      rest match
        case "--dump" :: file :: part :: folder :: tail =>
          // A part of a public file and of its export as the validator sees them.
          val bytes = Files.readAllBytes(Paths.get(file))
          val media = DocxMediaStore.inMemory()
          val first = await(
            DocxImport.read(bytes, readSchema, media, NodeIdGenerator.sequential("n"))
          ).fold(e => throw new IllegalStateException(e.kind), identity)
          val out = await(DocxExport.write(first.document, media))
            .fold(e => throw new IllegalStateException(e.kind), _.bytes)
          Files.createDirectories(Paths.get(folder))
          for (name, from) <- Vector("original.xml" -> bytes, "exported.xml" -> out) do
            xmlParts(from).get(part).foreach { tree =>
              val text = XmlWriter.write(compatible(tree, schemas.understood))
              Files.write(Paths.get(folder).resolve(name), text.getBytes("UTF-8"))
              schemas.byRoot.get(tree.name.namespace).foreach { schema =>
                println(s"$name:")
                schemas
                  .validate(schema, text, columns = true)
                  .foreach(message => println("  " + message))
              }
            }
          return
        case "--review" :: tail =>
          review = true; rest = tail
        case "--details" :: file :: tail =>
          details = Some(Paths.get(file)); rest = tail
        case "--threads" :: n :: tail =>
          threads = n.toInt; rest = tail
        case folder :: tail =>
          folders :+= Paths.get(folder); rest = tail
        case Nil => ()
    // Ember's own files first: new documents, and the fixture after a round trip.
    val empty = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new IllegalStateException(e.toString), identity)
    val fresh = await(DocxExport.write(empty, DocxMediaStore.inMemory()))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    // A picture made in Ember, in a drawing of the export's own (D-WL155).
    val pictureMedia = DocxMediaStore.inMemory()
    val stored       =
      await(pictureMedia.store(DocxPictureSpec.png(32, 16), "image/png", "neu.png"))
        .fold(e => throw new IllegalStateException(e.kind), identity)
    val withPicture = DocxPictureSpec.added(
      empty,
      ember.editor.image.ImageNode(
        NodeId("picture"),
        stored,
        alt = "Neu",
        title = Some("Titel"),
        // Turned and cropped (WL11): `rot`, `a:srcRect` and `wp:effectExtent` where the schema has them.
        format = FormatSet.of(
          ember.editor.document.PictureRotation(1800000),
          ember.editor.document.PictureCrop(1000, 0, 2000, 3000)
        )
      )
    )
    val pictured = await(DocxExport.write(withPicture, pictureMedia))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    // Floating pictures made in Ember, in anchors of the export's own (WL9, D-WL223): every wrap,
    // the tight and the through one with their outline.
    import ember.editor.section.*
    val floatingPictures = FloatWrap.values.toVector.zipWithIndex.foldLeft(empty) {
      case (document, (wrap, index)) =>
        DocxPictureSpec.added(
          document,
          ember.editor.image.ImageNode(
            NodeId(s"floating$index"),
            stored,
            alt = wrap.toString,
            format = FormatSet.of(
              Floating(
                FloatAxis(FloatFrom.Margin, align = Some(FloatAlign.Center)),
                FloatAxis(FloatFrom.Paragraph, Length.emu(9525 * index)),
                wrap,
                FloatDistances(top = Length.emu(9525))
              )
            )
          )
        )
    }
    val floated = await(DocxExport.write(floatingPictures, pictureMedia))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    // A table and lists made in Ember (D-WL143, D-WL149).
    val tabled = await(DocxExport.write(DocxTableSpec.made, DocxMediaStore.inMemory()))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    val listed = await(DocxExport.write(DocxNumberingSpec.lists, DocxMediaStore.inMemory()))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    // Sections with headers and footers made in Ember (DX3).
    val sectioned = await(DocxExport.write(DocxSectionSpec.made, DocxMediaStore.inMemory()))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    // Fields, references, a table of contents and notes made in Ember (DX3).
    val made = Vector(DocxFieldSpec.made, DocxNoteSpec.made).map(document =>
      await(DocxExport.write(document, DocxMediaStore.inMemory()))
        .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    )
    // Comments and changes made in Ember, and the fixture of every kind of revision after a round
    // trip with the review (DX4).
    val reviewMade = await(DocxExport.write(DocxReviewSpec.made, DocxMediaStore.inMemory()))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    val reviewFixture = DocxReviewSpec.reviewed()
    val reviewMedia   = DocxMediaStore.inMemory()
    val reviewRead    = await(
      DocxImport.read(
        reviewFixture,
        DocxReviewSpec.schema,
        reviewMedia,
        NodeIdGenerator.sequential("n")
      )
    ).fold(e => throw new IllegalStateException(e.kind), identity)
    val reviewWritten = await(DocxExport.write(reviewRead.document, reviewMedia))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    val fixture = Fixtures.docx()
    val media   = DocxMediaStore.inMemory()
    val again   = await(
      DocxImport.read(fixture, DocxRoundTripSpec.schema, media, NodeIdGenerator.sequential("n"))
    ).fold(e => throw new IllegalStateException(e.kind), identity)
    val written = await(DocxExport.write(again.document, media))
      .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    for (name, result) <- Vector(
        "a new document"                           -> parts(schemas, None, fresh),
        "a new document with a picture"            -> parts(schemas, None, pictured),
        "a new document with floating pictures"    -> parts(schemas, None, floated),
        "a new document with a table"              -> parts(schemas, None, tabled),
        "a new document with lists"                -> parts(schemas, None, listed),
        "a new document with sections"             -> parts(schemas, None, sectioned),
        "a new document with fields"               -> parts(schemas, None, made(0)),
        "a new document with a note"               -> parts(schemas, None, made(1)),
        "a new document with comments and changes" -> parts(schemas, None, reviewMade),
        "the fixture of the review" -> parts(schemas, Some(reviewFixture), reviewWritten),
        "the fixture"               -> parts(schemas, Some(fixture), written)
      )
    do
      println(s"$name: ${result.count(_.checked)} parts checked, ${result
          .count(r => r.checked && r.exported.isEmpty)} valid")
      result.filter(_.exported.nonEmpty).foreach { part =>
        val before = part.original.getOrElse(Vector.empty)
        println(
          s"  ${part.part}: ${part.exported.length} errors, ${part.exported.count(before.contains)} of them in the original too"
        )
        part.exported
          .filterNot(before.contains)
          .take(5)
          .foreach(message => println(s"    $message"))
      }
    if folders.nonEmpty then corpus(schemas, folders, details, threads)

  private def corpus(
      schemas: Schemas,
      folders: Vector[Path],
      details: Option[Path],
      threads: Int
  ): Unit =
    val files = folders.flatMap { folder =>
      Files
        .walk(folder)
        .iterator
        .asScala
        .filter(path =>
          Files.isRegularFile(path) && path.getFileName.toString.toLowerCase.endsWith(".docx")
        )
        .toVector
        .sortBy(_.toString)
    }
    val pool     = Executors.newFixedThreadPool(threads)
    val outcomes =
      try
        files
          .map(file =>
            pool.submit(new Callable[Outcome] { def call(): Outcome = run(schemas, file) })
          )
          .map(_.get())
      finally
        pool.shutdown()
        pool.awaitTermination(1, TimeUnit.MINUTES)
    val done    = outcomes.filter(_.stage == "done")
    val checked = done.flatMap(_.parts.filter(_.checked))
    println(s"files ${outcomes.length}, exported ${done.length}")
    outcomes
      .filter(_.stage != "done")
      .groupBy(o => s"${o.stage}: ${o.error}")
      .toVector
      .sortBy(-_._2.length)
      .foreach((key, group) => println(s"  ${group.length} x $key"))
    println(
      s"exported files with every checked part valid: ${done.count(_.parts.forall(_.exported.isEmpty))} of ${done.length}"
    )
    println(
      s"parts checked ${checked.length}, valid ${checked.count(_.exported.isEmpty)}; originals valid ${checked.count(_.original.exists(_.isEmpty))} of ${checked.count(_.original.isDefined)}"
    )
    // What Ember made wrong: kinds of error the export has and its original part had not.
    val made = checked.flatMap { part =>
      val before = part.original.getOrElse(Vector.empty).map(kind).toSet
      part.exported.map(kind).filterNot(before).distinct.map(_ -> part.part)
    }
    val worse = done.count(o =>
      o.parts.exists(part =>
        part.checked && part.exported
          .map(kind)
          .exists(k => !part.original.getOrElse(Vector.empty).map(kind).contains(k))
      )
    )
    println(s"files whose export has an error its original had not: $worse")
    made
      .groupBy(_._1)
      .toVector
      .sortBy(-_._2.length)
      .take(40)
      .foreach((key, all) => println(s"  ${all.length} parts: $key"))
    println("errors the originals had too (parts):")
    checked
      .flatMap(part =>
        part.exported.map(kind).distinct.filter(k => part.original.exists(_.map(kind).contains(k)))
      )
      .groupBy(identity)
      .toVector
      .sortBy(-_._2.length)
      .take(20)
      .foreach((key, all) => println(s"  ${all.length}: $key"))
    val unchecked = done.flatMap(_.parts.filterNot(_.checked).map(_.root)).groupBy(identity)
    println("parts without a schema here, by root namespace:")
    unchecked.toVector
      .sortBy(-_._2.length)
      .foreach((root, all) => println(s"  ${all.length}: $root"))
    details.foreach { file =>
      val lines = done.flatMap { outcome =>
        outcome.parts.flatMap { part =>
          val before = part.original.getOrElse(Vector.empty)
          part.exported.map { message =>
            val side = if before.contains(message) then "both" else "export"
            Vector(outcome.file, part.part, side, message.replace('\t', ' ')).mkString("\t")
          }
        }
      }
      Files.write(file, (lines.mkString("\n") + "\n").getBytes("UTF-8"))
    }
