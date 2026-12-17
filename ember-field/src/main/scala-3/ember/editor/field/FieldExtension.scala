package ember.editor.field

import ember.editor.core.*
import ember.editor.format.{ParagraphStyle, StyleId, StyleSheet}
import ember.editor.html.*
import ember.editor.json.*
import ember.editor.richtext.{Flow, HeadingNode, ParagraphNode}

/** A caption to insert (D-WL169): `Figure 1` and a text, below or above the caret's block.
  *
  * @param label
  *   the label, which is also the name of the sequence that numbers it
  * @param text
  *   what follows the number, as typed: `": A cat"`
  */
final case class CaptionSpec(label: String = "Figure", text: String = "", above: Boolean = false)

/** The commands of fields (docs/WORD-LEVEL-PLAN.md, 5.6). */
object FieldCommands:

  /** Puts a field at the caret in the text of any story, the caret after it: a page number in a
    * footer, a date, a cross-reference. Passes where no caret stands in a block's text.
    */
  val InsertField: EditorCommand[FieldKind] = EditorCommand.of[FieldKind]("field.insert")

  /** Puts a table of contents before the caret's block, or after it where the caret is not at its
    * start.
    */
  val InsertTableOfContents: EditorCommand[TocSpec] =
    EditorCommand.of[TocSpec]("field.insert-table-of-contents")

  /** Puts a caption paragraph below (or above) the caret's block: the label, its number as a
    * sequence field, the text; the caret at its end.
    */
  val InsertCaption: EditorCommand[CaptionSpec] =
    EditorCommand.of[CaptionSpec]("field.insert-caption")

  /** Makes the document the main document of a mail merge with these recipients, or gives its merge
    * other ones (WL10, D-WL227). A previewed record that is no longer there is previewed no more.
    */
  val SetMergeData: EditorCommand[MergeData] = EditorCommand.of[MergeData]("field.set-merge-data")

  /** Shows a record in the merge fields, from 0, or their names again with `None` (Word's Preview
    * Results). Passes where the document has no mail merge or no such record.
    */
  val PreviewMerge: EditorCommand[Option[Int]] =
    EditorCommand.of[Option[Int]]("field.preview-merge")

  /** Ends the mail merge: the recipients go, the merge fields stay and show their names. */
  val EndMailMerge: EditorCommand[Unit] = EditorCommand.of[Unit]("field.end-mail-merge")

