package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.image.{ImageNode, MediaReference}
import ember.editor.link.LinkUrlPolicy
import ember.editor.list.{ListKind, ListNode}
import ember.editor.note.{NoteKind, NoteNode}
import ember.editor.review.{CommentNode, CommentThreadNode, CommentsNode, TrackChangesNode}
import ember.editor.field.{FieldNode, TocNode}
import ember.editor.section.{FirstSectionNode, HeaderFooterNode, Hyphenation, LineNumbering, OddEvenPages, PageSetup, SectionNode, TextBoxNode}

import scala.concurrent.{ExecutionContext, Future}

/** A document read from a DOCX file, and what the import could neither carry over nor keep. */
final case class DocxImported(document: Document, losses: Vector[DocxLoss])

/** DOCX to an Ember document (docs/WORD-LEVEL-PLAN.md, 5.10): the same code and the same result in
  * the browser, on JavaFX and on a server.
  *
  * What the mapping knows becomes Ember's nodes, marks and properties; what it does not know is
  * kept where it stands, as foreign objects in the text, extras beside the properties and preserved
  * parts in the head, and goes back into the file through [[DocxExport]]. What neither happens to
  * is in the losses.
  *
  * The schema must know the DOCX carriers: a `DocumentProfile` with [[DocxFormat.addition]].
  */
