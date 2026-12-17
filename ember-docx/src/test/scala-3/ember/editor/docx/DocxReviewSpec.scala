package ember.editor.docx

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.format.*
import ember.editor.json.DocumentJson
import ember.editor.review.*
import ember.editor.richtext.{HeadingNode, ParagraphNode, StandardMarks}
import ember.editor.table.TableRowNode
import org.scalatest.flatspec.AsyncFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future

/** Comments and tracked changes of DOCX (docs/WORD-LEVEL-PLAN.md, appendix B, DX4): where the
  * profile has the review, revisions are its marks and properties, the comments part its threads,
  * and the export writes them back as Word reads them.
  */
final class DocxReviewSpec extends AsyncFlatSpec with Matchers:

  implicit override def executionContext: scala.concurrent.ExecutionContext =
    TestPlatform.executionContext

  import DocxReviewSpec.*

  behavior of "a DOCX review"

  it should "read insertions, deletions, moves and changes of formatting as the review's marks" in {
    for imported <- read(reviewed())
    yield
      val document              = imported.document
      val texts                 = textsOf(document)
      def marksOf(text: String) = texts.find(_.text == text).get.marks
      val inserted              = ReviewMarks.inserted(marksOf("neu")).get
      inserted.change.author shouldBe Author("Ada Muster", "Ada Muster")
      inserted.change.at.map(_.iso) shouldBe Some("2026-03-01T10:00:00Z")
      inserted.move shouldBe None
      // Deleted text is text with its mark; `w:delText` is read as `w:t`.
      ReviewMarks.deleted(marksOf("weg")).map(_.change.author.name) shouldBe Some("Bob")
      // A change of formatting keeps what the run had: italic.
      val reformatted = ReviewMarks.reformatted(marksOf("fett")).get
      marksOf("fett").contains(StandardMarks.Strong.markId) shouldBe true
      reformatted.previous.contains(StandardMarks.Emphasis.markId) shouldBe true
      reformatted.previous.contains(StandardMarks.Strong.markId) shouldBe false
      // A move is a deletion and an insertion that share the name of its ranges.
      ReviewMarks.deleted(marksOf("verschoben")).flatMap(_.move) shouldBe Some("move1")
      ReviewMarks.inserted(marksOf("hierher")).flatMap(_.move) shouldBe Some("move1")
      // The changes are named in the order the import meets them.
      inserted.change.id shouldBe "r1"
      // No marker of a range and no reference stays in the text.
      document.nodes.collect { case foreign: ember.editor.document.ForeignInlineNode =>
        foreign
      }.toVector shouldBe empty
      TrackChangesNode.isOn(document) shouldBe true
  }

  it should "read the revisions of a paragraph's mark, of its properties and of a row" in {
    for imported <- read(reviewed())
    yield
      val document = imported.document
      val heading  = document.nodes.collect { case found: HeadingNode => found }.toVector.head
      ReviewProperties.paragraphInserted(heading.format).map(_.change.author.name) shouldBe
        Some("Ada Muster")
      // It was a centred paragraph before it became a heading.
      val changed = ReviewProperties.formatChanged(heading.format).get
      changed.kind shouldBe Some(TextBlockKind.Paragraph)
      changed.previous.get(Alignment) shouldBe Some(Alignment(Align.Center))
      val rows = document
        .subtreeOf(document.rootId)
        .toVector
        .flatMap(document.node)
        .collect { case row: TableRowNode => row }
      rows.map(row => ReviewProperties.rowInserted(row.format).isDefined) shouldBe
        Vector(false, true)
  }

  it should "read a moved paragraph mark as a deleted one, and report the move (D-WL214)" in {
    val moved = reviewed((part, text) =>
      if part != "word/document.xml" then text
      else
        text.replace(
          "<w:p><w:moveFromRangeStart",
          s"""<w:p><w:pPr><w:rPr><w:moveFrom ${change(24)}/></w:rPr></w:pPr><w:moveFromRangeStart"""
        )
    )
    for imported <- read(moved)
    yield
      val document  = imported.document
      val paragraph = document.nodes
        .collect { case found: ParagraphNode => found }
        .toVector
        .find(_.children.flatMap(document.node).exists {
          case text: TextNode => text.text == "verschoben"
          case _              => false
        })
        .get
      ReviewProperties.paragraphDeleted(paragraph.format).map(_.change.author.name) shouldBe
        Some("Ada Muster")
      imported.losses.map(_.what) should contain("moveFrom of a paragraph mark")
  }

  it should "read the comments as threads: replies, resolved, and one without a range" in {
    for imported <- read(reviewed())
    yield
      val document = imported.document
      val threads  = CommentsNode.threads(document)
      threads.map(_.resolved) shouldBe Vector(true, false)
      val first = commentsOf(document, threads.head)
      first.map(_.author) shouldBe Vector(
        Author("Ada Muster", "Ada Muster", "AM"),
        Author("Bob", "Bob", "B")
      )
      first.map(comment => storyText(document, comment)) shouldBe
        Vector("Bitte prüfen", "Erledigt")
      // The range holds the word; the reply's range is the thread's.
      textsOf(document)
        .filter(text => ReviewMarks.comments(text.marks).contains(threads.head.id))
        .map(_.text) shouldBe Vector("Satz")
      // A comment with a reference and no range takes the character before it, at the end of its
      // paragraph (D-WL197).
      textsOf(document)
        .filter(text => ReviewMarks.comments(text.marks).contains(threads(1).id))
        .map(_.text) shouldBe Vector("t")
      textsOf(document).map(_.text).filter(_.startsWith("Punk")) shouldBe Vector("Punk")
      // A comment the text does not hold is lost, and says so.
      imported.losses.map(_.what) should contain("w:comment (no text holds it)")
  }

  it should "write the review back as Word reads it" in {
    for
      first    <- read(reviewed())
      bytes    <- write(first.document)
      names    <- DocxRoundTripSpec.names(bytes)
      main     <- DocxRoundTripSpec.part(bytes, "/word/document.xml")
      comments <- DocxRoundTripSpec.part(bytes, "/word/comments.xml")
      extended <- DocxRoundTripSpec.part(bytes, "/word/commentsExtended.xml")
      settings <- DocxRoundTripSpec.part(bytes, "/word/settings.xml")
    yield
      main should include regex """<w:ins w:id="\d+" w:author="Ada Muster" w:date="2026-03-01T10:00:00Z"><w:r><w:t>neu</w:t></w:r></w:ins>"""
      main should include regex """<w:del w:id="\d+" w:author="Bob"[^>]*><w:r><w:delText>weg</w:delText></w:r></w:del>"""
      main should include regex """<w:rPr><w:b/><w:rPrChange w:id="\d+" w:author="Ada Muster"[^>]*><w:rPr><w:i/></w:rPr></w:rPrChange></w:rPr>"""
      main should include regex """<w:rPr><w:ins w:id="\d+" w:author="Ada Muster"[^>]*/></w:rPr><w:pPrChange w:id="\d+"[^>]*><w:pPr><w:jc w:val="center"/></w:pPr></w:pPrChange>"""
      main should include regex """<w:moveFromRangeStart w:id="\d+"[^>]* w:name="move1"/><w:moveFrom w:id="\d+"[^>]*><w:r><w:t>verschoben</w:t></w:r></w:moveFrom><w:moveFromRangeEnd w:id="\d+"/>"""
      main should include regex """<w:moveTo w:id="\d+"[^>]*><w:r><w:t>hierher</w:t></w:r></w:moveTo>"""
      main should include regex """<w:trPr><w:ins w:id="\d+"[^>]*/></w:trPr>"""
      main should include regex """<w:commentRangeStart w:id="(\d+)"/><w:commentRangeStart w:id="(\d+)"/><w:r><w:t>Satz</w:t></w:r><w:commentRangeEnd w:id="\d+"/><w:commentRangeEnd w:id="\d+"/><w:r><w:rPr><w:rStyle w:val="Kommentarzeichen"/></w:rPr><w:commentReference w:id="\d+"/></w:r>"""
      // Every number of a revision or a comment is taken once.
      val numbers =
        """<w:(ins|del|moveFrom|moveTo|rPrChange|pPrChange|moveFromRangeStart|moveToRangeStart) w:id="(\d+)"""".r
          .findAllMatchIn(main)
          .map(_.group(2))
          .toVector
      numbers.distinct.length shouldBe numbers.length
      comments should include("<w:annotationRef/>")
      comments should include("Bitte prüfen")
      comments should include("""w:initials="AM"""")
      comments should include("w14:paraId=")
      extended should include("w15:paraIdParent=")
      extended should include("""w15:done="1"""")
      settings should include("<w:trackRevisions/>")
      // Word's durable ids of comments go: Word makes them again.
      names should not contain "/word/commentsIds.xml"
  }

  it should "give the same document after a round trip" in {
    for
      first  <- read(reviewed())
      second <- write(first.document).flatMap(read)
      third  <- write(second.document).flatMap(read)
    yield
      withoutParts(second.document) shouldBe
        withoutParts(first.document)
      comparable(third.document) shouldBe
        comparable(second.document)
  }

  it should "write the tracking switch as the document says" in {
    for
      first <- read(reviewed())
      off = without(first.document, TrackChangesNode.fixedId)
      bytes    <- write(off)
      settings <- DocxRoundTripSpec.part(bytes, "/word/settings.xml")
      again    <- read(bytes)
    yield
      settings should not include "trackRevisions"
      settings should include("defaultTabStop")
      TrackChangesNode.isOn(again.document) shouldBe false
  }

  it should "write a comment and a change made in Ember into a new comments part" in {
    for
      bytes    <- write(made)
      names    <- DocxRoundTripSpec.names(bytes)
      main     <- DocxRoundTripSpec.part(bytes, "/word/document.xml")
      comments <- DocxRoundTripSpec.part(bytes, "/word/comments.xml")
      again    <- read(bytes)
    yield
      names should contain allOf ("/word/comments.xml", "/word/commentsExtended.xml")
      main should include regex """<w:commentRangeStart w:id="\d+"/><w:r><w:t>Hallo</w:t></w:r><w:commentRangeEnd w:id="\d+"/><w:r><w:commentReference w:id="\d+"/></w:r>"""
      main should include regex """<w:ins w:id="\d+" w:author="Demo" w:date="2027-01-15T08:00:00Z"><w:r><w:t xml:space="preserve"> Welt</w:t></w:r></w:ins>"""
      comments should include regex """<w:comment w:id="\d+" w:author="Demo" w:date="2027-01-15T08:00:00Z" w:initials="DE">"""
      comments should include("Anmerkung")
      val threads = CommentsNode.threads(again.document)
      threads.length shouldBe 1
      commentsOf(again.document, threads.head).map(comment =>
        storyText(again.document, comment)
      ) shouldBe
        Vector("Anmerkung")
      textsOf(again.document)
        .find(_.text == " Welt")
        .flatMap(text => ReviewMarks.inserted(text.marks))
        .map(_.change.author.name) shouldBe Some("Demo")
  }

  it should "keep comments and changes as DX1 did where the profile has no review" in {
    for
      first <- DocxRoundTripSpec.read(reviewed())
      bytes <- DocxRoundTripSpec.write(first.document)
      main  <- DocxRoundTripSpec.part(bytes, "/word/document.xml")
      names <- DocxRoundTripSpec.names(bytes)
    yield
      main should include("<w:delText>weg</w:delText>")
      main should include("""<w:commentReference w:id="0"/>""")
      names should contain allOf ("/word/comments.xml", "/word/commentsIds.xml")
  }

object DocxReviewSpec:

  private val wordNs = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
  private val relNs  = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
  private val w14Ns  = "http://schemas.microsoft.com/office/word/2010/wordml"
  private val w15Ns  = "http://schemas.microsoft.com/office/word/2012/wordml"

  /** The Word level with the review. */
  val profile: DocumentProfile =
    new DocumentProfile(additions =
      Vector(DocxFormat.addition(), DocxRoundTripSpec.pages, Review.addition())
    )

  val schema: Schema =
    ExtensionResolver.resolve(profile.extensions(NodeIdGenerator.sequential("n"))) match
      case Right(value) => value.schema
      case Left(errors) => throw new IllegalStateException(errors.map(_.render).mkString("; "))

  def read(bytes: Array[Byte])(using scala.concurrent.ExecutionContext): Future[DocxImported] =
    DocxImport
      .read(bytes, schema, DocxMediaStore.inMemory(), NodeIdGenerator.sequential("n"))
      .map(_.fold(error => throw new AssertionError(error.kind), identity))

  def write(document: DocumentRead)(using scala.concurrent.ExecutionContext): Future[Array[Byte]] =
    DocxExport
      .write(document, DocxMediaStore.inMemory())
      .map(_.fold(error => throw new AssertionError(error.kind), _.bytes))

  /** The document as JSON without its preserved parts: the Ember model. */
  def withoutParts(document: Document): String =
    val nodes = document.nodes.toVector.filterNot(_.isInstanceOf[PreservedPartNode]).map {
      case head: HeadNode =>
        head.copy(children = head.children.filterNot(_.value.startsWith("ember.docx.part")))
      case other => other
    }
    json(nodes, document)

  /** The document as JSON, the parts the export merges into compared by their XML. */
  def comparable(document: Document): String =
    json(
      document.nodes.toVector.map {
        case part: PreservedPartNode =>
          part.content match
            case DocxPartContent.Xml(text) =>
              part.copy(content =
                DocxPartContent.Xml(XmlTree.parse(text).fold(_ => text, XmlWriter.write))
              )
            case _ => part
        case other => other
      },
      document
    )

  private def json(nodes: Vector[EditorNode], document: Document): String =
    val rebuilt = Document
      .build(schema, document.rootId, nodes, document.headId)
      .fold(e => throw new AssertionError(e.toString), identity)
    DocumentJson
      .encodeToString(rebuilt, profile.json)
      .fold(e => throw new AssertionError(e.toString), identity)

  def textsOf(document: DocumentRead): Vector[TextNode] =
    document
      .subtreeOf(document.rootId)
      .toVector
      .flatMap(document.node)
      .collect { case text: TextNode if text.text.nonEmpty => text }

  def commentsOf(document: DocumentRead, thread: CommentThreadNode): Vector[CommentNode] =
    thread.children.flatMap(document.node).collect { case comment: CommentNode => comment }

  def storyText(document: DocumentRead, node: EditorNode): String =
    document
      .subtreeOf(node.id)
      .flatMap(document.node)
      .collect { case text: TextNode => text.text }
      .mkString

  /** The document without the node `id`. */
  def without(document: Document, id: NodeId): Document =
    Document
      .build(
        schema,
        document.rootId,
        document.nodes.toVector.filterNot(_.id == id).map {
          case head: HeadNode => head.copy(children = head.children.filterNot(_ == id))
          case other          => other
        },
        document.headId
      )
      .fold(e => throw new AssertionError(e.toString), identity)

  private def change(id: Int, author: String = "Ada Muster") =
    s"""w:id="$id" w:author="$author" w:date="2026-03-01T10:00:00Z""""

  /** A document with every kind of revision and three comments: a thread of two, resolved, on a
    * word; a comment with a reference and no range, as LibreOffice writes one; and one the text
    * does not hold. `edit` is applied to the text of each part.
    */
  def reviewed(edit: (String, String) => String = (_, text) => text): Array[Byte] =
    val body =
      s"""<w:p><w:r><w:t xml:space="preserve">Alt </w:t></w:r><w:ins ${change(
          7
        )}><w:r><w:t>neu</w:t></w:r></w:ins>""" +
        s"""<w:del ${change(8, "Bob")}><w:r><w:delText>weg</w:delText></w:r></w:del>""" +
        s"""<w:r><w:rPr><w:b/><w:rPrChange ${change(
            9
          )}><w:rPr><w:i/></w:rPr></w:rPrChange></w:rPr><w:t>fett</w:t></w:r></w:p>""" +
        """<w:p><w:commentRangeStart w:id="0"/><w:commentRangeStart w:id="1"/><w:r><w:t>Satz</w:t></w:r><w:commentRangeEnd w:id="0"/><w:commentRangeEnd w:id="1"/>""" +
        """<w:r><w:rPr><w:rStyle w:val="Kommentarzeichen"/></w:rPr><w:commentReference w:id="0"/></w:r><w:r><w:rPr><w:rStyle w:val="Kommentarzeichen"/></w:rPr><w:commentReference w:id="1"/></w:r></w:p>""" +
        s"""<w:p><w:pPr><w:pStyle w:val="Heading1"/><w:rPr><w:ins ${change(
            10
          )}/></w:rPr><w:pPrChange ${change(
            11
          )}><w:pPr><w:jc w:val="center"/></w:pPr></w:pPrChange></w:pPr><w:r><w:t>Titel</w:t></w:r></w:p>""" +
        """<w:p><w:r><w:t>Punkt</w:t></w:r><w:r><w:commentReference w:id="2"/></w:r></w:p>""" +
        s"""<w:p><w:moveFromRangeStart ${change(20)} w:name="move1"/><w:moveFrom ${change(
            21
          )}><w:r><w:t>verschoben</w:t></w:r></w:moveFrom><w:moveFromRangeEnd w:id="20"/></w:p>""" +
        s"""<w:p><w:moveToRangeStart ${change(22)} w:name="move1"/><w:moveTo ${change(
            23
          )}><w:r><w:t>hierher</w:t></w:r></w:moveTo><w:moveToRangeEnd w:id="22"/></w:p>""" +
        """<w:tbl><w:tblGrid><w:gridCol w:w="2000"/></w:tblGrid>""" +
        """<w:tr><w:tc><w:p><w:r><w:t>eins</w:t></w:r></w:p></w:tc></w:tr>""" +
        s"""<w:tr><w:trPr><w:ins ${change(
            30
          )}/></w:trPr><w:tc><w:p><w:r><w:t>zwei</w:t></w:r></w:p></w:tc></w:tr></w:tbl>""" +
        """<w:p><w:r><w:t>Ende</w:t></w:r></w:p>"""
    def comment(id: Int, author: String, initials: String, paraId: String, text: String) =
      s"""<w:comment w:id="$id" w:author="$author" w:date="2026-03-02T09:30:00Z" w:initials="$initials">""" +
        s"""<w:p w14:paraId="$paraId"><w:r><w:rPr><w:rStyle w:val="Kommentarzeichen"/></w:rPr><w:annotationRef/></w:r><w:r><w:t>$text</w:t></w:r></w:p></w:comment>"""
    val comments =
      s"""<w:comments xmlns:w="$wordNs" xmlns:r="$relNs" xmlns:w14="$w14Ns">""" +
        comment(0, "Ada Muster", "AM", "0A000001", "Bitte prüfen") +
        comment(1, "Bob", "B", "0A000002", "Erledigt") +
        comment(2, "Bob", "B", "0A000003", "Ein Punkt") +
        comment(3, "Bob", "B", "0A000004", "Ohne Ort") +
        "</w:comments>"
    val extended =
      s"""<w15:commentsEx xmlns:w15="$w15Ns"><w15:commentEx w15:paraId="0A000001" w15:done="1"/>""" +
        """<w15:commentEx w15:paraId="0A000002" w15:paraIdParent="0A000001" w15:done="0"/>""" +
        """<w15:commentEx w15:paraId="0A000003" w15:done="0"/></w15:commentsEx>"""
    val ids =
      """<w16cid:commentsIds xmlns:w16cid="http://schemas.microsoft.com/office/word/2016/wordml/cid"><w16cid:commentId w16cid:paraId="0A000001" w16cid:durableId="1234"/></w16cid:commentsIds>"""
    val styles =
      s"""<w:styles xmlns:w="$wordNs">
         |<w:style w:type="paragraph" w:default="1" w:styleId="Standard"><w:name w:val="Normal"/></w:style>
         |<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Standard"/></w:style>
         |<w:style w:type="character" w:styleId="Kommentarzeichen"><w:name w:val="annotation reference"/></w:style>
         |</w:styles>""".stripMargin
    val settings =
      s"""<w:settings xmlns:w="$wordNs"><w:trackRevisions/><w:defaultTabStop w:val="708"/></w:settings>"""
    val main =
      s"""<w:document xmlns:w="$wordNs" xmlns:r="$relNs"><w:body>$body</w:body></w:document>"""
    val wml   = "application/vnd.openxmlformats-officedocument.wordprocessingml."
    val parts = Vector(
      ("word/comments.xml", comments, wml + "comments+xml", s"$relNs/comments", "rIdC1"),
      (
        "word/commentsExtended.xml",
        extended,
        wml + "commentsExtended+xml",
        "http://schemas.microsoft.com/office/2011/relationships/commentsExtended",
        "rIdC2"
      ),
      (
        "word/commentsIds.xml",
        ids,
        wml + "commentsIds+xml",
        "http://schemas.microsoft.com/office/2016/09/relationships/commentsIds",
        "rIdC3"
      ),
      ("word/styles.xml", styles, wml + "styles+xml", s"$relNs/styles", "rIdS"),
      ("word/settings.xml", settings, wml + "settings+xml", s"$relNs/settings", "rIdT")
    )
    val overrides = parts
      .map((name, _, kind, _, _) => s"""<Override PartName="/$name" ContentType="$kind"/>""")
      .mkString
    val rels = parts.map { (name, _, _, kind, id) =>
      s"""<Relationship Id="$id" Type="$kind" Target="${name.stripPrefix("word/")}"/>"""
    }.mkString
    Fixtures.zip(
      Seq(
        Fixtures.deflated(
          "[Content_Types].xml",
          s"""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
             |<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
             |<Default Extension="xml" ContentType="application/xml"/>
             |<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
             |$overrides</Types>""".stripMargin
        ),
        Fixtures.deflated("_rels/.rels", Fixtures.packageRelationships),
        Fixtures.deflated("word/document.xml", edit("word/document.xml", main)),
        Fixtures.deflated(
          "word/_rels/document.xml.rels",
          s"""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>"""
        )
      ) ++ parts.map((name, content, _, _, _) => Fixtures.deflated(name, edit(name, content)))
    )

  /** A document made in Ember: "Hallo Welt", " Welt" inserted by Demo, a comment on "Hallo". */
  def made: Document =
    val base = profile
      .emptyDocument(schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new AssertionError(e.toString), identity)
    val demo   = Author("demo", "Demo", "DE")
    val at     = Some(Timestamp(1_800_000_000_000L))
    val thread = NodeId("thread")
    val nodes  = Vector(
      ParagraphNode(NodeId("p"), Vector(NodeId("t1"), NodeId("t2"))),
      TextNode(NodeId("t1"), "Hallo", MarkSet.of(CommentRefs(Set(thread)))),
      TextNode(NodeId("t2"), " Welt", MarkSet.of(Inserted(Change("c1", demo, at)))),
      CommentsNode(CommentsNode.fixedId, Vector(thread)),
      CommentThreadNode(thread, Vector(NodeId("comment"))),
      CommentNode(NodeId("comment"), demo, at, Vector(NodeId("cp"))),
      ParagraphNode(NodeId("cp"), Vector(NodeId("ct"))),
      TextNode(NodeId("ct"), "Anmerkung")
    )
    val all = base.nodes.toVector.map {
      case root: RootNode if root.id == base.rootId =>
        root.copy(children = NodeId("p") +: root.children)
      case head: HeadNode => head.copy(children = head.children :+ CommentsNode.fixedId)
      case other          => other
    } ++ nodes
    Document
      .build(schema, base.rootId, all, base.headId)
      .fold(e => throw new AssertionError(e.toString), identity)