private[field] object FieldEditing:

  def setMergeData(scope: TransformScope, data: MergeData): CommandResult =
    val document = scope.document
    MailMergeNode.of(document) match
      case Some(merge) =>
        val preview = merge.preview.filter(_ < data.size)
        handled(scope.replace(merge.id, merge.copy(data = data, preview = preview)))
      case None =>
        document.headId match
          case None       => CommandResult.Pass
          case Some(head) =>
            handled(
              scope.insert(
                head,
                document.childrenOf(head).length,
                MailMergeNode(MailMergeNode.fixedId, data)
              )
            )

  def previewMerge(scope: TransformScope, record: Option[Int]): CommandResult =
    MailMergeNode.of(scope.document) match
      case Some(merge) if record.forall(index => index >= 0 && index < merge.data.size) =>
        if merge.preview == record then CommandResult.Handled
        else handled(scope.replace(merge.id, merge.copy(preview = record)))
      case _ => CommandResult.Pass

  def endMailMerge(scope: TransformScope): CommandResult =
    if MailMergeNode.of(scope.document).isEmpty then CommandResult.Pass
    else handled(scope.remove(MailMergeNode.fixedId))

  private def handled(result: Either[UpdateError, Unit]): CommandResult =
    result: Unit
    CommandResult.Handled

  private def caretText(scope: TransformScope): Option[(TextNode, Int, NodeId, Int)] =
    val document = scope.document
    scope.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        range.focus match
          case Point.Text(run, offset, _) =>
            for
              parent <- document.parentOf(run)
              holder <- document.node(parent)
              if holder.isInstanceOf[ParagraphNode] || holder.isInstanceOf[HeadingNode] ||
                holder.isInstanceOf[InlineElementNode]
              index <- document.indexOfChild(run)
              text  <- document.node(run).collect { case text: TextNode => text }
            yield (text, math.min(offset, text.text.length), parent, index)
          case _ => None
      case _ => None

  private def holdsInline(node: EditorNode): Boolean =
    node.isInstanceOf[ParagraphNode] || node.isInstanceOf[HeadingNode] ||
      node.isInstanceOf[InlineElementNode]

  /** A collapsed caret between two inline children of a block, as one stands after a field or a
    * note: their parent and the index.
    */
  private[field] def caretAmong(scope: TransformScope): Option[(NodeId, Int)] =
    val document = scope.document
    scope.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        range.focus match
          case Point.Children(parent, index, _) if document.node(parent).exists(holdsInline) =>
            Some(parent -> math.min(math.max(index, 0), document.childrenOf(parent).length))
          case _ => None
      case _ => None

  /** The marks of the run next to a place among inline children: the one before, else the one
    * after.
    */
  private[field] def marksAt(document: DocumentRead, parent: NodeId, index: Int): MarkSet =
    val children = document.childrenOf(parent)
    (children.lift(index - 1).iterator ++ children.lift(index).iterator)
      .flatMap(document.node)
      .collectFirst { case text: TextNode => text.marks }
      .getOrElse(MarkSet.empty)

  def insertField(
      scope: TransformScope,
      generator: NodeIdGenerator,
      kind: FieldKind
  ): CommandResult =
    caretText(scope) match
      case None =>
        caretAmong(scope) match
          case None               => CommandResult.Pass
          case Some((parent, at)) =>
            val field = generator.nextFor(scope.document)
            handled(
              scope
                .insert(parent, at, FieldNode(field, kind, marksAt(scope.document, parent, at)))
                .flatMap(_ =>
                  scope.select(RangeSelection.caret(Point.childrenBefore(parent, at + 1)))
                )
            )
      case Some((run, offset, parent, index)) =>
        val split =
          if offset > 0 && offset < run.text.length then
            scope.splitText(run.id, offset, generator.nextFor(scope.document))
          else Right(())
        handled(split.flatMap { _ =>
          val at    = if offset == 0 && run.text.nonEmpty then index else index + 1
          val field = generator.nextFor(scope.document)
          scope
            .insert(parent, at, FieldNode(field, kind, run.marks))
            .flatMap(_ => scope.select(RangeSelection.caret(Point.childrenBefore(parent, at + 1))))
        })

  /** The block of the caret that stands among blocks, with its parent and its index there. */
  private def caretBlock(scope: TransformScope): Option[(NodeId, NodeId, Int, Boolean)] =
    val document = scope.document
    // Where the caret is, and whether it stands before the first child of a block.
    val start: Option[(NodeId, NodeId => Boolean)] =
      caretText(scope)
        .map((run, offset, _, _) =>
          (
            run.id,
            (block: NodeId) => offset == 0 && document.childrenOf(block).headOption.contains(run.id)
          )
        )
        .orElse(
          caretAmong(scope)
            .map((parent, index) => (parent, (block: NodeId) => index == 0 && parent == block))
        )
    start.flatMap { (from, first) =>
      val block = (Iterator.single(from) ++ document.ancestorsOf(from).iterator)
        .find(id =>
          document
            .node(id)
            .exists(node => node.isInstanceOf[ParagraphNode] || node.isInstanceOf[HeadingNode])
        )
      for
        id     <- block
        parent <- document.parentOf(id)
        index  <- document.indexOfChild(id)
      yield
        val atStart = FieldValues.textOf(document, id).isEmpty || first(id)
        (id, parent, index, atStart)
    }

  def insertToc(scope: TransformScope, generator: NodeIdGenerator, spec: TocSpec): CommandResult =
    caretBlock(scope) match
      case None                              => CommandResult.Pass
      case Some((_, parent, index, atStart)) =>
        val toc = generator.nextFor(scope.document)
        handled(scope.insert(parent, if atStart then index else index + 1, TocNode(toc, spec)))

  def insertCaption(
      scope: TransformScope,
      generator: NodeIdGenerator,
      spec: CaptionSpec
  ): CommandResult =
    caretBlock(scope) match
      case None                        => CommandResult.Pass
      case Some((_, parent, index, _)) =>
        val document = scope.document
        val ids      = generator.nextBatch(4, document.contains)
        val style    =
          if StyleSheet.of(document).style(StyleId("Caption")).isDefined then
            FormatSet.of(ParagraphStyle(StyleId("Caption")))
          else FormatSet.empty
        val label = spec.label.trim
        val nodes = Vector(
          TextNode(ids(1), s"$label "),
          FieldNode(ids(2), FieldKind.Sequence(if label.isEmpty then "Figure" else label)),
          TextNode(ids(3), spec.text)
        )
        handled(
          scope
            .insert(
              parent,
              if spec.above then index else index + 1,
              ParagraphNode(ids(0), nodes.map(_.id), style),
              nodes
            )
            .flatMap(_ =>
              scope.select(RangeSelection.caret(Point.textBefore(ids(3), spec.text.length)))
            )
        )

