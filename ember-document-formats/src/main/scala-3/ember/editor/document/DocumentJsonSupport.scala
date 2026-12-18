package ember.editor.document

import ember.editor.image.MediaUrlPolicy
import ember.editor.json.*
import ember.editor.link.LinkUrlPolicy
import ember.editor.standard.{StandardJsonSupport, TableFormats}

/** The JSON of the Word profile (docs/WORD-LEVEL-PLAN.md, 5.3): every node of the standard profile,
  * tables, the head with its style sheet and its numbering, and the marks and properties of
  * `ember-format`.
  *
  * A convenience over the codec objects, as `StandardJsonSupport` is: an application that leaves a
  * node type out composes its own from [[FormatJsonCodecs]], [[StyleJsonCodecs]] and the standard
  * codecs.
  */
object DocumentJsonSupport:

  /** The marks: the rich-text profile's five and `ember-format`'s. */
  val marks: MarkSupport = StandardJsonSupport.marks ++ FormatJsonCodecs.marks

  /** The block properties: `ember-format`'s, the cell spans of tables, the numbering of lists and
    * the turn and crop of pictures.
    */
  val properties: PropertySupport =
    FormatJsonCodecs.properties ++ TableFormats.properties ++ NumberingJsonCodecs.properties ++
      PictureJsonCodecs.properties

  /** Everything the Word profile writes. The policies have no defaults that trust more than the
    * standard profile's: a payload is as untrusted as a dialog.
    */
  def everything(
      links: LinkUrlPolicy = LinkUrlPolicy.default,
      media: MediaUrlPolicy = MediaUrlPolicy.default
  ): JsonSupport =
    (StandardJsonSupport.everything(links, media) ++ TableFormats.json ++ StyleJsonCodecs.json ++
      NumberingJsonCodecs.json)
      .withMarks(FormatJsonCodecs.marks)
      .withProperties(
        FormatJsonCodecs.properties ++ NumberingJsonCodecs.properties ++ PictureJsonCodecs.properties
      )
