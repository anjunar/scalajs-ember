package ember.editor.control

import ember.editor.clipboard.ClipboardExtension
import ember.editor.code.CodeExtension
import ember.editor.core.*
import ember.editor.forms.{EditorField, FormFieldExtension}
import ember.editor.history.History
import ember.editor.image.{ImageExtension, MediaUrlPolicy as NativeMediaPolicy}
import ember.editor.link.LinkExtension
import ember.editor.list.ListExtension
import ember.editor.richtext.*
import ember.editor.standard.{MarkdownSupports, TableFormats}
import ember.editor.table.TableExtension

/** What the browser's control and the JavaFX one build their session from: the extensions, the
  * history, the form field with the persisted Markdown dialect, and the documents that dialect
  * reads.
  *
  * `extra` are a platform's own extensions (the browser's composition gate), resolved after the
  * standard ones.
  */
private[editor] final class ControlEditing(
    name: String,
    mediaUrlPolicy: MediaUrlPolicy,
    labels: EditorText,
    extra: Vector[Extension] = Vector.empty
) {
  val generator   = NodeIdGenerator.sequential("editor")
  val history     = new History()
  val mediaPolicy = NativeMediaPolicy(schemes = Set.empty)
  val rules       = MarkdownSupports.everything(media = mediaPolicy) ++ TableFormats.markdownRules
  val codec       = new UiMarkdownCodec(rules, generator, mediaUrlPolicy, labels)
  val field       = new EditorField(name, codec)
  val resolved    = ExtensionResolver
    .resolve(
      Vector(
        RichText(generator),
        ListExtension(generator),
        CodeExtension(generator),
        LinkExtension(generator),
        ImageExtension(generator, mediaPolicy),
        TableExtension(generator),
        new ClipboardExtension(generator),
        history,
        new FormFieldExtension(field)
      ) ++ extra
    )
    .fold(
      errors => throw new IllegalArgumentException(errors.map(_.render).mkString("; ")),
      identity
    )

  /** The document of `source`; empty Markdown is one empty paragraph, where the caret can stand.
    * Throws `IllegalArgumentException` with the codec's message when the source cannot be read.
    */
  def decode(source: String): Document = {
    val document = codec
      .decode(source, resolved.schema, NodeId("document"))
      .fold(error => throw new IllegalArgumentException(error.message), identity)
    if (hasBlocks(document)) document else editableEmpty(document.rootId)
  }

  private def hasBlocks(document: Document): Boolean =
    document.node(document.rootId).exists {
      case root: RootNode => root.children.nonEmpty
      case _              => true
    }

  // Empty Markdown decodes to a bare root, which has no caret position: typing into it does
  // nothing. The rich-text profile asks for one empty paragraph instead (RichText.emptyDocument),
  // kept under this editor's root id.
  private def editableEmpty(rootId: NodeId): Document = {
    val paragraphId = generator.next(_ == rootId)
    val textId      = generator.next(id => id == rootId || id == paragraphId)
    Document
      .build(
        resolved.schema,
        rootId,
        Vector(
          RootNode(rootId, Vector(paragraphId)),
          ParagraphNode(paragraphId, Vector(textId)),
          TextNode(textId, "")
        )
      )
      .fold(
        violations => throw new IllegalArgumentException(violations.map(_.render).mkString("; ")),
        identity
      )
  }

}
