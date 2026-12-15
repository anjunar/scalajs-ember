package ember.editor.clipboard

import ember.editor.core.*
import ember.editor.html.*
import ember.editor.json.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** A copy carries the head nodes its content names; a paste merges them by id (C-WL12). */
final class FragmentHeadSpec extends AnyFlatSpec with Matchers:
  import FragmentHeadSpec.*

  private def id(value: String): NodeId = NodeId(value)

  private def paragraph(name: String, text: String, format: FormatSet): Vector[EditorNode] =
    Vector(ParagraphNode(id(name), Vector(id(s"$name-t")), format), TextNode(id(s"$name-t"), text))

  /** A title in style `h1`, which is based on `base`, and a plain paragraph. */
  private val source: Vector[EditorNode] =
    Vector[EditorNode](
      RootNode(id("root"), Vector(id("p1"), id("p2"))),
      HeadNode(id("head"), Vector(id("styles"), id("fixed"))),
      SheetPart(id("styles"), Vector(id("base"), id("h1"), id("body"))),
      StyleEntry(id("base"), "Base", None),
      StyleEntry(id("h1"), "Heading", Some(id("base"))),
      StyleEntry(id("body"), "Body", None),
      FixedPart(id("fixed"), Vector(id("f1"), id("f2"))),
      StyleEntry(id("f1"), "Fixed one", None),
      StyleEntry(id("f2"), "Fixed two", None)
    ) ++ paragraph("p1", "Titel", FormatSet.of(Styled(id("h1")))) ++
      paragraph("p2", "Text", FormatSet.empty)

  private final class Desk(nodes: Vector[EditorNode], head: Option[NodeId]):
    val generator: NodeIdGenerator   = NodeIdGenerator.sequential("g")
    val resolved: ResolvedExtensions = ExtensionResolver
      .resolve(Vector(RichText(generator), new ClipboardExtension(generator), Sheets))
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val session: EditorSession = EditorSession
      .create(
        Document
          .build(resolved.schema, id("root"), nodes, head)
          .fold(errors => fail(errors.map(_.render).mkString("; ")), identity),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val codec = new ClipboardCodec(
      "test/1",
      resolved.schema,
      json,
      HtmlSupport.empty,
      HtmlImportSupport.of(profile)
    )
    val service = new ClipboardService(session, codec)

    def document: Document = session.document

    def select(from: (String, Int), to: (String, Int)): Unit =
      session.update(
        _.select(
          RangeSelection(Point.textBefore(id(from._1), from._2), Point.textBefore(id(to._1), to._2))
        ): Unit
      ) match
        case Right(_)    => ()
        case Left(error) => fail(error.render)

    def copy(from: (String, Int), to: (String, Int)): ClipboardData =
      select(from, to)
      service.copy().fold(error => fail(error.message), identity)

    /** Copies whole blocks: a node selection, so that they arrive as blocks with their format. */
    def copyBlocks(names: String*): ClipboardData =
      session.update(_.select(NodeSelection(names.map(NodeId(_)).toSet)): Unit) match
        case Right(_)    => ()
        case Left(error) => fail(error.render)
      service.copy().fold(error => fail(error.message), identity)

    def fragment(from: (String, Int), to: (String, Int)): DocumentFragment =
      select(from, to)
      DocumentFragment.extract(document, session.selection.get).fold(e => fail(e.message), identity)

    def pasteAtEnd(data: ClipboardData): Unit =
      val last = document.inDocumentOrder.collect { case text: TextNode => text }.toVector.last
      select((last.id.value, last.text.length), (last.id.value, last.text.length))
      service.paste(data).fold(error => fail(error.message), _ => ())

    def headIds: Vector[String] = document.inHeadOrder.map(_.id.value).toVector

  "A copy" should "carry the head nodes its content names, and what those name in turn" in {
    val fragment = Desk(source, Some(id("head"))).fragment(("p1-t", 0), ("p1-t", 5))
    fragment.head shouldBe Vector(id("styles"))
    fragment.document.inHeadOrder.map(_.id.value).toVector shouldBe
      Vector("head", "styles", "base", "h1")
  }

  it should "carry no head when its content names nothing" in {
    val fragment = Desk(source, Some(id("head"))).fragment(("p2-t", 0), ("p2-t", 4))
    fragment.document.headId shouldBe None
    fragment.head shouldBe empty
  }

  it should "carry a part whole when the part refuses to be narrowed" in {
    val nodes = source.map {
      case p: ParagraphNode if p.id == id("p2") => p.withFormat(FormatSet.of(Styled(id("f1"))))
      case other                                => other
    }
    val fragment = Desk(nodes, Some(id("head"))).fragment(("p2-t", 0), ("p2-t", 4))
    fragment.head shouldBe Vector(id("fixed"))
    fragment.document.inHeadOrder.map(_.id.value).toVector shouldBe
      Vector("head", "fixed", "f1", "f2")
  }

  "The internal format" should "write the head when the fragment has one, and only then" in {
    val desk   = Desk(source, Some(id("head")))
    val titled = desk.copy(("p1-t", 0), ("p1-t", 5)).formats(ClipboardMime.Internal)
    val plain  = desk.copy(("p2-t", 0), ("p2-t", 4)).formats(ClipboardMime.Internal)
    titled should include(""""head":"head"""")
    titled should include(""""formatVersion":2""")
    plain should not include "\"head\""
    plain should include(""""formatVersion":1""")
  }

  it should "bring the head back as it was written" in {
    val desk    = Desk(source, Some(id("head")))
    val data    = desk.copy(("p1-t", 0), ("p1-t", 5))
    val decoded = desk.codec.decode(data).fold(error => fail(error.message), identity)
    decoded.mime shouldBe ClipboardMime.Internal
    decoded.fragment.document shouldBe desk.fragment(("p1-t", 0), ("p1-t", 5)).document
  }

  "A paste" should "add what the receiving head lacks and keep what it has" in {
    val receiving = Vector[EditorNode](
      RootNode(id("root"), Vector(id("q"))),
      HeadNode(id("head"), Vector(id("styles"))),
      SheetPart(id("styles"), Vector(id("h1"))),
      StyleEntry(id("h1"), "Their heading", None)
    ) ++ paragraph("q", "Ziel", FormatSet.empty)
    val into = Desk(receiving, Some(id("head")))
    into.pasteAtEnd(Desk(source, Some(id("head"))).copyBlocks("p1"))

    into.headIds shouldBe Vector("head", "styles", "h1", "base")
    into.document.node(id("h1")) shouldBe Some(StyleEntry(id("h1"), "Their heading", None))
    into.document.inDocumentOrder.collect { case p: ParagraphNode => p.format }.toVector should
      contain(FormatSet.of(Styled(id("h1"))))
  }

  it should "add a whole part the receiving head lacks" in {
    val receiving = Vector[EditorNode](
      RootNode(id("root"), Vector(id("q"))),
      HeadNode(id("head"), Vector.empty)
    ) ++ paragraph("q", "Ziel", FormatSet.empty)
    val into = Desk(receiving, Some(id("head")))
    into.pasteAtEnd(Desk(source, Some(id("head"))).copy(("p1-t", 0), ("p1-t", 5)))
    into.headIds shouldBe Vector("head", "styles", "base", "h1")
  }

  it should "leave the head behind in a document without one" in {
    val receiving = Vector[EditorNode](RootNode(id("root"), Vector(id("q")))) ++
      paragraph("q", "Ziel", FormatSet.empty)
    val into = Desk(receiving, None)
    into.pasteAtEnd(Desk(source, Some(id("head"))).copy(("p1-t", 0), ("p1-t", 5)))
    into.document.headId shouldBe None
    into.document.nodes.map(_.id.value).toSet should not contain "base"
    into.codec.text(into.document) shouldBe "ZielTitel"
  }

  it should "leave behind a node whose id the receiving document gives to something else" in {
    val receiving = Vector[EditorNode](
      RootNode(id("root"), Vector(id("q"), id("base"))),
      HeadNode(id("head"), Vector.empty)
    ) ++ paragraph("q", "Ziel", FormatSet.empty) ++ paragraph("base", "Basis", FormatSet.empty)
    val into = Desk(receiving, Some(id("head")))
    into.pasteAtEnd(Desk(source, Some(id("head"))).copy(("p1-t", 0), ("p1-t", 5)))
    into.headIds shouldBe Vector("head", "styles", "h1")
    into.document.node(id("base")).map(_.isInstanceOf[ParagraphNode]) shouldBe Some(true)
  }

  it should "change nothing in the head when the copy came from the same document" in {
    val desk   = Desk(source, Some(id("head")))
    val before = desk.document.inHeadOrder.toVector
    desk.pasteAtEnd(desk.copy(("p1-t", 0), ("p1-t", 5)))
    desk.document.inHeadOrder.toVector shouldBe before
    desk.codec.text(desk.document) shouldBe "Titel\nTextTitel"
  }

object FragmentHeadSpec:

  /** A part that holds style entries; it can be narrowed to some of them. */
  final case class SheetPart(id: NodeId, children: Vector[NodeId])
      extends ElementNode
      with HeadPartNode

  object SheetPart extends ElementNodeType[SheetPart]:
    val typeId: NodeTypeId                           = NodeTypeId("ember.test.sheet-part/1")
    def project(node: EditorNode): Option[SheetPart] = node match
      case part: SheetPart => Some(part)
      case _               => None
    def rekey(node: SheetPart, id: NodeId): SheetPart                      = node.copy(id = id)
    def withChildren(node: SheetPart, children: Vector[NodeId]): SheetPart =
      node.copy(children = children)

  /** A part that holds its two entries or is not valid: it cannot be narrowed. */
  final case class FixedPart(id: NodeId, children: Vector[NodeId])
      extends ElementNode
      with HeadPartNode

  object FixedPart extends ElementNodeType[FixedPart]:
    val typeId: NodeTypeId                           = NodeTypeId("ember.test.fixed-part/1")
    def project(node: EditorNode): Option[FixedPart] = node match
      case part: FixedPart => Some(part)
      case _               => None
    def rekey(node: FixedPart, id: NodeId): FixedPart                      = node.copy(id = id)
    def withChildren(node: FixedPart, children: Vector[NodeId]): FixedPart =
      node.copy(children = children)
    override def validate(node: FixedPart, document: DocumentRead): Vector[Violation] =
      if node.children.size == 2 then Vector.empty
      else Vector(Violation.reject(node, "A fixed part holds two entries.", document))

  /** A style; it names the style it is based on. */
  final case class StyleEntry(id: NodeId, name: String, basedOn: Option[NodeId])
      extends EditorNode
      with HeadReference:
    def headNodes: Set[NodeId] = basedOn.toSet

  object StyleEntry extends NodeType[StyleEntry]:
    val typeId: NodeTypeId                            = NodeTypeId("ember.test.style-entry/1")
    def project(node: EditorNode): Option[StyleEntry] = node match
      case entry: StyleEntry => Some(entry)
      case _                 => None
    def rekey(node: StyleEntry, id: NodeId): StyleEntry = node.copy(id = id)

  /** A block's style, named by the id of its entry. */
  final case class Styled(style: NodeId) extends FormatProperty with HeadReference:
    def propertyId: PropertyId = StyledType.propertyId
    def headNodes: Set[NodeId] = Set(style)

  object StyledType extends PropertyType[Styled]:
    val propertyId: PropertyId                            = PropertyId("ember.test.styled/1")
    def project(property: FormatProperty): Option[Styled] = property match
      case styled: Styled => Some(styled)
      case _              => None

  object Sheets extends Extension:
    val id: ExtensionId                             = ExtensionId("ember.test.sheets")
    override val dependsOn: Vector[ExtensionId]     = Vector(ExtensionId("ember.rich-text"))
    override def contribute: ExtensionContributions = ExtensionContributions(
      nodeTypes = Vector(HeadNode, SheetPart, FixedPart, StyleEntry),
      properties = Vector(StyledType)
    )

  private def plain[N <: ElementNode](kind: ElementNodeType[N], empty: NodeId => N) =
    new NodeJsonCodec[N]:
      val nodeType: NodeType[N] = kind
      def encode(
          node: N,
          context: EncodeContext
      ): Either[EncodeError, Vector[(String, JsonValue)]] =
        Right(Vector.empty)
      def decode(
          id: NodeId,
          payload: JsonValue.Obj,
          context: DecodeContext
      ): Either[DecodeError, N] =
        Right(empty(id))

  private val entry: NodeJsonCodec[StyleEntry] = new NodeJsonCodec[StyleEntry]:
    val nodeType: NodeType[StyleEntry] = StyleEntry
    def encode(
        node: StyleEntry,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(
        Vector("name" -> JsonValue.Str(node.name)) ++
          node.basedOn.map(base => "basedOn" -> JsonValue.Str(base.value))
      )
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, StyleEntry] =
      for
        name    <- payload.string("name", context.path)
        basedOn <- payload.optionalString("basedOn", context.path)
      yield StyleEntry(id, name, basedOn.map(NodeId(_)))

  private val paragraphCodec: NodeJsonCodec[ParagraphNode] = new NodeJsonCodec[ParagraphNode]:
    val nodeType: NodeType[ParagraphNode]                 = ParagraphNode
    override def codecVersion: Int                        = 2
    override def writtenVersion(node: ParagraphNode): Int = if node.format.isEmpty then 1 else 2
    def encode(
        node: ParagraphNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] = FormatJson.format(node.format, context)
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, ParagraphNode] =
      FormatJson.readFormat(payload, context).map(ParagraphNode(id, Vector.empty, _))

  private val styled: PropertyJsonCodec[Styled] = new PropertyJsonCodec[Styled]:
    val propertyId: PropertyId                                = StyledType.propertyId
    def project(property: FormatProperty): Option[Styled]     = StyledType.project(property)
    def encode(property: Styled): Vector[(String, JsonValue)] =
      Vector("style" -> JsonValue.Str(property.style.value))
    def decode(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, Styled] =
      payload.string("style", at).map(style => Styled(NodeId(style)))

  val json: JsonSupport = JsonSupport
    .of(
      CoreJsonSupport.root,
      CoreJsonSupport.text,
      CoreJsonSupport.head,
      paragraphCodec,
      plain(SheetPart, SheetPart(_, Vector.empty)),
      plain(FixedPart, FixedPart(_, Vector.empty)),
      entry
    )
    .withProperties(PropertySupport.of(styled))

  val profile: HtmlImportProfile = new HtmlImportProfile:
    def paragraph(children: Vector[NodeId], scope: HtmlImportScope): EditorNode =
      ParagraphNode(scope.nextId(), children)
    def text(value: String, marks: MarkSet, scope: HtmlImportScope): EditorNode =
      TextNode(scope.nextId(), value, marks)
    def root(children: Vector[NodeId], id: NodeId): EditorNode = RootNode(id, children)
