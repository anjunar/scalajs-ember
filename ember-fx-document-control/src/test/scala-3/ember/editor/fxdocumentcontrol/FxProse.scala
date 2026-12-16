package ember.editor.fxdocumentcontrol

import ember.editor.core.*
import ember.editor.format.DefaultTemplate
import ember.editor.richtext.ParagraphNode

/** A document of German prose for the page view's timing run and its hand test: about ten
  * paragraphs of four to seven sentences a page, the same text for the same seed.
  */
object FxProse:

  private val words = Vector(
    "Ember",
    "setzt",
    "jede",
    "Seite",
    "aus",
    "Fragmenten",
    "zusammen",
    "und",
    "ein",
    "Absatz",
    "der",
    "über",
    "den",
    "Seitenrand",
    "reicht",
    "steht",
    "in",
    "zwei",
    "Elementen",
    "mit",
    "geteiltem",
    "Text",
    "die",
    "Zeilen",
    "bricht",
    "Fluss",
    "selbst",
    "das",
    "Dokument",
    "bleibt"
  )

  /** `paragraphs` paragraphs of prose after `leading`, each a paragraph of its own, with the
    * default template's head.
    */
  def document(
      schema: Schema,
      paragraphs: Int,
      leading: Vector[String] = Vector.empty
  ): Either[Vector[Violation], Document] =
    val random             = new scala.util.Random(42)
    val generator          = NodeIdGenerator.sequential("t")
    val root               = NodeId("root")
    val head               = NodeId("head")
    def sentence(): String =
      val count = 8 + random.nextInt(7)
      val text  = Vector.fill(count)(words(random.nextInt(words.length))).mkString(" ")
      text.capitalize + "."
    def paragraph(text: String): (ParagraphNode, TextNode) =
      val id  = generator.next(_ => false)
      val run = generator.next(_ => false)
      (ParagraphNode(id, Vector(run)), TextNode(run, text))
    val body = leading.map(paragraph) ++ Vector.fill(paragraphs) {
      paragraph(Vector.fill(4 + random.nextInt(4))(sentence()).mkString(" "))
    }
    val template = DefaultTemplate.nodes
    Document.build(
      schema,
      root,
      (RootNode(root, body.map(_._1.id)) +: body.flatMap((p, t) => Vector(p, t))) ++
        (HeadNode(head, template.collect { case part: HeadPartNode => part.id }) +: template),
      Some(head)
    )
