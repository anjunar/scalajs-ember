package ember.editor.document

import ember.editor.code.CodeExtension
import ember.editor.core.*
import ember.editor.format.{DefaultTemplate, FormatExtension, FormatMarkResolver}
import ember.editor.html.*
import ember.editor.image.{ImageExtension, MediaUrlPolicy}
import ember.editor.json.JsonSupport
import ember.editor.link.{LinkExtension, LinkUrlPolicy}
import ember.editor.list.{ListExtension, ListNumberings, NumberingExtension, NumberingLabels}
import ember.editor.richtext.UnicodeTextBoundaries
import ember.editor.table.{TableExtension, TableFormatExtension, TablePlaces}

/** The Word profile, its headless half (docs/WORD-LEVEL-PLAN.md, section 7): the extensions a
  * session of it is built from, and its formats. The twin of the standard profile's bundles; the
  * views are in `ember-document` and `ember-fx-document`.
  *
  * One profile value is one set of policies and one [[FormatMarkResolver]], shared by the rich
  * text's style-aware toggle and the HTML shapes, so that both read one context per document.
  *
  * @param links
  *   which link targets the profile accepts, in editing, JSON and HTML alike
  * @param media
  *   which image sources it accepts
  * @param additions
  *   what other modules add, the pages among them ([[ProfileAddition]]); none is the mail profile's
  *   formatting without pages (5.12)
  */
final class DocumentProfile(
    val links: LinkUrlPolicy = LinkUrlPolicy.default,
    val media: MediaUrlPolicy = MediaUrlPolicy.default,
    val additions: Vector[ProfileAddition] = Vector.empty
):

  /** The resolver the profile's toggles and shapes share: it knows the lists a block is an item of
    * and where a block stands in a table.
    */
  val resolver: FormatMarkResolver = FormatMarkResolver(ListNumberings, TablePlaces)

  /** Where the views find the labels of numbered blocks: the [[NumberingIndex]] of the sessions an
    * editor makes it follow, or the labels computed from the document.
    */
  val labels: NumberingLabels = NumberingLabels()

  /** The extensions of a session: the rich text with styles, lists with their numbering, code,
    * links, images, tables and the foreign objects of imported files. History, the clipboard and
    * the input are the editor's to add.
    */
  def extensions(generator: NodeIdGenerator): Vector[Extension] =
    FormatExtension.richText(generator, UnicodeTextBoundaries, resolver) ++ Vector(
      ListExtension(generator),
      NumberingExtension(generator),
      CodeExtension(generator),
      LinkExtension(generator, links),
      ImageExtension(generator, media),
      TableExtension(generator),
      TableFormatExtension(),
      ForeignObjectExtension(),
      PictureExtension()
    ) ++ additions.flatMap(_.extensions(generator))

  /** A new document: one empty paragraph and the default template in the head. */
  def emptyDocument(
      schema: Schema,
      generator: NodeIdGenerator,
      styles: Vector[EditorNode] = DefaultTemplate.nodes
  ): Either[Vector[Violation], Document] =
    FormatExtension.emptyDocument(schema, generator, styles)

  /** The JSON of every node, mark and property of the profile. */
  val json: JsonSupport =
    additions.foldLeft(DocumentJsonSupport.everything(links, media) ++ ForeignObjects.json(media))(
      _ ++ _.json
    )

  /** The shapes of formatted text. */
  val semantics: DocumentSemantics = new DocumentSemantics(resolver, labels)

  /** The HTML of every node of the profile, formatted text first, pictures turned and cropped as
    * their format says (WL11).
    */
  val html: HtmlSupport =
    additions
      .foldLeft(semantics.everything ++ ForeignObjects.html)(_ ++ _.html)
      .refinedBy(Pictures.refinement)

  /** The import of HTML, Word's dialect and presentation included. */
  val htmlImport: HtmlImportSupport = DocumentHtmlImport.everything(links, media)

  /** The parser's policy for that import: the standard one, keeping Word's style classes. */
  val htmlPolicy: HtmlImportPolicy = DocumentHtmlImport.policy
