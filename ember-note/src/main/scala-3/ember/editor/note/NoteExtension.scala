package ember.editor.note

import ember.editor.core.*
import ember.editor.format.{ParagraphStyle, StyleId, StyleSheet}
import ember.editor.html.*
import ember.editor.json.*
import ember.editor.richtext.{Flow, HeadingNode, ParagraphNode, RichText}

/** The commands of notes (docs/WORD-LEVEL-PLAN.md, 5.2.4). */
object NoteCommands:

  /** Puts a note of this kind at the caret, as Word's Insert Footnote and Insert Endnote do, and
    * the caret into its text. Only in the text of the body: in a note, a header or a section break
    * the command passes, and so it does where no caret stands in text.
    */
  val InsertNote: EditorCommand[NoteKind] = EditorCommand.of[NoteKind]("note.insert")

  /** Makes a footnote an endnote or the other way round. */
  val ConvertNote: EditorCommand[NodeId] = EditorCommand.of[NodeId]("note.convert")

  /** Puts the caret at the start of a note's text, or after its reference when it is in the note:
    * Word's Go to Footnote and Go to Reference.
    */
  val GoToNote: EditorCommand[NodeId] = EditorCommand.of[NodeId]("note.go-to")

/** Why a note command could not do what it was asked. */
final case class NoteError(message: String) extends EditorError

private[note] object NoteEditing:

  private def handled(result: Either[UpdateError, Unit]): CommandResult =
    result: Unit
    CommandResult.Handled

  /** The style a note's text has: Word's Footnote Text, or Endnote Text where the document has it,
    * else Footnote Text, else none.
    */
  def styleOf(document: DocumentRead, kind: NoteKind): FormatSet =
    val sheet  = StyleSheet.of(document)
    val wanted = kind match
      case NoteKind.Footnote => Vector(StyleId("FootnoteText"))
      case NoteKind.Endnote  => Vector(StyleId("EndnoteText"), StyleId("FootnoteText"))
    wanted
      .find(sheet.style(_).isDefined)
      .fold(FormatSet.empty)(style => FormatSet.of(ParagraphStyle(style)))

  def insert(scope: TransformScope, generator: NodeIdGenerator, kind: NoteKind): CommandResult =
    val document = scope.document
    val place    = scope.selection match
      case Some(range: RangeSelection) =>
        range.focus match
          case Point.Text(run, offset, _) =>
            for
              parent <- document.parentOf(run)
              holder <- document.node(parent)
              if holder.isInstanceOf[ParagraphNode] || holder.isInstanceOf[HeadingNode] ||
                holder.isInstanceOf[InlineElementNode]
              if Flow.storyOf(document, run) == document.rootId
              index <- document.indexOfChild(run)
              text  <- document.node(run).collect { case text: TextNode => text }
            yield (text, math.min(offset, text.text.length), parent, index)
          case _ => None
      case _ => None
    // A caret between two inline children of a block of the body, as one stands after a field or
    // after a note's reference.
    val among = scope.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        range.focus match
          case Point.Children(parent, index, _)
              if document
                .node(parent)
                .exists(holder =>
                  holder.isInstanceOf[ParagraphNode] || holder.isInstanceOf[HeadingNode] ||
                    holder.isInstanceOf[InlineElementNode]
                ) && Flow.storyOf(document, parent) == document.rootId =>
            Some(parent -> math.min(math.max(index, 0), document.childrenOf(parent).length))
          case _ => None
      case _ => None
    def note(at: NodeId, index: Int, marks: MarkSet) =
      val ids = generator.nextBatch(3, scope.document.contains)
      scope
        .insert(
          at,
          index,
          NoteNode(ids(0), kind, Vector(ids(1)), marks),
          Vector(
            ParagraphNode(ids(1), Vector(ids(2)), styleOf(scope.document, kind)),
            TextNode(ids(2), "")
          )
        )
        .flatMap(_ => scope.select(RangeSelection.caret(Point.textBefore(ids(2), 0))))
    place match
      case None =>
        among match
          case None                  => CommandResult.Pass
          case Some((parent, index)) =>
            val children = document.childrenOf(parent)
            val marks    = (children.lift(index - 1).iterator ++ children.lift(index).iterator)
              .flatMap(document.node)
              .collectFirst { case text: TextNode => text.marks }
              .getOrElse(MarkSet.empty)
            handled(note(parent, index, marks))
      case Some((run, offset, parent, index)) =>
        val split =
          if offset > 0 && offset < run.text.length then
            scope.splitText(run.id, offset, generator.nextFor(scope.document))
          else Right(())
        handled(split.flatMap { _ =>
          note(parent, if offset == 0 && run.text.nonEmpty then index else index + 1, run.marks)
        })

  def convert(scope: TransformScope, note: NodeId): CommandResult =
    scope.document.node(note) match
      case Some(found: NoteNode) =>
        val kind = found.kind match
          case NoteKind.Footnote => NoteKind.Endnote
          case NoteKind.Endnote  => NoteKind.Footnote
        handled(scope.replace(note, found.copy(kind = kind)))
      case _ => CommandResult.Pass

  def goTo(scope: TransformScope, note: NodeId): CommandResult =
    val document = scope.document
    document.node(note) match
      case Some(_: NoteNode) =>
        val inside = scope.selection.exists {
          case range: RangeSelection => Flow.storyOfPoint(document, range.focus) == note
          case _                     => false
        }
        val target =
          if inside then
            for
              parent <- document.parentOf(note)
              index  <- document.indexOfChild(note)
            yield Point.childrenBefore(parent, index + 1)
          else Flow.firstCaret(document, note)
        target.fold(CommandResult.Pass)(point => handled(scope.select(RangeSelection.caret(point))))
      case _ => CommandResult.Pass