/** Fields as an extension: the field and the table of contents, the [[SequenceIndex]] and the
  * commands of [[FieldCommands]]. The page modules add it to the Word profile with its JSON and
  * HTML; the mail profile leaves it out (5.12).
  */
final class FieldExtension private (generator: NodeIdGenerator) extends Extension:

  val id: ExtensionId = FieldExtension.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.rich-text"), ExtensionId("ember.format"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(FieldNode, TocNode, MailMergeNode),
      fields = Vector(SequenceIndex, MergePreview),
      commands = Vector(
        CommandRegistration(FieldCommands.SetMergeData)((scope, data) =>
          FieldEditing.setMergeData(scope, data)
        ),
        CommandRegistration(FieldCommands.PreviewMerge)((scope, record) =>
          FieldEditing.previewMerge(scope, record)
        ),
        CommandRegistration(FieldCommands.EndMailMerge)((scope, _) =>
          FieldEditing.endMailMerge(scope)
        ),
        CommandRegistration(FieldCommands.InsertField)((scope, kind) =>
          FieldEditing.insertField(scope, generator, kind)
        ),
        CommandRegistration(FieldCommands.InsertTableOfContents)((scope, spec) =>
          FieldEditing.insertToc(scope, generator, spec)
        ),
        CommandRegistration(FieldCommands.InsertCaption)((scope, spec) =>
          FieldEditing.insertCaption(scope, generator, spec)
        )
      )
    )

object FieldExtension:

  val id: ExtensionId = ExtensionId("ember.field")

  def apply(generator: NodeIdGenerator): FieldExtension = new FieldExtension(generator)

/** The JSON of fields and tables of contents. A field is its kind with what the kind needs, its
  * cached result where it has one and the marks of its result:
  * `{"kind":"dateTime","pattern":"dd.MM.yyyy"}`.
  */