object DocxImport:

  /** Reads `bytes` as a document of `schema`.
    *
    * @param media
    *   where the pictures and embedded files of the file go; the document holds references
    * @param generator
    *   the node ids of the new document
    * @param links
    *   which link targets become links; a link it refuses stays as Word wrote it, shown as text
    */
  def read(
      bytes: Array[Byte],
      schema: Schema,
      media: DocxMediaStore,
      generator: NodeIdGenerator,
      links: LinkUrlPolicy = LinkUrlPolicy.default,
      limits: DocxLimits = DocxLimits.default
  )(using ExecutionContext): Future[Either[DocxError, DocxImported]] =
    OpcPackage
      .open(bytes, limits)
      .flatMap(pkg => new Reader(pkg, schema, media, generator, links, limits).read)
      .run

  /** How a part of the package is handled. */
  private enum Role:
    case Main, Styles, Numbering, Theme, Settings, Core, Extended, Dropped, Other

  private final class Reader(
      pkg: OpcPackage,
      schema: Schema,
      media: DocxMediaStore,
      generator: NodeIdGenerator,
      links: LinkUrlPolicy,
      limits: DocxLimits
  )(using ExecutionContext):

    private val losses = new DocxLoss.Report

    private def kind(relationship: Relationship): String = Wml.relationshipKind(relationship.kind)

    def read: Step[DocxImported] =
      for
        main     <- pkg.mainDocument
        mainType <- Step.of(
          pkg
            .contentType(main)
            .filter(Wml.mainTypes)
            .toRight(
              DocxError.NotAWordDocument("the main part is no WordprocessingML document")
            )
        )
        packageRels <- pkg.relationships(None)
        mainRels    <- pkg.relationships(Some(main))
        reachable   <- reach(packageRels, main, mainRels)
        roles = this.roles(main, packageRels, mainRels)
        trees <- Step.traverse(
          Vector(
            Role.Main,
            Role.Styles,
            Role.Numbering,
            Role.Theme,
            Role.Settings,
            Role.Core,
            Role.Extended
          )
        ) { role =>
          roles.collectFirst { case (part, `role`) if reachable.contains(part) => part } match
            case Some(part) => pkg.readXml(part).map(tree => Some(role -> (part, tree)))
            case None       => Step.pure(None)
        }
        named  = trees.flatten.toMap
        strict = named.get(Role.Main).exists((_, tree) => Wml.isStrict(tree))
        normal = named.map { (role, found) =>
          val (part, tree) = found
          val transitional = if strict then Wml.normalise(tree) else tree
          role -> (
            part,
            role match
              case Role.Main | Role.Styles | Role.Numbering | Role.Settings =>
                Wml.clean(transitional)
              case _ => transitional
          )
        }
        _      <- Step.of(understood(normal.values.map(_._2).toVector))
        others <- Step.traverse(
          reachable.toVector.filterNot(part => roles.get(part).exists(_ != Role.Other))
        ) { part =>
          preserved(part, strict)
        }
        rels <- Step.traverse(reachable.toVector)(part =>
          pkg.relationships(Some(part)).map(part -> _)
        )
        document <- Step.of(build(main, mainType, packageRels, rels.toMap, normal, others))
      yield DocxImported(document, losses.result)

    /** The parts the package reaches through relationships, the main part first; the parts of
      * macros and the second style sheet are left out (5.10, appendix B).
      */
    private def reach(
        packageRels: Vector[Relationship],
        main: PartName,
        mainRels: Vector[Relationship]
    ): Step[Set[PartName]] =
      def targets(all: Vector[Relationship]) = all.filterNot(dropped).collect {
        case Relationship(_, _, Right(part), false, _) if pkg.contains(part) => part
      }
      def walk(open: Vector[PartName], seen: Set[PartName]): Step[Set[PartName]] =
        open.headOption match
          case None       => Step.pure(seen)
          case Some(part) =>
            pkg.relationships(Some(part)).flatMap { all =>
              val fresh = targets(all).filterNot(seen).distinct
              walk(open.tail ++ fresh, seen ++ fresh)
            }
      val first = (targets(packageRels) :+ main).distinct
      walk(first, first.toSet)

    private def dropped(relationship: Relationship): Boolean =
      val found = kind(relationship)
      if Wml.macroKinds(found) then
        losses.add(DocxLossKind.DroppedPart, "macros")
        true
      else if found == Wml.StylesWithEffects then true
      else false

    private def roles(
        main: PartName,
        packageRels: Vector[Relationship],
        mainRels: Vector[Relationship]
    ): Map[PartName, Role] =
      def target(all: Vector[Relationship], wanted: String): Option[PartName] =
        all.find(kind(_) == wanted).flatMap(_.target.toOption).filter(pkg.contains)
      Vector(
        Some(main -> Role.Main),
        target(mainRels, Wml.StylesRel).map(_ -> Role.Styles),
        target(mainRels, Wml.NumberingRel).map(_ -> Role.Numbering),
        target(mainRels, Wml.ThemeRel).map(_ -> Role.Theme),
        target(mainRels, Wml.SettingsRel).map(_ -> Role.Settings),
        target(packageRels, Wml.CoreRel).map(_ -> Role.Core),
        target(packageRels, Wml.ExtendedRel).map(_ -> Role.Extended)
      ).flatten.toMap

    private def understood(trees: Vector[XElem]): Either[DocxError, Unit] =
      trees.iterator
        .flatMap(Wml.notUnderstood)
        .nextOption()
        .fold(Right(()))(_ => Left(DocxError.MustUnderstand))

    private def isXml(contentType: String): Boolean =
      val lower = Ascii.lower(contentType)
      lower.endsWith("+xml") || lower == "application/xml" || lower == "text/xml"

    /** A part Ember carries without reading: XML as text (a strict part in transitional names),
      * anything else in the media store.
      */
    private def preserved(
        part: PartName,
        strict: Boolean
    ): Step[(PartName, String, DocxPartContent)] =
      val contentType = pkg.contentType(part).getOrElse("application/octet-stream")
      pkg.read(part).flatMap { bytes =>
        val text = if isXml(contentType) then OpcPackage.text(bytes).toOption else None
        text match
          case Some(xml) if !strict => Step.pure((part, contentType, DocxPartContent.Xml(xml)))
          case Some(xml)            =>
            XmlTree.parse(xml, limits) match
              case Right(tree) =>
                Step.pure(
                  (part, contentType, DocxPartContent.Xml(XmlWriter.write(Wml.normalise(tree))))
                )
              case Left(_) => Step.pure((part, contentType, DocxPartContent.Xml(xml)))
          case None =>
            Step
              .from(media.store(bytes, contentType, part.value))
              .map(reference => (part, contentType, DocxPartContent.Media(reference)))
      }

    /** The parts in the media store by the id of the relationship of a part that names them, for
      * the pictures of drawings and of foreign objects (D-WL153, D-WL158).
      */
    private def mediaOf(
        relationships: Vector[Relationship],
        stored: Map[PartName, (String, MediaReference)]
    ): Map[String, (String, MediaReference)] =
      relationships.flatMap { relationship =>
        Option
          .when(!relationship.external)(relationship.target.toOption)
          .flatten
          .flatMap(stored.get)
          .map(relationship.id -> _)
      }.toMap

    private def relationship(relationship: Relationship): DocxRelationship =
      DocxRelationship(relationship.id, kind(relationship), relationship.raw, relationship.external)

    private def build(
        main: PartName,
        mainType: String,
        packageRels: Vector[Relationship],
        rels: Map[PartName, Vector[Relationship]],
        trees: Map[Role, (PartName, XElem)],
        others: Vector[(PartName, String, DocxPartContent)]
    ): Either[DocxError, Document] =
      val ids = new Ids(generator)
      // Every drawing under an id of its own (D-WL156).
      val documentTree = Drawings.unique(trees(Role.Main)._2)
      if documentTree.name != Wml.w("document") then
        return Left(DocxError.NotAWordDocument("the main part has no w:document"))
      val theme   = Theme.read(trees.get(Role.Theme).map(_._2), trees.get(Role.Settings).map(_._2))
      val props   = new Props(theme)
      val renamed =
        trees
          .get(Role.Styles)
          .fold(Map.empty[String, String])((_, tree) => DocxStyles.renamesOf(tree))
      // The numbering before the styles, whose `w:numPr` name its definitions (D-WL145).
      val numbering = DocxNumbering.read(
        trees.get(Role.Numbering).map(_._2),
        props,
        id => renamed.getOrElse(id, id),
        losses
      )
      // The template's definitions beside the file's, so that the toolbar's lists have theirs
      // (D-WL147).
      val fileKeys    = numbering.definitions.map(_.definition).toSet
      val definitions = numbering.definitions ++
        DefaultTemplate.definitions.filterNot(found => fileKeys(found.definition))
      val uses = new DocxNumbering.Uses(
        numbering.instances,
        definitions.map(found => found.definition -> found).toMap,
        losses
      )
      val styles = trees
        .get(Role.Styles)
        .map((_, tree) => DocxStyles.read(tree, props, losses, uses.style))
      val sheetNode  = styles.fold(StyleSheetNode.of(StyleFormat.empty, Vector.empty))(_.sheet)
      val styleNodes = styles.fold(Vector.empty[StyleNode])(_.styles)
      val sheet      = StyleSheet(sheetNode.defaults, styleNodes)
      val mainRelationships = rels.getOrElse(main, Vector.empty).filterNot(dropped)
      // The parts in the media store by the id of the relationship of the main part that names them,
      // for the pictures of drawings and of foreign objects (D-WL153, D-WL158).
      val stored = others.collect { case (part, contentType, DocxPartContent.Media(reference)) =>
        part -> (contentType, reference)
      }.toMap
      val media = mediaOf(mainRelationships, stored)
      // Sections, headers and footers are mapped where the schema has them (DX3); a profile
      // without the pages keeps them as DX1 did.
      val sectioned = schema.knows(SectionNode.typeId) &&
        schema.knows(FirstSectionNode.typeId) && schema.knows(HeaderFooterNode.typeId)
      // Fields where the schema has them (DX3): a style a field names by its name or its key.
      val fielded    = schema.knows(FieldNode.typeId) && schema.knows(TocNode.typeId)
      val styleNames = styles.fold(Map.empty[String, String])(read =>
        read.styles.map(style => style.name.toLowerCase -> style.styleId.value).toMap
      )
      val xmlOf = others.collect { case (part, _, DocxPartContent.Xml(text)) => part -> text }.toMap
      // Comments and changes where the schema has the review (DX4): the threads of the comments
      // part are known before the text, whose ranges name them.
      val reviewing = DocxReview.mapped(schema)
      def treeOf(relationshipKind: String, root: XName): Option[(PartName, XElem)] =
        for
          relationship <- mainRelationships.find(found =>
            kind(found) == relationshipKind && !found.external
          )
          part <- relationship.target.toOption
          text <- xmlOf.get(part)
          tree <- XmlTree.parse(text, limits).toOption
          if tree.name == root
        yield part -> tree
      val commentsPart =
        if reviewing then treeOf(DocxReview.CommentsRel, Wml.w("comments")) else None
      val extendedPart = commentsPart.flatMap(_ =>
        treeOf(DocxReview.CommentsExtendedRel, XName(Wml.W15, "commentsEx"))
      )
      val commentReader =
        commentsPart.map((_, tree) => new CommentReader(tree, extendedPart.map(_._2)))
      val reviewRead = Option.when(reviewing)(
        new ReviewRead(commentReader.fold(Map.empty[String, NodeId])(_.threadOf))
      )
      val anchored = scala.collection.mutable.HashSet.empty[NodeId]
      // Word has no comments in headers and footers: there the import leaves them out, and the
      // thread nothing else holds is lost.
      def reviewed(blocks: Vector[Block], comments: Boolean = true): Vector[Block] =
        reviewRead.fold(blocks)(review => new ReviewPass(review, anchored, comments).blocks(blocks))
      // A part's own context: its relationships, its pictures.
      def partContext(
          part: PartName,
          tree: XElem,
          noteStory: Boolean,
          commentStory: Boolean = false
      ): ReadContext =
        val own = rels.getOrElse(part, Vector.empty).filterNot(dropped)
        new ReadContext(
          props,
          tree.declared,
          own.map(found => found.id -> found.copy(kind = kind(found))).toMap,
          links,
          styles.fold(Map.empty[String, String])(_.renamed),
          losses,
          Some(uses),
          mediaOf(own, stored),
          pictures = schema.knows(ImageNode.typeId),
          fields = fielded,
          styleNames = styleNames,
          noteStory = noteStory,
          review = reviewRead,
          commentStory = commentStory
        )
      // The notes parts, where the schema has notes (DX3, D-WL188): their notes are read where the
      // body refers to them.
      val noteParts: Map[NoteKind, (PartName, XElem)] =
        if !schema.knows(NoteNode.typeId) then Map.empty
        else
          NoteKind.values.toVector.flatMap { noteKind =>
            for
              relationship <- mainRelationships.find(found =>
                kind(found) == DocxNotes.relationship(noteKind) && !found.external
              )
              part <- relationship.target.toOption
              text <- xmlOf.get(part)
              tree <- XmlTree.parse(text, limits).toOption
              if tree.name == Wml.w(DocxNotes.root(noteKind))
            yield noteKind -> (part, tree)
          }.toMap
      val noteReader = Option.when(noteParts.nonEmpty)(
        new NoteReader(noteParts.map { case (noteKind, (part, tree)) =>
          noteKind -> (tree, partContext(part, tree, noteStory = true))
        })
      )
      val context = new ReadContext(
        props,
        documentTree.declared,
        mainRelationships
          .map(relationship => relationship.id -> relationship.copy(kind = kind(relationship)))
          .toMap,
        links,
        styles.fold(Map.empty[String, String])(_.renamed),
        losses,
        Some(uses),
        media,
        pictures = schema.knows(ImageNode.typeId),
        sections = sectioned,
        fields = fielded,
        styleNames = styleNames,
        notes = noteReader,
        tocNames = Option.when(fielded)(scala.collection.mutable.HashMap.empty[String, Int]),
        review = reviewRead,
        textBoxes = sectioned && schema.knows(TextBoxNode.typeId)
      )
      val body            = documentTree.child(Wml.w("body"))
      val bodyChildren    = body.toVector.flatMap(_.elements)
      val (content, last) = bodyChildren.lastOption match
        case Some(sectPr) if sectPr.name == Wml.w("sectPr") =>
          (bodyChildren.dropRight(1), Vector(sectPr))
        case _ => (bodyChildren, Vector.empty)
      // The bookmarks only the tables of contents name are theirs, which the export makes anew.
      val read = reviewed(
        Fields.withoutBookmarks(
          new BodyReader(context).blocks(content, Vector.empty, top = true),
          context.tocNames.fold(Set.empty)(
            Fields.ownedByTocs(_, Vector(documentTree), xmlOf.values)
          ),
          context
        )
      )
      // The parts whose stories the sections hold, with their shells: the root element of each.
      val shells = scala.collection.mutable.LinkedHashMap.empty[PartName, XElem]
      // Each notes part keeps its separators and the notes nothing refers to.
      noteReader.foreach(reader =>
        reader.shells.foreach((noteKind, shell) => shells(noteParts(noteKind)._1) = shell)
      )
      // A header or footer part as the blocks of a story, read with the part's own relationships.
      def story(id: String): Option[Vector[Block]] =
        for
          relationship <- mainRelationships.find(found => found.id == id && !found.external)
          part         <- relationship.target.toOption
          text         <- xmlOf.get(part)
          tree         <- XmlTree.parse(text, limits).toOption
          if tree.name == Wml.w("hdr") || tree.name == Wml.w("ftr")
        yield
          shells(part) = tree.copy(children = Vector.empty)
          reviewed(
            new BodyReader(partContext(part, tree, noteStory = false))
              .blocks(Wml.clean(tree).elements, Vector.empty),
            comments = false
          )
      // The headers and footers a `w:sectPr` names, each role and variant once (D-WL161), and the
      // `w:sectPr` without a later reference to a role and variant that has its story: the export
      // writes one reference for each story.
      def stories(sectPr: XElem): (XElem, Vector[StoryBlocks]) =
        val read = sectPr.elements
          .filter(DocxSections.isReference)
          .flatMap(reference =>
            DocxSections.slotOf(reference).zip(reference.attr(Wml.r("id"))).map(_ -> reference)
          )
          .distinctBy(_._1._1)
          .flatMap { case ((slot, id), reference) =>
            story(id).map(blocks => (reference, StoryBlocks(slot._1, slot._2, blocks)))
          }
        val first    = read.map(_._1)
        val storied  = read.map(found => (found._2.role, found._2.variant)).toSet
        val repeated = sectPr.elements.filter(reference =>
          DocxSections.isReference(reference) && !first.exists(_ eq reference) &&
            DocxSections.slotOf(reference).exists(storied)
        )
        repeated.foreach(reference =>
          context.losses.add(DocxLossKind.DroppedContent, reference.name.toString + " repeated")
        )
        val kept =
          if repeated.isEmpty then sectPr
          else
            sectPr.copy(children = sectPr.children.filterNot {
              case element: XElem => repeated.exists(_ eq element)
              case _              => false
            })
        (kept, read.map(_._2))
      // Word ends a section with its properties, Ember begins one with them: each break takes the
      // properties of the section after it, the head's first section those of the first (5.2.3).
      val ends = if sectioned then read.collect { case Block.SectionEnd(sectPr) => sectPr }
      else Vector.empty
      val sectPrs = if sectioned then ends ++ last else Vector.empty
      // The stories after the body, section by section, as the export writes them.
      val (firstSectPr, firstStories) = sectPrs.headOption.map(stories).unzip match
        case (sectPr, found) => (sectPr, found.getOrElse(Vector.empty))
      val firstSetup =
        firstSectPr.fold(Vector.empty)(DocxSections.read(_, first = true, context.fragment))
      var next   = 1
      var before = PageSetup.default.over(FormatSet.from(firstSetup))
      // Line numbers stand beside the page setup (WL9); Word's section without `w:lnNumType` has
      // none, where Ember's would inherit the section before's (D-WL79).
      var linesBefore =
        firstSetup.flatMap(LineNumbering.project).headOption.getOrElse(LineNumbering.off)
      val blocks = read.map {
        case Block.SectionEnd(_) =>
          val (sectPr, own) = sectPrs.lift(next).map(stories).unzip match
            case (found, read) => (found, read.getOrElse(Vector.empty))
          next += 1
          // The last section of a body without its properties has Word's page: an empty element
          // stands for it, which the export writes (DX3).
          val element = sectPr.getOrElse(Field.element("sectPr"))
          val setup   = DocxSections.filled(
            DocxSections.read(element, first = false, context.fragment),
            before,
            element
          )
          before = before.over(FormatSet.from(setup))
          val lines = setup.flatMap(LineNumbering.project).headOption
          val gap   = Option.when(
            lines.isEmpty && linesBefore.on && element.child(Wml.w("lnNumType")).isEmpty
          )(LineNumbering.off)
          linesBefore = lines.orElse(gap).getOrElse(linesBefore)
          Block.Section(setup ++ gap, own)
        case other => other
      }
      val (top, nodes, firstIds) = Blocks.build(blocks, ids, sheet, firstStories)
      // The threads the text holds, each comment's text read with the comments part's own
      // relationships; a thread whose range nothing holds is lost (DX4).
      val threadIds = scala.collection.mutable.LinkedHashMap.empty[NodeId, NodeId]
      val commentNodes: Vector[EditorNode] = commentReader.zip(commentsPart) match
        case Some((reader, (part, tree))) =>
          shells(part) = tree.copy(children = Vector.empty)
          extendedPart.foreach((found, extended) =>
            shells(found) = extended.copy(children = Vector.empty)
          )
          val commentContext = partContext(part, tree, noteStory = false, commentStory = true)
          val threads        = reader.threads.flatMap { thread =>
            val standIn = reader.threadIds(thread.head)
            if !anchored(standIn) then
              losses.add(DocxLossKind.DroppedContent, "w:comment (no text holds it)")
              None
            else
              val threadId = ids.next()
              threadIds(standIn) = threadId
              val built = thread.flatMap(id => reader.element(id)).map { element =>
                // A comment holds no comment: the export writes none there.
                val read = reviewed(
                  new BodyReader(commentContext).blocks(Wml.clean(element).elements, Vector.empty),
                  comments = false
                )
                val content =
                  if read.nonEmpty then read
                  else Vector(Block.Paragraph(Vector.empty, None, Vector.empty, MarkSet.empty))
                val (children, inner, _) = Blocks.build(content, ids, sheet)
                val comment              = CommentNode(
                  ids.next(),
                  DocxReview.author(element, initials = true),
                  DocxReview.date(element),
                  children
                )
                comment +: inner
              }
              val comments = built.map(_.head)
              Some(
                CommentThreadNode(threadId, comments.map(_.id), reader.resolved(thread.head)) +:
                  built.flatten
              )
          }
          if threads.isEmpty then Vector.empty
          else CommentsNode(CommentsNode.fixedId, threads.map(_.head.id)) +: threads.flatten
        case None => Vector.empty
      val tracking = Option.when(
        reviewing && DocxReview.tracking(trees.get(Role.Settings).map(_._2))
      )(TrackChangesNode(TrackChangesNode.fixedId))
      val settled = Option.when(reviewing)(
        DocxReview.settled(nodes ++ commentNodes, threadIds.toMap)
      )
      // Restrict Editing, where the schema has it (WL10, D-WL246).
      val protection = Option
        .when(DocxReview.protecting(schema))(
          DocxReview.protection(trees.get(Role.Settings).map(_._2))
        )
        .flatten
      val reviewNodes =
        tracking.toVector ++ protection.toVector ++ settled.fold(commentNodes)(commentNodes.map)
      val firstSection = firstSectPr.map { sectPr =>
        val settings    = trees.get(Role.Settings).map(_._2)
        val oddEven     = DocxSections.oddEven(settings)
        val hyphenation = DocxSections.hyphenation(settings).filterNot(_ == Hyphenation.off)
        FirstSectionNode(
          FirstSectionNode.fixedId,
          FormatSet.from(firstSetup ++ Option.when(oddEven)(OddEvenPages(true)) ++ hyphenation),
          firstIds
        )
      }
      // What Ember maps of the main part leaves its shell: the root, w:background, and the last
      // section where the sections are not mapped.
      val residue = documentTree.copy(children = documentTree.children.map {
        case element: XElem if element.name == Wml.w("body") =>
          element.copy(children = if sectioned then Vector.empty else last)
        case other => other
      })
      def incoming(part: PartName): Vector[DocxIncoming] =
        packageRels
          .filter(_.target == Right(part))
          .map(found => DocxIncoming(None, found.id, kind(found)))
      def node(part: PartName, contentType: String, content: DocxPartContent, merged: Boolean) =
        // A part whose story a section holds keeps its root element, into which the export writes
        // the story (DX3).
        val shell = shells.get(part)
        PreservedPartNode(
          PreservedPartNode.nodeIdOf(part.value),
          part.value,
          contentType,
          shell.fold(content)(root => DocxPartContent.Xml(XmlWriter.write(root))),
          (if part == main then mainRelationships
           else rels.getOrElse(part, Vector.empty).filterNot(dropped))
            .map(relationship),
          incoming(part),
          merged || shell.isDefined
        )
      val writtenType = mainType match
        case Wml.MacroMainType => Wml.MainType
        case Wml.MacroTemplate => Wml.TemplateType
        case other             => other
      val mapped = Vector(
        Some(node(main, writtenType, DocxPartContent.Xml(XmlWriter.write(residue)), merged = true)),
        trees.get(Role.Styles).zip(styles).map { case ((part, _), read) =>
          node(
            part,
            Wml.StylesType,
            DocxPartContent.Xml(XmlWriter.write(read.residue)),
            merged = true
          )
        },
        trees.get(Role.Numbering).map { (part, tree) =>
          node(part, Wml.NumberingType, DocxPartContent.Xml(XmlWriter.write(tree)), merged = true)
        },
        trees.get(Role.Settings).map { (part, tree) =>
          val clean = tree.copy(children = tree.children.filterNot {
            case element: XElem => element.name == Wml.w("rsids")
            case _              => false
          })
          node(
            part,
            pkg.contentType(part).getOrElse(Wml.SettingsType),
            DocxPartContent.Xml(XmlWriter.write(clean)),
            merged = false
          )
        },
        trees.get(Role.Theme).map { (part, tree) =>
          node(part, Wml.ThemeType, DocxPartContent.Xml(XmlWriter.write(tree)), merged = false)
        },
        trees
          .get(Role.Core)
          .map((part, tree) =>
            node(part, Wml.CoreType, DocxPartContent.Xml(XmlWriter.write(tree)), merged = true)
          ),
        trees
          .get(Role.Extended)
          .map((part, tree) =>
            node(part, Wml.ExtendedType, DocxPartContent.Xml(XmlWriter.write(tree)), merged = true)
          )
      ).flatten
      // Word's durable ids of comments name paragraphs the export makes anew: Word makes them again.
      val regenerated =
        if commentsPart.isEmpty then Set.empty[PartName]
        else
          mainRelationships
            .filter(found => DocxReview.regenerated(kind(found)))
            .flatMap(_.target.toOption)
            .toSet
      val parts = mapped ++ others
        .filterNot((part, _, _) => regenerated(part))
        .map((part, contentType, content) => node(part, contentType, content, merged = false))
      val metadata =
        DocxMetadata.read(trees.get(Role.Core).map(_._2), trees.get(Role.Extended).map(_._2))
      val headId         = ids.next()
      val rootId         = ids.next()
      val numberingSheet = NumberingSheetNode.of(definitions)
      val head           = HeadNode(
        headId,
        Vector(sheetNode.id, numberingSheet.id) ++ metadata.map(_.id) ++ firstSection.map(_.id) ++
          reviewNodes.collect { case found: HeadPartNode => found.id } ++ parts.map(_.id)
      )
      val all = Vector(
        RootNode(rootId, top),
        head,
        sheetNode,
        numberingSheet
      ) ++ styleNodes ++ definitions ++ metadata ++ firstSection ++ reviewNodes ++ parts ++
        settled.fold(nodes)(nodes.map)
      // Numbered paragraphs that nest cleanly as lists (D-WL151), where the schema has lists.
      val listed =
        if schema.descriptorFor(ListNode.empty(rootId, ListKind.Ordered)).isEmpty then all
        else DocxLists.nest(schema, rootId, headId, all, ids)
      Document
        .build(schema, rootId, listed, Some(headId))
        .left
        .map(violations =>
          DocxError.NotAWordDocument(
            s"the mapped document is not valid: ${violations.headOption.fold("")(_.toString.take(200))}"
          )
        )

