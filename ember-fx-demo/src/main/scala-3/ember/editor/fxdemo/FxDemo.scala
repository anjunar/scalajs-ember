package ember.editor.fxdemo

import com.anjunar.scalaee.ui.javafx.component.FxRuntime
import javafx.animation.PauseTransition
import javafx.application.Platform
import javafx.scene.image.WritableImage
import javafx.stage.Stage
import javafx.util.Duration

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The JavaFX demo: the Word editor with pages, and a form with the Ember editor for an article's
  * Markdown body, each in a tab. Start it with `sbt ember-fx-demo/run`.
  *
  * Given a PNG path, it writes a picture of the window once it is shown and closes: a check that it
  * starts, without a person at the screen.
  */
object FxDemo {

  def main(args: Array[String]): Unit =
    Platform.startup { () =>
      val stage = new Stage()
      val view  = new DemoWindow
      FxRuntime.mountRootStage(stage, "Ember on JavaFX", 1280, 900, show = false)(view)
      stage.show()
      if view.word != null then view.word.editor.focus()
      args.headOption.foreach(path => snapshot(stage, new File(path)))
    }

  private def snapshot(stage: Stage, target: File): Unit = {
    val later = new PauseTransition(Duration.seconds(2))
    later.setOnFinished { _ =>
      val image  = stage.getScene.snapshot(null: WritableImage)
      val width  = image.getWidth.toInt
      val height = image.getHeight.toInt
      val out    = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
      val reader = image.getPixelReader
      for (y <- 0 until height; x <- 0 until width) out.setRGB(x, y, reader.getArgb(x, y))
      ImageIO.write(out, "png", target)
      println(s"Wrote ${target.getAbsolutePath} ($width x $height)")
      stage.close()
      Platform.exit()
    }
    later.play()
  }
}
