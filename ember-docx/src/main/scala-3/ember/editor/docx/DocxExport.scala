package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.field.{FieldContext, TocEntries}
import ember.editor.image.{ImageNode, MediaReference}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.review.{ProtectionNode, TrackChangesNode}
import ember.editor.section.*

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
    new Writer(document, media, limits, FieldContext.flow).write.run

  /** Writes `document` with what a layout knows of its fields (DX3): the pages a table of contents
    * lists and a page reference shows, and the values of the page fields of a field made in Ember.
    * Without them the export writes the fields whose pages it does not know for Word to update.
    */
  def write(
      document: DocumentRead,
      media: DocxMediaStore,
      fields: FieldContext,
      limits: DocxLimits
  )(using ExecutionContext): Future[Either[DocxError, DocxExported]] =
    new Writer(document, media, limits, fields).write.run

  /** Writes `document` as a template, a `.dotx` file (WL10, D-WL261): the same as [[write]] but for
    * the type of its main part.
    */
  private[docx] def writeTemplate(
      document: DocumentRead,
      media: DocxMediaStore,
      fields: FieldContext,
      limits: DocxLimits
  )(using ExecutionContext): Future[Either[DocxError, DocxExported]] =
    new Writer(document, media, limits, fields, Some(Wml.TemplateType)).write.run

  private val MainName      = "/word/document.xml"
  private val StylesName    = "/word/styles.xml"
  private val NumberingName = "/word/numbering.xml"
  private val SettingsName  = "/word/settings.xml"
  private val CoreName      = "/docProps/core.xml"
  private val AppName       = "/docProps/app.xml"

  /** The elements a section break of the body can stand in: a paragraph's properties, and the
    * content controls and custom XML around paragraphs.
    */
  private val breakHolders =
    Set("p", "pPr", "sdt", "sdtContent", "customXml").map(Wml.w)
  private def holdsBreaks(name: XName): Boolean = breakHolders(name)

  private final class Writer(
      document: DocumentRead,
      media: DocxMediaStore,
      limits: DocxLimits,
      fields: FieldContext,
      mainType: Option[String] = None
  )(using ExecutionContext):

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
      val mainPart    = PartName.unsafe(mainName)
      val existing    = main.fold(Vector.empty[DocxRelationship])(_.relationships)
      val links       = new LinkIds(existing)
      val byName      = parts.map(part => part.name -> part).toMap
      val definitions = NumberingCatalog
        .nodeOf(document)
        .toVector
        .flatMap(_.children)
        .flatMap(document.node)
        .collect { case found: NumberingDefinitionNode => found }
      val numbering =
        new DocxNumbering.Writer(numbered.flatMap(tree), definitions, props, losses)
      // The bookmarks the fields and tables of contents made in Ember point at, known before any
      // block is written (D-WL184).
      // Comments and changes where the schema has the review (DX4): their numbers and ranges are
      // known before any block is written.
      val reviewing = DocxReview.mapped(document.schema)
      val tracking  = reviewing && TrackChangesNode.isOn(document)
      // Restrict Editing, where the schema has it (WL10, D-WL246).
      val protecting = DocxReview.protecting(document.schema)
      val protection = ProtectionNode.of(document)
      // The recipients of a mail merge are the document's own; Word keeps a link to a data source
      // instead, so they stay behind, and the merge fields with them (D-WL231).
      if ember.editor.field.MailMergeNode.of(document).isDefined then
        losses.add(DocxLossKind.DroppedContent, "the recipients of a mail merge")
      val review    = Option.when(reviewing)(new ReviewWriter(document, props, sheet, losses))
      val bookmarks = new DocxBookmarks(document, limits)
      bookmarks.prepare(
        field =>
          field.marks.get(DocxFieldCode.markId).exists {
            case code: DocxFieldCode => code.kind == DocxFieldCode.fingerprint(field.field)
            case _                   => false
          },
        toc => TocEntries.of(document, toc.spec, fields).map(_.target)
      )
      // The part names in use: every writer of a picture takes its new names from them.
      val taken = scala.collection.mutable.HashSet.from(parts.map(_.name))
      // Pictures float where the schema has pages (WL9, D-WL223).
      val floats = document.schema.knows(SectionNode.typeId) &&
        document.schema.knows(FirstSectionNode.typeId)
      val pictures =
        new PictureWriter(
          mainName,
          parts,
          existing,
          loaded,
          links,
          losses,
          limits,
          Some(taken),
          floats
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
      // The last section as the file kept it, where the import did not map the sections.
      val keptSection =
        shell.child(Wml.w("body")).toVector.flatMap(_.elements).filter(_.name == Wml.w("sectPr"))
      val mapped = keptSection.isEmpty

      // ---- Headers and footers (DX3): each story into the part it came from, the rest into new
      // parts; two sections that name one part keep naming it while their stories are the same.
      final class StoryPart(
          val name: String,
          val contentType: String,
          val shell: XElem,
          rels: Vector[DocxRelationship]
      ):
        val links    = new LinkIds(rels)
        val pictures =
          new PictureWriter(name, parts, rels, loaded, links, losses, limits, Some(taken), floats)
        val writer = new BodyWriter(
          document,
          props,
          sheet,
          links,
          losses,
          limits,
          numbering,
          Some(pictures),
          bookmarks = Some(bookmarks),
          fieldContext = fields,
          review = review
        )
        val existing = rels
        var content  = Vector.empty[XElem]
      val stories = scala.collection.mutable.LinkedHashMap.empty[String, StoryPart]
      def storyContent(part: StoryPart, story: HeaderFooterNode): Vector[XElem] =
        val written = part.writer.blocks(story.children)
        if written.isEmpty then Vector(XElem(Wml.w("p"))) else written
      def sameContent(a: Vector[XElem], b: Vector[XElem]): Boolean =
        a.length == b.length && a.lazyZip(b).forall(_.same(_))
      def resolvedPart(relationship: DocxRelationship): Option[PreservedPartNode] =
        Option
          .when(!relationship.external)(relationship)
          .flatMap(found => PartName.resolve(Some(mainPart), found.target).toOption)
          .flatMap(part => byName.get(part.value))
      // The story shell a relationship of the main part names.
      def storyShellOf(id: String): Option[PreservedPartNode] =
        existing
          .find(_.id == id)
          .flatMap(resolvedPart)
          .filter(part =>
            part.merged && (part.contentType == Wml.HeaderType || part.contentType == Wml.FooterType)
          )
      def freshStory(story: HeaderFooterNode): String =
        val (base, kind, contentType) = story.role match
          case HeaderFooterRole.Header => ("header", Wml.HeaderRel, Wml.HeaderType)
          case HeaderFooterRole.Footer => ("footer", Wml.FooterRel, Wml.FooterType)
        val name = Iterator
          .from(1)
          .map(n => s"/word/$base$n.xml")
          .find(candidate => !taken(candidate) && !stories.contains(candidate))
          .get
        taken += name
        val root = XElem(
          Wml.w(if story.role == HeaderFooterRole.Header then "hdr" else "ftr"),
          declared = Vector("w" -> Wml.W, "r" -> Wml.R)
        )
        val part = new StoryPart(name, contentType, root, Vector.empty)
        part.content = storyContent(part, story)
        stories(name) = part
        links.internal(kind, PartName.relative(Some(mainPart), PartName.unsafe(name)))
      def place(story: HeaderFooterNode, linked: Option[(String, PreservedPartNode)]): String =
        linked match
          case Some((id, found)) if !stories.contains(found.name) =>
            val part = new StoryPart(
              found.name,
              found.contentType,
              tree(found).getOrElse(XElem(Wml.w("hdr"))),
              found.relationships
            )
            part.content = storyContent(part, story)
            stories(found.name) = part
            id
          case Some((id, found)) =>
            val part = stories(found.name)
            if sameContent(part.content, storyContent(part, story)) then id else freshStory(story)
          case None => freshStory(story)

      // ---- Notes (DX3, D-WL188): each kind into the part it came from, after the notes the part
      // keeps, under ids after theirs; or into a new part with Word's separators.
      val noteParts = scala.collection.mutable.HashMap.empty[NoteKind, Option[StoryPart]]
      def notePart(kind: NoteKind): Option[StoryPart] =
        noteParts.getOrElseUpdate(
          kind, {
            val linked = existing
              .filter(_.kind == DocxNotes.relationship(kind))
              .flatMap(resolvedPart)
              .headOption
            linked match
              case Some(found) if found.merged =>
                val root = tree(found).getOrElse(DocxNotes.fresh(kind))
                val part = new StoryPart(
                  found.name,
                  found.contentType,
                  root.copy(children = Vector.empty),
                  found.relationships
                )
                part.content = root.children.collect { case element: XElem => element }
                stories(found.name) = part
                Some(part)
              case Some(_) =>
                // A part the import kept unread: its notes are the file's.
                losses.add(DocxLossKind.DroppedContent, "a note of a part Ember keeps unread")
                None
              case None =>
                val base = DocxNotes.root(kind)
                val name = Iterator
                  .from(0)
                  .map(n => if n == 0 then s"/word/$base.xml" else s"/word/$base$n.xml")
                  .find(candidate => !taken(candidate) && !stories.contains(candidate))
                  .get
                taken += name
                val root = DocxNotes.fresh(kind)
                val part = new StoryPart(
                  name,
                  DocxNotes.contentType(kind),
                  root.copy(children = Vector.empty),
                  Vector.empty
                )
                part.content = root.elements
                stories(name) = part
                links.internal(
                  DocxNotes.relationship(kind),
                  PartName.relative(Some(mainPart), PartName.unsafe(name))
                )
                Some(part)
          }
        )
      val nextNote = scala.collection.mutable.HashMap.empty[NoteKind, Int]
      val noteSink = new DocxNotes.Sink:
        def reference(note: NoteNode): Option[String] =
          notePart(note.kind).map { part =>
            val id = nextNote.getOrElse(
              note.kind,
              (DocxNotes.idsOf(XElem(Wml.w("notes"), children = part.content)) :+ 0).max + 1
            )
            nextNote(note.kind) = id + 1
            part.content = part.content :+ XElem(
              Wml.w(DocxNotes.note(note.kind)),
              Vector(XAttr(Wml.w("id"), id.toString)),
              part.writer.noteContent(note)
            )
            id.toString
          }

      // ---- Sections (DX3): each section's `w:sectPr`, at its end. A section that came from the
      // file writes its own setup into the element it had; one made in Ember writes its whole setup.
      val sections = Sections.of(document)
      // The body is written before the headers and footers, as the import reads them (the body,
      // then the sections in order), so that a list of the body counts as it did there. A section
      // break holds a stand-in until the properties of the section it ends are known.
      val standIn = XName("urn:ember:docx:section", "stand-in")
      val breaks  = sections
        .drop(1)
        .flatMap(section =>
          section.node.map(
            _ -> XElem(Wml.w("sectPr"), Vector(XAttr(standIn, (section.index - 1).toString)))
          )
        )
        .toMap
      val written = new BodyWriter(
        document,
        props,
        sheet,
        links,
        losses,
        limits,
        numbering,
        Some(pictures),
        breaks,
        Some(bookmarks),
        fields,
        Some(noteSink),
        review
      ).blocks(
        document
          .node(document.rootId)
          .collect { case root: ElementNode => root.children }
          .getOrElse(Vector.empty)
      )
      def sectPrOf(section: Section): Option[XElem] =
        val node = section.node.flatMap(document.node).collect { case found: SectionSetupNode =>
          found
        }
        val setup   = node.fold(FormatSet.empty)(_.setup)
        val carrier = DocxSections.carrierOf(setup, limits)
        val first   = section.index == 0
        val own     = node.toVector.flatMap(found => HeaderFooters.own(document, found.id))
        val carried = carrier.toVector.flatMap(_.elements).filter(DocxSections.isReference)
        val bySlot  = own.map(story => (story.role, story.variant) -> story).toMap
        val placed = scala.collection.mutable.HashSet.empty[(HeaderFooterRole, HeaderFooterVariant)]
        // The file's references where they stand, as the file wrote them: a story goes back under
        // its relationship; one to a part Ember keeps without reading, or of a kind Word does not
        // name, stays; one whose story is gone goes with it.
        val carriedReferences = carried.flatMap { reference =>
          val id = reference.attr(Wml.r("id"))
          DocxSections.slotOf(reference) match
            case Some(slot) if mapped && bySlot.contains(slot) =>
              Option.when(placed.add(slot)) {
                val linked  = id.flatMap(found => storyShellOf(found).map(found -> _))
                val written = place(bySlot(slot), linked)
                if id.contains(written) then reference
                else
                  reference.copy(attributes =
                    reference.attributes.map(attribute =>
                      if attribute.name == Wml.r("id") then XAttr(attribute.name, written)
                      else attribute
                    )
                  )
              }
            case Some(_) => Option.when(id.exists(storyShellOf(_).isEmpty))(reference)
            case None    => Some(reference)
        }
        // A story made in Ember under a relationship of its own.
        val added =
          if !mapped then Vector.empty
          else
            own.filterNot(story => placed((story.role, story.variant))).map { story =>
              DocxSections.reference(story.role, story.variant, place(story, None))
            }
        val references = carriedReferences ++ added
        if !mapped && own.nonEmpty then
          losses.add(DocxLossKind.DroppedContent, "a header or footer of a section the file keeps")
        val mappedValues =
          if carrier.isDefined then
            setup.properties.filter(property => DocxSections.fields.exists(_.owns(property)))
          else if node.isDefined || main.isEmpty || !first then
            DocxSections.effective(section.setup, Option.when(!first)(section.start))
          else Vector.empty
        // Word inherits no line numbers: a section that numbers its lines says so itself (WL9).
        val lines  = LineNumbering.of(document).lift(section.index).filter(_.on)
        val values =
          if mappedValues.exists(_.propertyId == LineNumbering.propertyId) then mappedValues
          else mappedValues ++ lines
        Option.when(
          carrier.isDefined || node.isDefined || main.isEmpty || !first || references.nonEmpty
        )(
          DocxSections.write(values, carrier, references, first)
        )
      val sectPrs = sections.map(sectPrOf)
      // A break ends the section before it: its `w:sectPr` goes into the paragraph before it.
      def filled(element: XElem): XElem =
        if element.name == Wml.w("sectPr") then
          element
            .attr(standIn)
            .flatMap(_.toIntOption)
            .map(index => sectPrs(index).getOrElse(Field.element("sectPr")))
            .getOrElse(element)
        else if DocxExport.holdsBreaks(element.name) then
          element.copy(children = element.children.map {
            case child: XElem => filled(child)
            case other        => other
          })
        else element
      val body         = if breaks.isEmpty then written else written.map(filled)
      val finalSection = if mapped then sectPrs.lastOption.flatten.toVector else keptSection
      // ---- Comments (DX4): into the part they came from, or into a new one, with the extended
      // part that says which comment answers which and whether a thread is resolved.
      review.foreach { found =>
        def linked(kind: String) = existing.filter(_.kind == kind).flatMap(resolvedPart).headOption
        def part(
            kind: String,
            base: String,
            contentType: String,
            root: XElem
        ): Option[StoryPart] =
          linked(kind) match
            case Some(found) if found.merged =>
              val part = new StoryPart(
                found.name,
                found.contentType,
                tree(found).getOrElse(root).copy(children = Vector.empty),
                found.relationships
              )
              stories(found.name) = part
              Some(part)
            case Some(_) =>
              losses.add(DocxLossKind.DroppedContent, "a comment of a part Ember keeps unread")
              None
            case None =>
              val name = Iterator
                .from(0)
                .map(n => if n == 0 then s"/word/$base.xml" else s"/word/$base$n.xml")
                .find(candidate => !taken(candidate) && !stories.contains(candidate))
                .get
              taken += name
              val part = new StoryPart(name, contentType, root, Vector.empty)
              stories(name) = part
              links.internal(kind, PartName.relative(Some(mainPart), PartName.unsafe(name)))
              Some(part)
        val wanted   = found.anchored.nonEmpty
        val comments =
          if wanted || linked(DocxReview.CommentsRel).exists(_.merged) then
            part(
              DocxReview.CommentsRel,
              "comments",
              DocxReview.CommentsType,
              XElem(Wml.w("comments"), declared = Vector("w" -> Wml.W, "r" -> Wml.R))
            )
          else None
        comments.foreach { written =>
          val (elements, entries) = found.comments(written.writer.blocks)
          written.content = elements
          val extended =
            if entries.nonEmpty || linked(DocxReview.CommentsExtendedRel).exists(_.merged) then
              part(
                DocxReview.CommentsExtendedRel,
                "commentsExtended",
                DocxReview.CommentsExtendedType,
                XElem(XName(Wml.W15, "commentsEx"), declared = Vector("w15" -> Wml.W15))
              )
            else None
          extended.foreach(_.content = entries)
        }
      }
      // Every drawing under an id of its own: a copy made in Ember and a new picture get one (D-WL156).
      val withBody = Drawings.unique(shell.copy(children = shell.children.map {
        case element: XElem if element.name == Wml.w("body") =>
          element.copy(children = body ++ finalSection)
        case other => other
      }))
      val added    = pictures.newParts ++ stories.values.flatMap(_.pictures.newParts)
      val newParts = added.map(part => part.name -> part).toMap
      // Every namespace beyond the standard is an extension, which a reader may pass by, as Word
      // declares its own (Wml.standard).
      def ignorable(root: XElem): XElem =
        val extensions = root.descendants
          .flatMap(element => element.name.namespace +: element.attributes.map(_.name.namespace))
          .filter(namespace => namespace.nonEmpty && !Wml.standard(namespace))
          .toVector
          .distinct
        val listed   = root.attr(XName(Wml.Mc, "Ignorable")).toVector.flatMap(XmlTree.tokens)
        val declared = listed.flatMap(token => XmlTree.namespacesOf(token)).toSet
        val missing  = extensions.filterNot(declared)
        if missing.isEmpty then root
        else
          root.withAttribute(
            XName(Wml.Mc, "Ignorable"),
            (listed ++ missing.map(ns => s"{$ns}")).mkString(" ")
          )
      val mainTree = ignorable(withBody)
      // What the content of a part still names: a relationship of content that nothing names is
      // left out.
      def named(root: XElem): Set[String] =
        root.descendants
          .flatMap(_.attributes)
          .collect {
            case XAttr(XName(Wml.R, _), value)       => value
            case XAttr(XName(Wml.O, "relid"), value) => value
          }
          .toSet
      val mainNamed  = named(mainTree)
      val storyTrees = stories.values.map { part =>
        part.name -> ignorable(part.shell.copy(children = part.content))
      }.toMap
      val wantStyles = styles.isEmpty && (sheet.styles.nonEmpty || !sheet.defaults.isEmpty)
      // The styles before the numbering part: both name the instances it holds.
      val writtenStyles =
        if styles.isDefined || wantStyles then
          Some(DocxStyles.write(sheet, styles.flatMap(tree), props, losses, numbering))
        else None
      val writtenNumbering = numbering.part()
      val wantNumbering    = numbered.isEmpty && writtenNumbering.isDefined
      val wantSettings     = settings.isEmpty && (main.isEmpty || tracking || protection.isDefined)
      val wantCore         = core.isEmpty && metadata.values.exists((name, _) =>
        DocxMetadata.elements.exists(e => e._1 == name && e._2)
      )
      val wantApp = app.isEmpty && metadata.values.exists((name, _) =>
        DocxMetadata.elements.exists(e => e._1 == name && !e._2)
      )
      // Whether even pages have headers of their own: the document's, in its settings (D-WL162).
      val oddEven = HeaderFooters.oddEven(document)
      // The settings: whether even pages have headers of their own and the hyphenation (WL9), where
      // the sections are mapped, and whether changes are tracked, where the review is (DX4).
      def settingsOf(found: XElem): XElem =
        val paged =
          if mapped then
            DocxSections.withHyphenation(
              DocxSections.withOddEven(found, oddEven),
              Hyphenation.of(document)
            )
          else found
        val reviewed = if reviewing then DocxReview.withTracking(paged, tracking) else paged
        if protecting then DocxReview.withProtection(reviewed, protection) else reviewed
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
      def kept(rels: Vector[DocxRelationship], names: Set[String]) =
        rels.filter(relationship => !Wml.contentKinds(relationship.kind) || names(relationship.id))
      val mainRelationships =
        kept(existing, mainNamed) ++ links.result ++ stylesRel ++ numberingRel ++
          settingsRel
      val storyRelationships = stories.values.map { part =>
        part.name -> (kept(part.existing, named(storyTrees(part.name))) ++ part.links.result)
      }.toMap
      // The parts the package reaches from its own relationships.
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
        else
          storyRelationships.getOrElse(name, byName.get(name).fold(Vector.empty)(_.relationships))
      def resolved(source: String, relationship: DocxRelationship): Option[PartName] =
        if relationship.external then None
        else PartName.resolve(Some(PartName.unsafe(source)), relationship.target).toOption
      val generated = newParts.keySet ++ stories.keySet ++ Set(mainName) ++
        Option.when(wantStyles)(StylesName) ++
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
        parts.map(_.name) ++ stories.keys ++ added.map(_.name) ++ Option.when(wantCore)(
          CoreName
        ) ++ Option.when(wantApp)(
          AppName
        )).distinct.filter(seen)
      def xml(name: String, content: XElem): Array[Byte]     = Utf8.encode(XmlWriter.write(content))
      def content(name: String): Step[(String, Array[Byte])] =
        if name == mainName then
          Step.pure(
            mainType.orElse(main.map(_.contentType)).getOrElse(Wml.MainType) -> xml(name, mainTree)
          )
        else if storyTrees.contains(name) then
          Step.pure(stories(name).contentType -> xml(name, storyTrees(name)))
        else if name == StylesName && wantStyles then
          Step.pure(Wml.StylesType -> xml(name, writtenStyles.get))
        else if name == NumberingName && wantNumbering then
          Step.pure(Wml.NumberingType -> xml(name, writtenNumbering.get))
        else if name == SettingsName && wantSettings then
          Step.pure(
            Wml.SettingsType -> xml(name, settingsOf(DocxExport.settings))
          )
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
          else if settings.contains(part) && tree(part).exists(found =>
              !(settingsOf(found) eq found)
            )
          then Step.pure(part.contentType -> xml(name, settingsOf(tree(part).get)))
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