/** Notes as an extension: the node, the rule that keeps a block in every note, the [[NoteIndex]]
  * and the commands of [[NoteCommands]]. The page modules add it to the Word profile with its JSON
  * and HTML; the mail profile leaves it out (5.12).
  */
final class NoteExtension private (generator: NodeIdGenerator) extends Extension:

  val id: ExtensionId = NoteExtension.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.rich-text"), ExtensionId("ember.format"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(NoteNode),
      transforms = Vector(RichText.StoryNeedsBlock(NoteNode, generator)),
      fields = Vector(NoteIndex),
      commands = Vector(
        CommandRegistration(NoteCommands.InsertNote)((scope, kind) =>
          NoteEditing.insert(scope, generator, kind)
        ),
        CommandRegistration(NoteCommands.ConvertNote)((scope, note) =>
          NoteEditing.convert(scope, note)
        ),
        CommandRegistration(NoteCommands.GoToNote)((scope, note) => NoteEditing.goTo(scope, note))
      )
    )

object NoteExtension:

  val id: ExtensionId = ExtensionId("ember.note")

  def apply(generator: NodeIdGenerator): NoteExtension = new NoteExtension(generator)

/** The JSON of a note: its kind, `footnote` or `endnote`, and the marks of its reference. */
object NoteJsonCodecs:

  /** The name of a kind as JSON and HTML write it: `footnote`, `endnote`. */
  def wire(kind: NoteKind): String =
    val text = kind.toString
    text.take(1).toLowerCase + text.drop(1)

  val note: NodeJsonCodec[NoteNode] = new NodeJsonCodec[NoteNode]:
    val nodeType: NodeType[NoteNode] = NoteNode

    def encode(
        node: NoteNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      FormatJson
        .marks(node.marks, context)
        .map(marks => ("kind" -> JsonValue.Str(wire(node.kind))) +: marks)

    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, NoteNode] =
      for
        raw  <- payload.string("kind", context.path)
        kind <- NoteKind.values
          .find(wire(_) == raw)
          .toRight(
            DecodeError.InvalidValue(s"`$raw` is not a kind of note.", context.path.field("kind"))
          )
        marks <- FormatJson.readMarks(payload, context)
      yield NoteNode(id, kind, marks = marks)

  /** The note, to add to a profile's JSON. */
  val json: JsonSupport = JsonSupport.of(note)

/** The HTML of a note's reference: its number raised, `<sup>1</sup>`. The note's text is not
  * written with it (D-WL170): HTML has no notes, and the reference keeps the reader's place.
  */
object NoteHtml:

  /** The numbers the shapes show, shared with the views. */
  val labels: NoteLabels = NoteLabels.shared

  val note: HtmlSemantics[NoteNode] = new HtmlSemantics[NoteNode]:
    val nodeType: NodeType[NoteNode] = NoteNode

    def shapeOf(node: NoteNode, profile: RenderProfile): HtmlShape =
      HtmlShape.TextRun("span", "*", identity(node, profile), Vector("sup"))

    override def shapeIn(
        node: NoteNode,
        document: DocumentRead,
        profile: RenderProfile
    ): HtmlShape =
      HtmlShape.TextRun(
        "span",
        labels.labelOf(document, node.id),
        identity(node, profile),
        Vector("sup")
      )

    private def identity(node: NoteNode, profile: RenderProfile): Vector[HtmlAttribute] =
      profile match
        case RenderProfile.Content => Vector.empty
        case RenderProfile.Editor  =>
          Vector(
            HtmlAttribute.editor("node", node.id.value),
            HtmlAttribute.editor("note", NoteJsonCodecs.wire(node.kind))
          )

  /** The note, to add to a profile's HTML. */
  val html: HtmlSupport = HtmlSupport.of(note)