object FieldJsonCodecs:

  private def wire(value: Any): String =
    val text = value.toString
    text.take(1).toLowerCase + text.drop(1)

  private def kindName(kind: FieldKind): String = kind match
    case FieldKind.DateTime(_)          => "dateTime"
    case FieldKind.DocumentProperty(_)  => "documentProperty"
    case FieldKind.StyleRef(_)          => "styleRef"
    case FieldKind.Sequence(_)          => "sequence"
    case FieldKind.CrossReference(_, _) => "crossReference"
    case FieldKind.MergeField(_)        => "mergeField"
    case FieldKind.Raw(_)               => "raw"
    case other                          => wire(other)

  private def parameters(kind: FieldKind): Vector[(String, JsonValue)] = kind match
    case FieldKind.DateTime(pattern)        => Vector("pattern" -> JsonValue.Str(pattern))
    case FieldKind.DocumentProperty(name)   => Vector("name" -> JsonValue.Str(name))
    case FieldKind.StyleRef(style)          => Vector("style" -> JsonValue.Str(style.value))
    case FieldKind.Sequence(name)           => Vector("name" -> JsonValue.Str(name))
    case FieldKind.CrossReference(to, show) =>
      Vector("target" -> JsonValue.Str(to.value), "show" -> JsonValue.Str(wire(show)))
    case FieldKind.MergeField(name) => Vector("name" -> JsonValue.Str(name))
    case FieldKind.Raw(instruction) => Vector("instruction" -> JsonValue.Str(instruction))
    case _                          => Vector.empty

  private def kindOf(payload: JsonValue.Obj, at: DiagnosticPath): Either[DecodeError, FieldKind] =
    def text(name: String) = payload.string(name, at)
    payload.string("kind", at).flatMap {
      case "pageNumber"       => Right(FieldKind.PageNumber)
      case "pageCount"        => Right(FieldKind.PageCount)
      case "sectionPages"     => Right(FieldKind.SectionPages)
      case "dateTime"         => text("pattern").map(FieldKind.DateTime(_))
      case "documentProperty" => text("name").map(FieldKind.DocumentProperty(_))
      case "styleRef"         => text("style").map(style => FieldKind.StyleRef(StyleId(style)))
      case "sequence"         => text("name").map(FieldKind.Sequence(_))
      case "crossReference"   =>
        for
          target <- text("target")
          raw    <- text("show")
          show   <- ReferenceShow.values
            .find(wire(_) == raw)
            .toRight(
              DecodeError.InvalidValue(s"`$raw` is not what a reference shows.", at.field("show"))
            )
        yield FieldKind.CrossReference(NodeId(target), show)
      case "mergeField" => text("name").map(FieldKind.MergeField(_))
      case "raw"        => text("instruction").map(FieldKind.Raw(_))
      case other        =>
        Left(DecodeError.InvalidValue(s"`$other` is not a kind of field.", at.field("kind")))
    }

  val field: NodeJsonCodec[FieldNode] = new NodeJsonCodec[FieldNode]:
    val nodeType: NodeType[FieldNode] = FieldNode

    def encode(
        node: FieldNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson.marks(node.marks, context).map { marks =>
        (("kind" -> JsonValue.Str(kindName(node.field))) +: parameters(node.field)) ++
          Option.when(node.cached.nonEmpty)("cached" -> JsonValue.Str(node.cached)) ++ marks
      }

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, FieldNode] =
      for
        kind   <- kindOf(payload, context.path)
        cached <- payload.optionalString("cached", context.path)
        marks  <- FormatJson.readMarks(payload, context)
      yield FieldNode(id, kind, marks, cached.getOrElse(""))

  val toc: NodeJsonCodec[TocNode] = new NodeJsonCodec[TocNode]:
    val nodeType: NodeType[TocNode] = TocNode

    def encode(
        node: TocNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(
        Vector(
          "levels"      -> JsonValue.num(node.spec.levels),
          "pageNumbers" -> JsonValue.Bool(node.spec.pageNumbers),
          "links"       -> JsonValue.Bool(node.spec.links)
        )
      )

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, TocNode] =
      def flag(name: String): Either[DecodeError, Boolean] = payload.get(name) match
        case None | Some(JsonValue.Null) => Right(true)
        case Some(JsonValue.Bool(on))    => Right(on)
        case Some(other)                 =>
          Left(
            DecodeError.TypeMismatch("boolean", JsonValue.kindOf(other), context.path.field(name))
          )
      for
        levels <- payload.int("levels", context.path)
        _      <- Either.cond(
          levels >= 1 && levels <= 9,
          (),
          DecodeError.InvalidValue(
            s"$levels is not an outline level.",
            context.path.field("levels")
          )
        )
        pages <- flag("pageNumbers")
        links <- flag("links")
      yield TocNode(id, TocSpec(levels, pages, links))

  /** The mail merge (D-WL227): its columns, its records as arrays of strings, the previewed record.
    */
  val mailMerge: NodeJsonCodec[MailMergeNode] = new NodeJsonCodec[MailMergeNode]:
    val nodeType: NodeType[MailMergeNode] = MailMergeNode

    private def strings(values: Vector[String]): JsonValue =
      JsonValue.Arr(values.map(JsonValue.Str(_)))

    def encode(
        node: MailMergeNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(
        Vector(
          "columns" -> strings(node.data.columns),
          "records" -> JsonValue.Arr(node.data.records.map(strings))
        ) ++ node.preview.map(record => "preview" -> JsonValue.num(record))
      )

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, MailMergeNode] =
      val at = context.path
      def texts(value: JsonValue, path: DiagnosticPath): Either[DecodeError, Vector[String]] =
        value match
          case JsonValue.Arr(items) =>
            items.zipWithIndex.foldLeft[Either[DecodeError, Vector[String]]](Right(Vector.empty)) {
              case (done, (JsonValue.Str(text), _)) => done.map(_ :+ text)
              case (done, (other, index))           =>
                done.flatMap(_ =>
                  Left(
                    DecodeError.TypeMismatch("string", JsonValue.kindOf(other), path.index(index))
                  )
                )
            }
          case other => Left(DecodeError.TypeMismatch("array", JsonValue.kindOf(other), path))
      def array(name: String): Either[DecodeError, JsonValue] =
        payload.get(name).toRight(DecodeError.MissingField(name, at))
      for
        columns <- array("columns").flatMap(texts(_, at.field("columns")))
        rows    <- array("records").flatMap {
          case JsonValue.Arr(items) =>
            items.zipWithIndex.foldLeft[Either[DecodeError, Vector[Vector[String]]]](
              Right(Vector.empty)
            ) { case (done, (item, index)) =>
              done.flatMap(found => texts(item, at.field("records").index(index)).map(found :+ _))
            }
          case other =>
            Left(DecodeError.TypeMismatch("array", JsonValue.kindOf(other), at.field("records")))
        }
        preview <- payload.get("preview") match
          case None | Some(JsonValue.Null) => Right(None)
          case Some(_)                     => payload.int("preview", at).map(Some(_))
      yield MailMergeNode(id, MergeData(columns, rows), preview)

  /** The field, the table of contents and the mail merge, to add to a profile's JSON. */
  val json: JsonSupport = JsonSupport.of(field, toc, mailMerge)

