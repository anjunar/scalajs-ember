package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference}

import scala.concurrent.{ExecutionContext, Future}

/** A DOCX file, and what the export could not say in it. */
final case class DocxExported(bytes: Array[Byte], losses: Vector[DocxLoss])

/** An Ember document to DOCX (docs/WORD-LEVEL-PLAN.md, 5.10): the twin of [[DocxImport]].
  *
  * A document that came from a file goes back into that file's parts: what Ember maps is written
  * into the elements the file had (D-WL132), foreign objects and preserved parts are written back
  * as they came, relationships keep their ids (F-WL4-14). A document made in Ember gets the parts a
  * word processor needs: the document, its styles, its settings.
  */
object DocxExport:

  /** Writes `document`.
    *
    * @param media
    *   where the pictures and embedded files of preserved parts are; a reference it cannot load is
    *   an error, because the file would name a part it does not have
    */
  def write(
      document: DocumentRead,
      media: DocxMediaStore,
      limits: DocxLimits = DocxLimits.default
  )(using ExecutionContext): Future[Either[DocxError, DocxExported]] =
    new Writer(document, media, limits).write.run

  private val MainName      = "/word/document.xml"
  private val StylesName    = "/word/styles.xml"
  private val NumberingName = "/word/numbering.xml"
  private val SettingsName  = "/word/settings.xml"
  private val CoreName      = "/docProps/core.xml"
  private val AppName       = "/docProps/app.xml"

  private final class Writer(document: DocumentRead, media: DocxMediaStore, limits: DocxLimits)(
      using ExecutionContext
  ):

    private val losses = new DocxLoss.Report
    private val parts  = PreservedPartNode.all(document)

    private def tree(part: PreservedPartNode): Option[XElem] = part.content match
      case DocxPartContent.Xml(text) => XmlTree.parse(text, limits).toOption
      case _                         => None

    private def find(test: PreservedPartNode => Boolean): Option[PreservedPartNode] =
      parts.find(test)

    /** The bytes of the pictures the export needs from the store: of a source no preserved part
      * holds, and of a picture made in Ember that does not give its whole size (D-WL155).
      */
    def write: Step[DocxExported] =
      val held = parts.collect {
        case PreservedPartNode(_, _, _, DocxPartContent.Media(reference), _, _, _) => reference
      }.toSet
      val wanted = document.nodes
        .collect {
          case image: ImageNode
              if !held(image.source) || (image.format.get(DocxDrawing.propertyId).isEmpty &&
                (image.width.isEmpty || image.height.isEmpty)) =>
            image.source
        }
        .toVector
        .distinct
      Step
        .traverse(wanted)(source =>
          Step.from(media.load(source).map(found => Right(found.map(source -> _))))
        )
        .flatMap(found => written(found.flatten.toMap))

    private def written(loaded: Map[MediaReference, Array[Byte]]): Step[DocxExported] =
      val main        = find(part => part.merged && Wml.mainTypes(part.contentType))
      val styles      = find(part => part.merged && part.contentType == Wml.StylesType)
      val numbered    = find(part => part.merged && part.contentType == Wml.NumberingType)
      val settings    = find(_.contentType == Wml.SettingsType)
      val theme       = find(_.contentType == Wml.ThemeType)
      val core        = find(_.contentType == Wml.CoreType)
      val app         = find(_.contentType == Wml.ExtendedType)
      val props       = new Props(Theme.read(theme.flatMap(tree), settings.flatMap(tree)))
      val sheet       = StyleSheet.of(document)
      val metadata    = MetadataNode.of(document).getOrElse(MetadataNode(MetadataNode.fixedId))
      val mainName    = main.fold(MainName)(_.name)
      val existing    = main.fold(Vector.empty[DocxRelationship])(_.relationships)
      val links       = new LinkIds(existing)
      val definitions = NumberingCatalog
        .nodeOf(document)
        .toVector
        .flatMap(_.children)
        .flatMap(document.node)
        .collect { case found: NumberingDefinitionNode => found }
      val numbering =
        new DocxNumbering.Writer(numbered.flatMap(tree), definitions, props, losses)
      val pictures =
        new PictureWriter(mainName, parts, existing, loaded, links, losses, limits)
      val body = new BodyWriter(
        document,
        props,
        sheet,
        links,
        losses,
        limits,
        numbering,
        Some(pictures)
      ).blocks(
        document
          .node(document.rootId)
          .collect { case root: ElementNode => root.children }
          .getOrElse(Vector.empty)
      )
      val shell = main
        .flatMap(tree)
        .getOrElse(
          XElem(
            Wml.w("document"),
            children = Vector(XElem(Wml.w("body"))),
            declared = Vector("w" -> Wml.W, "r" -> Wml.R)
          )
        )
      // Every drawing under an id of its own: a copy made in Ember and a new picture get one (D-WL156).
      val withBody = Drawings.unique(shell.copy(children = shell.children.map {
        case element: XElem if element.name == Wml.w("body") =>
          element.copy(children = body ++ element.elements.filter(_.name == Wml.w("sectPr")))
        case other => other
      }))
      val newParts = pictures.newParts.map(part => part.name -> part).toMap
      // Every namespace beyond the standard is an extension, which a reader may pass by, as Word
      // declares its own (Wml.standard).
      val extensions = withBody.descendants
        .flatMap(element => element.name.namespace +: element.attributes.map(_.name.namespace))
        .filter(namespace => namespace.nonEmpty && !Wml.standard(namespace))
        .toVector
        .distinct
      val ignorable = withBody.attr(XName(Wml.Mc, "Ignorable")).toVector.flatMap(XmlTree.tokens)
      val declaredIgnorable = ignorable.flatMap(token => XmlTree.namespacesOf(token)).toSet
      val missing           = extensions.filterNot(declaredIgnorable)
      val mainTree          =
        if missing.isEmpty then withBody
        else
          withBody.withAttribute(
            XName(Wml.Mc, "Ignorable"),
            (ignorable ++ missing.map(ns => s"{$ns}")).mkString(" ")
          )
      // What the content still names: a relationship of content that nothing names is left out.
      val named = mainTree.descendants
        .flatMap(_.attributes)
        .collect {
          case XAttr(XName(Wml.R, _), value)       => value
          case XAttr(XName(Wml.O, "relid"), value) => value
        }
        .toSet
      val wantStyles = styles.isEmpty && (sheet.styles.nonEmpty || !sheet.defaults.isEmpty)
      // The styles before the numbering part: both name the instances it holds.
      val writtenStyles =
        if styles.isDefined || wantStyles then
          Some(DocxStyles.write(sheet, styles.flatMap(tree), props, losses, numbering))
        else None
      val writtenNumbering = numbering.part()
      val wantNumbering    = numbered.isEmpty && writtenNumbering.isDefined
      val wantSettings     = settings.isEmpty && main.isEmpty
      val wantCore         = core.isEmpty && metadata.values.exists((name, _) =>
        DocxMetadata.elements.exists(e => e._1 == name && e._2)
      )
      val wantApp = app.isEmpty && metadata.values.exists((name, _) =>
        DocxMetadata.elements.exists(e => e._1 == name && !e._2)
      )
      val mainPart  = PartName.unsafe(mainName)
      val stylesRel = Option.when(wantStyles)(
        DocxRelationship(
          links.fresh(),
          Wml.StylesRel,
          PartName.relative(Some(mainPart), PartName.unsafe(StylesName))
        )
      )
      val settingsRel = Option.when(wantSettings)(
        DocxRelationship(
          links.fresh(),
          Wml.SettingsRel,
          PartName.relative(Some(mainPart), PartName.unsafe(SettingsName))
        )
      )
      val numberingRel = Option.when(wantNumbering)(
        DocxRelationship(
          links.fresh(),
          Wml.NumberingRel,
          PartName.relative(Some(mainPart), PartName.unsafe(NumberingName))
        )
      )
      val mainRelationships = existing.filter { relationship =>
        if Wml.contentKinds(relationship.kind) then named(relationship.id) else true
      } ++ links.result ++ stylesRel ++ numberingRel ++ settingsRel
      // The parts the package reaches from its own relationships.
      val byName      = parts.map(part => part.name -> part).toMap
      val packageRels =
        parts.flatMap(part =>
          part.incoming.filter(_.source.isEmpty).map(incoming => (incoming, part.name))
        ) ++
          Option.when(main.isEmpty)(
            (DocxIncoming(None, "rId1", Wml.OfficeDocumentRel), mainName)
          ) ++
          Option.when(wantCore)((DocxIncoming(None, "rIdCore", Wml.CoreRel), CoreName)) ++
          Option.when(wantApp)((DocxIncoming(None, "rIdApp", Wml.ExtendedRel), AppName))
      def outgoing(name: String): Vector[DocxRelationship] =
        if name == mainName then mainRelationships
        else byName.get(name).fold(Vector.empty)(_.relationships)
      def resolved(source: String, relationship: DocxRelationship): Option[PartName] =
        if relationship.external then None
        else PartName.resolve(Some(PartName.unsafe(source)), relationship.target).toOption
      val generated = newParts.keySet ++ Set(mainName) ++ Option.when(wantStyles)(StylesName) ++
        Option.when(wantNumbering)(NumberingName) ++ Option.when(
          wantSettings
        )(SettingsName) ++
        Option.when(wantCore)(CoreName) ++ Option.when(wantApp)(AppName)
      def exists(name: String) = byName.contains(name) || generated(name)
      var seen                 = packageRels.map(_._2).filter(exists).toSet
      var open                 = seen.toVector
      while open.nonEmpty do
        val name = open.head
        open = open.tail
        outgoing(name)
          .flatMap(resolved(name, _))
          .map(_.value)
          .filter(exists)
          .filterNot(seen)
          .foreach { found =>
            seen += found
            open :+= found
          }
      val order = (Vector(mainName) ++ Option.when(wantStyles)(StylesName) ++
        Option.when(wantNumbering)(NumberingName) ++ Option.when(
          wantSettings
        )(SettingsName) ++
        parts.map(_.name) ++ pictures.newParts.map(_.name) ++ Option.when(wantCore)(
          CoreName
        ) ++ Option.when(wantApp)(
          AppName
        )).distinct.filter(seen)
      def xml(name: String, content: XElem): Array[Byte]     = Utf8.encode(XmlWriter.write(content))
      def content(name: String): Step[(String, Array[Byte])] =
        if name == mainName then
          Step.pure(main.fold(Wml.MainType)(_.contentType) -> xml(name, mainTree))
        else if name == StylesName && wantStyles then
          Step.pure(Wml.StylesType -> xml(name, writtenStyles.get))
        else if name == NumberingName && wantNumbering then
          Step.pure(Wml.NumberingType -> xml(name, writtenNumbering.get))
        else if name == SettingsName && wantSettings then
          Step.pure(Wml.SettingsType -> xml(name, DocxExport.settings))
        else if name == CoreName && wantCore then
          Step.pure(
            Wml.CoreType -> xml(name, DocxMetadata.write(DocxExport.core, metadata, core = true))
          )
        else if name == AppName && wantApp then
          Step.pure(
            Wml.ExtendedType -> xml(
              name,
              DocxMetadata.write(DocxExport.app, metadata, core = false)
            )
          )
        else if newParts.contains(name) then
          Step.pure(newParts(name).contentType -> newParts(name).bytes)
        else
          val part = byName(name)
          if styles.contains(part) then Step.pure(part.contentType -> xml(name, writtenStyles.get))
          else if numbered.contains(part) && writtenNumbering.isDefined then
            Step.pure(part.contentType -> xml(name, writtenNumbering.get))
          else if core.contains(part) && part.merged then
            Step.pure(
              part.contentType -> xml(
                name,
                tree(part).fold(DocxExport.core)(DocxMetadata.write(_, metadata, core = true))
              )
            )
          else if app.contains(part) && part.merged then
            Step.pure(
              part.contentType -> xml(
                name,
                tree(part).fold(DocxExport.app)(DocxMetadata.write(_, metadata, core = false))
              )
            )
          else
            part.content match
              case DocxPartContent.Xml(text) => Step.pure(part.contentType -> Utf8.encode(text))
              case DocxPartContent.Media(reference) =>
                Step.from(media.load(reference).map {
                  case Some(bytes) => Right(part.contentType -> bytes)
                  case None        =>
                    Left(DocxError.Unwritable("the media store has not the bytes of a part"))
                })
      for
        outputs <- Step.traverse(order)(name =>
          content(name).map((kind, bytes) => OutputPart(PartName.unsafe(name), kind, bytes))
        )
        bytes <- Step.from {
          val relationships: Map[Option[PartName], Vector[Relationship]] =
            (Map(None -> packageRels.filter((_, name) => seen(name)).map { (incoming, name) =>
              Relationship(incoming.id, incoming.kind, Right(PartName.unsafe(name)))
            }) ++ order.map { name =>
              val source = PartName.unsafe(name)
              Some(source) -> outgoing(name).flatMap { relationship =>
                if relationship.external then
                  Some(
                    Relationship(
                      relationship.id,
                      relationship.kind,
                      Left(relationship.target),
                      external = true
                    )
                  )
                else
                  resolved(name, relationship) match
                    case Some(target) if seen(target.value) =>
                      Some(Relationship(relationship.id, relationship.kind, Right(target)))
                    case Some(_) => None
                    case None    =>
                      Some(
                        Relationship(relationship.id, relationship.kind, Left(relationship.target))
                      )
              }
            }).filter(_._2.nonEmpty)
          PackageWriter.write(outputs, relationships)
        }
      yield DocxExported(bytes, losses.result)

  /** The settings of a new document: Word's tab stop, and the compatibility of Word 2013 and later,
    * so that Word does not open it in compatibility mode (D-WL133).
    */
  private val settings: XElem =
    XElem(
      Wml.w("settings"),
      children = Vector(
        Field.element("defaultTabStop", "val" -> "720"),
        XElem(
          Wml.w("compat"),
          children = Vector(
            Field.element(
              "compatSetting",
              "name" -> "compatibilityMode",
              "uri"  -> "http://schemas.microsoft.com/office/word",
              "val"  -> "15"
            )
          )
        )
      ),
      declared = Vector("w" -> Wml.W)
    )

  private val core: XElem =
    XElem(
      XName(Wml.CP, "coreProperties"),
      declared = Vector("cp" -> Wml.CP, "dc" -> Wml.DC)
    )

  private val app: XElem =
    XElem(XName(Wml.ExtendedNs, "Properties"), declared = Vector("" -> Wml.ExtendedNs))
