package ember.editor.fxstandard

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.image.*
import ember.editor.link.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.table.*
import javafx.scene.SnapshotParameters
import javafx.scene.image.WritableImage
import javafx.scene.paint.Color

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Writes a picture of a document with every standard node to a PNG, to look at the views without a
  * person at the screen: `Test/runMain ember.editor.fxstandard.FxSnapshot <file.png>`.
  */
object FxSnapshot:

  private def id(value: String): NodeId = NodeId(value)

  def document: Vector[EditorNode] =
    import FxFixture.*
    def cell(name: String, text: String, header: Boolean = false): Vector[EditorNode] =
      Vector(TableCellNode(id(name), Vector(id(s"$name-p")), header)) ++ paragraph(
        s"$name-p",
        s"$name-t" -> text
      )
    Vector(
      root("h1", "p", "h2", "q", "l", "c", "hr", "t", "end"),
      HeadingNode(id("h1"), Vector(id("h1t")), HeadingLevel.H1),
      TextNode(id("h1t"), "Ember auf JavaFX"),
      ParagraphNode(
        id("p"),
        Vector(id("p1"), id("p2"), id("p3"), id("lk"), id("p4"), id("img"), id("p5"))
      ),
      TextNode(id("p1"), "Ein Absatz mit "),
      TextNode(id("p2"), "fettem", MarkSet.of(StandardMarks.Strong)),
      TextNode(id("p3"), ", kursivem und ", MarkSet.of(StandardMarks.Emphasis)),
      LinkNode(id("lk"), Vector(id("lkt")), LinkTarget(link("https://example.org"))),
      TextNode(id("lkt"), "verlinktem"),
      TextNode(id("p4"), " Text, "),
      ImageNode(id("img"), MediaReference(url("https://example.org/bild.png")), alt = "Bild"),
      TextNode(id("p5"), " und Code: ", MarkSet.empty),
      HeadingNode(id("h2"), Vector(id("h2t")), HeadingLevel.H2),
      TextNode(id("h2t"), "Zitat und Liste"),
      QuoteNode(id("q"), Vector(id("qp"))),
      ListNode(id("l"), Vector(id("i1"), id("i2")), ListKind.Ordered),
      ListItemNode(id("i1"), Vector(id("i1p"))),
      ListItemNode(id("i2"), Vector(id("i2p"), id("sub"))),
      ListNode(id("sub"), Vector(id("s1")), ListKind.Unordered),
      ListItemNode(id("s1"), Vector(id("s1p"))),
      CodeBlockNode(id("c"), Vector(id("ct")), CodeInfo(CodeLanguage.parse("scala"))),
      TextNode(
        id("ct"),
        "val ember = FxDocumentView.create(session, FxStandardViews.support)\nember.node"
      ),
      ThematicBreakNode(id("hr")),
      TableNode(id("t"), Vector(id("r0"), id("r1"))),
      TableRowNode(id("r0"), Vector(id("a"), id("b"), id("x"))),
      TableRowNode(id("r1"), Vector(id("c1"), id("d"), id("y")))
    ) ++ paragraph("qp", "qt" -> "Ein Zitat steht hinter einem Strich.") ++
      paragraph("i1p", "i1t" -> "Erster Punkt") ++ paragraph("i2p", "i2t" -> "Zweiter Punkt") ++
      paragraph("s1p", "s1t" -> "Unterpunkt") ++
      cell("a", "Spalte A", header = true) ++ cell("b", "Spalte B", header = true) ++
      cell("x", "Spalte C", header = true) ++ cell("c1", "eins") ++
      cell("d", "zwei, mit etwas mehr Text, der umbricht") ++ cell("y", "drei") ++
      paragraph("end", "et" -> "Ende.")

  def main(args: Array[String]): Unit =
    val target = new File(args.headOption.getOrElse("fx-snapshot.png"))
    val f      = new FxFixture(document, shown = true, width = 720, height = 900)
    try
      f.select(Point.textBefore(id("p2"), 2), Point.textBefore(id("lkt"), 4))
      f.settle()
      val image = f.fx {
        val parameters = new SnapshotParameters()
        parameters.setFill(Color.WHITE)
        f.view.node.snapshot(parameters, null: WritableImage)
      }
      val width  = image.getWidth.toInt
      val height = image.getHeight.toInt
      val out    = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
      val reader = image.getPixelReader
      for y <- 0 until height; x <- 0 until width do out.setRGB(x, y, reader.getArgb(x, y))
      ImageIO.write(out, "png", target)
      println(s"Wrote ${target.getAbsolutePath} ($width x $height)")
    finally f.dispose()
    javafx.application.Platform.exit()
