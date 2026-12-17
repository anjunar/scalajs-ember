package ember.editor.fxdemo

import com.anjunar.scalaee.ui.dsl.DslLayer
import com.anjunar.scalaee.ui.javafx.control.text.Label
import com.anjunar.scalaee.ui.javafx.layout.VBox
import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.demo.word.WordSample
import ember.editor.fxdocumentcontrol.{FxDocumentEditor, FxDocumentEditorOptions}
import ember.editor.fxpage.FxPageViews
import ember.editor.fxreview.FxReview
import ember.editor.image.MediaUrlPolicy
import ember.editor.pageactions.{HeaderFooterActions, MailingsActions, PageActions, ReferenceActions}
import ember.editor.reviewactions.{CompareAddition, DocumentVersions, ProtectAddition}
import ember.editor.autocorrect.AutoCorrectAddition
import ember.editor.templates.TemplateAddition
import javafx.geometry.Insets
import javafx.scene.layout.Priority

import java.awt.{BasicStroke, Color, GradientPaint, RenderingHints}
import java.awt.geom.{Ellipse2D, Path2D}
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO

/** The Word editor of WL2 to WL9 (D-WL123): `FxDocumentEditor` with pages over the demos' sample
  * document, its toolbar in German. Spelling knows the sample's two typos only, as the demo ships
  * no dictionary (`ember-fx-spelling` reads Hunspell's).
  */
final class WordView extends VBox {

  /** The editor, for the demo's test. */
  var editor: FxDocumentEditor = null

  override def compose(): Unit = DslLayer.render(this) {
    node.setSpacing(8.0)
    node.setPadding(new Insets(12.0))
    Label.label(
      "Der Word-Editor: Formatvorlagen, Nummerierung, Tabellen, Suchen (Strg+F, Strg+H), " +
        "Rechtschreibung und Seiten. Die Statusleiste schaltet zwischen Seiten- und Fließansicht."
    )()
    editor = FxDocumentEditor.documentEditor(
      Some(
        WordSample
          .json(WordView.picture, WordView.media)
          .fold(error => throw new IllegalStateException(error), identity)
      ),
      WordView.options
    )()
    javafx.scene.layout.VBox.setVgrow(editor.node, Priority.ALWAYS)
  }
}

object WordView {

  /** Where the sample's pictures may come from: JavaFX shows no SVG, so the floating picture is a
    * PNG drawn into a file of its own.
    */
  val media: MediaUrlPolicy = MediaUrlPolicy(schemes = Set("https", "file"))

  /** The sample's floating picture: an evening landscape like the browser demo's, as a PNG file. */
  lazy val picture: String = {
    val (width, height) = (1000, 430)
    val image           = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g               = image.createGraphics()
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
      g.setPaint(
        new GradientPaint(0f, 0f, new Color(0xf1dcc4), 0f, height.toFloat, new Color(0xefd0a7))
      )
      g.fillRect(0, 0, width, height)
      g.setColor(new Color(0xc56736))
      g.fill(new Ellipse2D.Double(665, 73, 130, 130))
      def hill(color: Int, points: (Double, Double)*): Unit = {
        val path = new Path2D.Double()
        path.moveTo(0, height)
        points.foreach((x, y) => path.lineTo(x, y))
        path.lineTo(width, height)
        path.closePath()
        g.setColor(new Color(color))
        g.fill(path)
      }
      hill(0x9c6b4e, (0, 260), (220, 190), (430, 250), (650, 170), (1000, 240))
      hill(0x5d4a3f, (0, 330), (260, 280), (520, 340), (800, 290), (1000, 320))
      g.setColor(new Color(0x3b2f2a))
      g.setStroke(new BasicStroke(4f))
      g.drawRect(2, 2, width - 4, height - 4)
    } finally g.dispose()
    val file = Files.createTempFile("ember-word-sample-", ".png")
    file.toFile.deleteOnExit()
    ImageIO.write(image, "png", file.toFile)
    file.toUri.toString
  }

  /** German actions, the page view first, the page module's actions, the review's (WL8), Compare
    * with the document as opened, Restrict Editing and the AutoCorrect options (WL10), the typo
    * checker.
    */
  val options: FxDocumentEditorOptions = FxDocumentEditorOptions(
    text = ActionText.German,
    view = DocumentViewOption.Page,
    pages = Some(FxPageViews.pages()),
    profile = WordSample.editorProfileWith(media),
    additions = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      new FxReview(),
      new CompareAddition(DocumentVersions.asOpened()),
      new ProtectAddition(),
      new AutoCorrectAddition(WordSample.autoCorrect),
      new TemplateAddition()
    ),
    spelling = Some(WordSample.spelling)
  )
}
