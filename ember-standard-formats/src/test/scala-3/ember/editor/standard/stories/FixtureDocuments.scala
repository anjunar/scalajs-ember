package ember.editor.standard.stories

import ember.editor.code.CodeExtension
import ember.editor.core.*
import ember.editor.html.HtmlImport
import ember.editor.image.{ImageExtension, MediaUrlPolicy}
import ember.editor.json.*
import ember.editor.link.{LinkExtension, LinkUrlPolicy}
import ember.editor.list.ListExtension
import ember.editor.markdown.{MarkdownCodec, MarkdownProfile}
import ember.editor.richtext.*
import ember.editor.standard.*
import ember.editor.table.TableExtension

/** The documents behind the 2.x JSON fixtures (docs/WORD-LEVEL-PLAN.md, 6.2): every standard node
  * type and every standard mark, as the content profile has them.
  *
  * Nothing here calls a method whose signature 3.0 changes (`Document.build` and `Document.unsafe`
  * above all): the documents come out of the Markdown codec, the HTML import and the JSON decoder.
  * So [[FixtureWriter]], compiled once, runs against the classes of the code of a 2.x release and
  * writes what that code writes.
  */
object FixtureDocuments:

  private val links = LinkUrlPolicy.default
  private val media = MediaUrlPolicy.default
  private val root  = NodeId("root")

  private def resolve(): ResolvedExtensions =
    val generator = NodeIdGenerator.sequential("x")
    ExtensionResolver.resolve(
      Vector(
        RichText(generator),
        ListExtension(generator),
        LinkExtension(generator),
        CodeExtension(generator),
        ImageExtension(generator, media),
        TableExtension(generator)
      )
    ) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  val schema: Schema = resolve().schema

  val json: JsonSupport = StandardJsonSupport.everything(links, media) ++ TableFormats.json

  private val markdown = MarkdownSupports.everything(links, media) ++ TableFormats.markdownRules

  private val htmlImport =
    StandardHtmlImport.everything(links, media).withRules(TableFormats.htmlImport*)

  private def fromMarkdown(source: String): Document =
    MarkdownCodec.decode(
      source,
      schema,
      markdown,
      NodeIdGenerator.sequential("m"),
      root,
      MarkdownProfile.commonMarkSafeWithTables
    ) match
      case Right(decoded) => decoded.document
      case Left(error)    => sys.error(s"Markdown: $error")

  private def fromHtml(source: String): Document =
    HtmlImport.imported(source, schema, htmlImport, NodeIdGenerator.sequential("h"), root) match
      case Right(imported) => imported.document
      case Left(error)     => sys.error(s"HTML: $error")

  private val markdownSources: Vector[(String, String)] = Vector(
    "paragraphs" -> "Ein Absatz.\n\nNoch ein Absatz,\nmit einem weichen Umbruch.\n",
    "marks"      -> "*kursiv* **fett** ***beides*** `code` und **fett mit `code` darin**.\n",
    "headings"   -> "# eins\n\n## zwei\n\n### drei\n\n#### vier\n\n##### fuenf\n\n###### sechs\n",
    "quotes"     -> "> eins\n>\n> zwei\n>\n> > innen\n",
    "breaks"     -> "eins\\\nzwei\ndrei\n\n---\n\nvier\n",
    "lists"      -> "- eins\n- zwei\n\n5. fuenf\n\n6. sechs\n\n- aussen\n  - innen\n    1. tief\n",
    "links"  -> "[Text](/ziel \"Titel\") und [**fett** verlinkt](https://example.org/a?b=c&d=e).\n",
    "images" -> "![Alt](/b.png \"Titel\") im Satz.\n",
    "code"   -> "```scala\nval x = 1\n\nval y = \"zwei\"\n```\n\n    eingerueckt\n",
    "tables" -> "| A | B | C |\n| :-- | :-: | --: |\n| 1 | **2** | `3` |\n| vier | | [sechs](/6) |\n",
    "unicode" -> ("Größe, Straße, Äpfel: „Zitat“ und ‚halb‘ – 漢字 かんじ 😀 👨‍👩‍👧 é.\n\n" +
      "Backslash \\\\ und Anfuehrung \" und Tab\tund </script> und   Zeilentrenner.\n"),
    "mixed" -> ("# Bericht\n\nEin *erster* Absatz mit einem [Verweis](/a) und einem Bild ![x](/x.png).\n\n" +
      "> Zitat mit **Gewicht**.\n\n1. eins\n2. zwei\n   - a\n   - b\n\n" +
      "| Spalte | Wert |\n| --- | ---: |\n| a | 1 |\n\n```\nende\n```\n")
  )

  private val htmlSources: Vector[(String, String)] = Vector(
    "underline-strike" -> "<p>normal <u>unterstrichen</u> <s>gestrichen</s> <u><s>beides</s></u> <strong><u>fett unterstrichen</u></strong></p>",
    "image-size" -> "<p>Bild <img src=\"/b.png\" alt=\"Alt\" title=\"Titel\" width=\"640\" height=\"480\"> mit Massen.</p>"
  )

  /** A payload with a node type that no schema here knows, in the form the encoder writes. Read
    * under the preserve policy it comes back as an `UnsupportedNode` and is written as it was.
    */
  val preservedSource: String =
    """{"format":"ember-document","formatVersion":1,"schemaVersion":1,"root":"root","nodes":[""" +
      """{"id":"root","type":"ember.core.root/1","codecVersion":1,"children":["p","w"]},""" +
      """{"id":"p","type":"ember.rich-text.paragraph/1","codecVersion":1,"children":["t"]},""" +
      """{"id":"t","type":"ember.core.text/1","codecVersion":1,"text":"davor"},""" +
      """{"id":"w","type":"example.widget/3","codecVersion":7,"text":"Ersatztext","size":[1,2.5,null],"on":true,"children":["wp"]},""" +
      """{"id":"wp","type":"ember.rich-text.paragraph/1","codecVersion":1,"children":["wt"]},""" +
      """{"id":"wt","type":"ember.core.text/1","codecVersion":1,"text":"darin"}]}"""

  /** How a fixture is read: strictly, or keeping unknown node types. */
  def configFor(name: String): DecodeConfig =
    if name == "preserved-unknown" then DecodeConfig(unknownNodes = UnknownNodePolicy.Preserve)
    else DecodeConfig()

  def decode(name: String, source: String): Document =
    DocumentJson.decodeString(source, schema, json, configFor(name)) match
      case Right(result) => result.document
      case Left(errors)  => sys.error(s"$name: ${errors.map(_.render).mkString("; ")}")

  def encode(document: Document): String =
    DocumentJson.encodeToString(document, json) match
      case Right(text)  => text
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))

  /** A document typed in a session: the one way to a soft line break, which Markdown reads as a
    * space and HTML does not have.
    */
  private def typed(): Document =
    val generator = NodeIdGenerator.sequential("s")
    val resolved  = ExtensionResolver.resolve(Vector(RichText(generator))) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))
    val session = (for
      document <- RichText.emptyDocument(resolved.schema, generator).left.map(_.toString)
      session  <- EditorSession
        .create(document, resolved, resolved.sessionConfig())
        .left
        .map(_.toString)
    yield session).fold(sys.error, identity)
    session.update(_.setSelection(RichText.caretAtStart(session.document)): Unit)
    session.dispatch(RichText.InsertText, "weich")
    session.dispatch(RichText.InsertBreak, BreakKind.Soft)
    session.dispatch(RichText.InsertText, "hart")
    session.dispatch(RichText.InsertBreak, BreakKind.Hard)
    session.dispatch(RichText.InsertText, "ende")
    session.document

  /** Every fixture document by name, built afresh on each call. */
  def all: Vector[(String, Document)] =
    val empty = RichText.emptyDocument(schema, NodeIdGenerator.sequential("e")) match
      case Right(document)  => document
      case Left(violations) => sys.error(violations.map(_.render).mkString("; "))

    (("empty" -> empty) +: markdownSources.map((name, source) => name -> fromMarkdown(source))) ++
      htmlSources.map((name, source) => name -> fromHtml(source)) :+
      ("typed-breaks"      -> typed()) :+
      ("preserved-unknown" -> decode("preserved-unknown", preservedSource))