/** The HTML of fields: what a field shows, in a span; a table of contents as a `nav` without
  * entries, as the HTML export has no pages (the views draw the entries).
  */
object FieldHtml:

  /** The shapes with what a field knows in this context: a clock for dates, merge values. */
  def withContext(context: FieldContext): HtmlSupport =
    HtmlSupport.of(fieldOf(context), toc)

  private def fieldOf(context: FieldContext): HtmlSemantics[FieldNode] =
    new HtmlSemantics[FieldNode]:
      val nodeType: NodeType[FieldNode] = FieldNode

      def shapeOf(node: FieldNode, profile: RenderProfile): HtmlShape =
        HtmlShape.TextRun(
          "span",
          if node.cached.nonEmpty then node.cached else FieldValues.unknown,
          identity(node, profile)
        )

      override def shapeIn(
          node: FieldNode,
          document: DocumentRead,
          profile: RenderProfile
      ): HtmlShape =
        HtmlShape.TextRun(
          "span",
          FieldValues.valueOf(document, node, context),
          identity(node, profile)
        )

  private def identity(node: FieldNode, profile: RenderProfile): Vector[HtmlAttribute] =
    profile match
      case RenderProfile.Content => Vector.empty
      case RenderProfile.Editor  => Vector(HtmlAttribute.editor("node", node.id.value))

  val toc: HtmlSemantics[TocNode] = new HtmlSemantics[TocNode]:
    val nodeType: NodeType[TocNode] = TocNode

    def shapeOf(node: TocNode, profile: RenderProfile): HtmlShape =
      HtmlShape.Element(
        "nav",
        profile match
          case RenderProfile.Content => Vector.empty
          case RenderProfile.Editor  =>
            Vector(
              HtmlAttribute.editor("node", node.id.value),
              HtmlAttribute.editor("toc", node.spec.levels.toString)
            )
      )

  /** The shapes without a clock: a date shows its cached result. */
  val html: HtmlSupport = withContext(FieldContext.flow)
