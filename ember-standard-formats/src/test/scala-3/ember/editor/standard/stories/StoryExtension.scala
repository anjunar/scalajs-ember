package ember.editor.standard.stories

import ember.editor.core.*
import ember.editor.json.*
import ember.editor.richtext.*

/** A test extension: the head and the test node types of [[StoryNodes]] on top of the rich-text
  * profile, the rule that keeps a block in every story, and a command that puts a note at the
  * caret.
  *
  * It is what the Word profile's own extensions will contribute, cut down to what the tests ask:
  * does a head fit, and do stories work through [[Flow]].
  */
final class StoryExtension(generator: NodeIdGenerator) extends Extension:

  val id: ExtensionId = StoryExtension.id

  override val dependsOn: Vector[ExtensionId] = Vector(ExtensionId("ember.rich-text"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(HeadNode, SheetNode, EntryNode, NoteNode, HeaderNode),
      transforms = Vector(
        RichText.StoryNeedsBlock(NoteNode, generator),
        RichText.StoryNeedsBlock(HeaderNode, generator)
      ),
      commands = Vector(
        CommandRegistration(StoryExtension.InsertNote)((scope, _) =>
          StoryExtension.insertNote(scope, generator)
        )
      )
    )

object StoryExtension:

  val id: ExtensionId = ExtensionId("ember.test.stories")

  /** Puts an empty note at the caret and the caret into it, as Word does with a footnote. */
  val InsertNote: EditorCommand[Unit] = EditorCommand.unit("test.insert-note")

  def apply(generator: NodeIdGenerator): StoryExtension = new StoryExtension(generator)

  /** A note goes where the caret stands in the text of a paragraph or a heading of the body. In a
    * note or a header there is no note in a note, so the command passes; so it does on a range.
    */
  def insertNote(scope: TransformScope, generator: NodeIdGenerator): CommandResult =
    val document = scope.document
    val place    = scope.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        range.focus match
          case Point.Text(run, offset, _) =>
            for
              parent <- document.parentOf(run)
              holder <- document.node(parent)
              if holder.isInstanceOf[ParagraphNode] || holder.isInstanceOf[HeadingNode]
              if Flow.storyOf(document, run) == document.rootId
              index <- document.indexOfChild(run)
              text  <- document.node(run).collect { case text: TextNode => text.text }
            yield (run, offset, parent, index, text.length)
          case _ => None
      case _ => None

    place match
      case None                                       => CommandResult.Pass
      case Some((run, offset, parent, index, length)) =>
        val split =
          if offset > 0 && offset < length then
            scope.splitText(run, offset, generator.nextFor(scope.document))
          else Right(())
        split.foreach { _ =>
          val ids = generator.nextBatch(3, scope.document.contains)
          scope.insert(
            parent,
            if offset == 0 then index else index + 1,
            NoteNode(ids(0), Vector(ids(1))),
            Vector(ParagraphNode(ids(1), Vector(ids(2))), TextNode(ids(2), ""))
          )
          scope.select(RangeSelection.caret(Point.textBefore(ids(2), 0)))
        }
        CommandResult.Handled

  // -----------------------------------------------------------------------------------------
  // JSON
  // -----------------------------------------------------------------------------------------

  private def plain[N <: ElementNode](descriptor: ElementNodeType[N], empty: NodeId => N) =
    new NodeJsonCodec[N]:
      val nodeType: NodeType[N] = descriptor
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

  private val entry: NodeJsonCodec[EntryNode] = new NodeJsonCodec[EntryNode]:
    val nodeType: NodeType[EntryNode] = EntryNode
    def encode(
        node: EntryNode,
        context: EncodeContext
    ): Either[EncodeError, Vector[(String, JsonValue)]] =
      Right(Vector("name" -> JsonValue.Str(node.name), "value" -> JsonValue.Str(node.value)))
    def decode(
        id: NodeId,
        payload: JsonValue.Obj,
        context: DecodeContext
    ): Either[DecodeError, EntryNode] =
      for
        name  <- payload.string("name", context.path)
        value <- payload.string("value", context.path)
      yield EntryNode(id, name, value)

  /** The codecs of the head and of the test node types. */
  val json: JsonSupport = JsonSupport.of(
    CoreJsonSupport.head,
    plain(SheetNode, SheetNode(_, Vector.empty)),
    entry,
    plain(NoteNode, NoteNode(_, Vector.empty)),
    plain(HeaderNode, HeaderNode(_, Vector.empty))
  )