/** Core and extended properties to [[MetadataNode]] and back (appendix B, DX1 step 7). */
private[docx] object DocxMetadata:

  /** Each property: its part (`core` or `extended`), its element. */
  val elements: Vector[(String, Boolean, XName)] = Vector(
    ("title", true, XName(Wml.DC, "title")),
    ("subject", true, XName(Wml.DC, "subject")),
    ("creator", true, XName(Wml.DC, "creator")),
    ("keywords", true, XName(Wml.CP, "keywords")),
    ("description", true, XName(Wml.DC, "description")),
    ("category", true, XName(Wml.CP, "category")),
    ("status", true, XName(Wml.CP, "contentStatus")),
    ("company", false, XName(Wml.ExtendedNs, "Company")),
    ("manager", false, XName(Wml.ExtendedNs, "Manager"))
  )

  def read(core: Option[XElem], extended: Option[XElem]): Option[MetadataNode] =
    val values = elements
      .flatMap { (name, inCore, element) =>
        (if inCore then core else extended)
          .flatMap(_.child(element))
          .map(found => name -> found.text.trim)
      }
      .filter(_._2.nonEmpty)
      .toMap
    Option.when(values.nonEmpty)(MetadataNode.of(values))

  /** `tree` with the properties of its part set to `metadata`'s. */
  def write(tree: XElem, metadata: MetadataNode, core: Boolean): XElem =
    val values = metadata.values.toMap
    val mine   = elements.filter(_._2 == core)
    val kept   = tree.children.filterNot {
      case element: XElem => mine.exists(_._3 == element.name)
      case _              => false
    }
    val set = mine.flatMap { (name, _, element) =>
      values.get(name).map(value => XElem(element, children = Vector(XText(value))))
    }
    tree.copy(children = kept ++ set)
