package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import com.anjunar.scalaee.ui.javafx.layout.VBox
import com.anjunar.scalaee.ui.javafx.stage.SceneComponent
import ember.editor.actions.{ActionText, DocumentViewOption}
import ember.editor.fxpage.FxPageViews
import ember.editor.json.DocumentJson
import ember.editor.pageactions.PageActions
import javafx.animation.PauseTransition
import javafx.application.Platform
import javafx.scene.image.WritableImage
import javafx.stage.Stage
import javafx.util.Duration

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The document editor with pages in a window, for the hand test of WL5 (docs/WORD-LEVEL-PLAN.md,
  * appendix O): an input method at a page edge, the mouse, the switch to the flow view and back.
  * Start it with
  * `sbt "ember-fx-document-control/Test/runMain ember.editor.fxdocumentcontrol.FxPagesDemo"`; a
  * number after the class name sets the paragraphs of prose (default 200, about 20 pages). Given a
  * PNG path after it, it writes a picture of the window two seconds after it is shown and closes: a
  * check that it starts, without a person at the screen.
  */
object FxPagesDemo:

  private val leading = Vector(
    "Handtest der Seitenansicht. Ein Absatz, der über einen Seitenrand reicht, steht am Ende jeder " +
      "Seite: dort mit einer Eingabemethode tippen (Japanisch oder tote Tasten), die Komposition über " +
      "den Rand ziehen, bestätigen und abbrechen; mit der Maus über den Rand markieren; mit der " +
      "Statusleiste in die Fließansicht und zurück schalten. Auswahl und Rückgängig bleiben dabei."
  )

  def main(args: Array[String]): Unit =
    val paragraphs = args.headOption.flatMap(_.toIntOption).getOrElse(200)
    val options    = FxDocumentEditorOptions(
      text = ActionText.German,
      view = DocumentViewOption.Page,
      pages = Some(FxPageViews.pages()),
      additions = Vector(PageActions)
    )
    Platform.startup { () =>
      val schema = FxDocumentEditor.create(None, options).toOption.get.session.document.schema
      val json   = FxProse
        .document(schema, paragraphs, leading)
        .left
        .map(_.map(_.render).mkString("; "))
        .flatMap(document =>
          DocumentJson
            .encodeToString(document, options.profileInUse.json)
            .left
            .map(_.map(_.message).mkString("; "))
        )
        .fold(error => throw new IllegalStateException(error), identity)
      val stage = new Stage()
      val root = FxRuntime.mountRootStage(stage, "Ember: Seiten", 1280, 900, show = false)(new VBox)
      val box  = root.children.head.asInstanceOf[SceneComponent].children.head.asInstanceOf[VBox]
      val editor = FxDocumentEditor
        .create(Some(json), options)
        .fold(error => throw new IllegalStateException(error), identity)
      Runtime.mount(editor, box)
      // The toolkit ends after the window is down, not while it goes.
      stage.setOnHidden { _ =>
        Runtime.unmount(root)
        Platform.runLater(() => Platform.exit())
      }
      stage.show()
      editor.focus()
      args.lift(1).foreach(path => snapshot(stage, new File(path)))
    }

  private def snapshot(stage: Stage, target: File): Unit =
    val later = new PauseTransition(Duration.seconds(2))
    later.setOnFinished { _ =>
      val image  = stage.getScene.snapshot(null: WritableImage)
      val width  = image.getWidth.toInt
      val height = image.getHeight.toInt
      val out    = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
      val reader = image.getPixelReader
      for y <- 0 until height; x <- 0 until width do out.setRGB(x, y, reader.getArgb(x, y))
      ImageIO.write(out, "png", target)
      println(s"Wrote ${target.getAbsolutePath} ($width x $height)")
      stage.close()
    }
    later.play()
