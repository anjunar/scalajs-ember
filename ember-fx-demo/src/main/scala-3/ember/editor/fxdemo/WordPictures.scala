package ember.editor.fxdemo

import ember.editor.actions.PictureStore
import ember.editor.docx.{DocxError, DocxMediaStore}
import ember.editor.image.{MediaReference, MediaUrlPolicy}
import ember.editor.toolbar.ToolbarFailure

import java.awt.geom.{Ellipse2D, Path2D}
import java.awt.image.BufferedImage
import java.awt.{BasicStroke, Color, GradientPaint, RenderingHints}
import java.io.IOException
import java.net.URI
import java.nio.file.{Files, Path}
import javax.imageio.ImageIO
import scala.concurrent.{ExecutionContext, Future}

/** The pictures of the Word demo, each a file in a folder of its own that goes with the program:
  * the sample's, those of a DOCX file that is opened, and copies of those the user chooses. Only
  * files in it are ever written into a document that is saved.
  */
object WordPictures {

  /** Where the document's pictures may come from. */
  val media: MediaUrlPolicy = MediaUrlPolicy(schemes = Set("https", "file"))

  private lazy val folder: Path = {
    val made              = Files.createTempDirectory("ember-word-demo-").toRealPath()
    val cleared: Runnable = () => {
      Option(made.toFile.listFiles).foreach(_.foreach(_.delete()))
      made.toFile.delete(): Unit
    }
    Runtime.getRuntime.addShutdownHook(new Thread(cleared))
    made
  }

  private def fresh(name: String): Path = {
    val plain = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_")
    Files.createTempFile(folder, "picture-", s"-$plain")
  }

  /** The sample's floating picture: an evening landscape like the browser demo's. JavaFX shows no
    * SVG, so it is drawn as a PNG.
    */
  lazy val sample: String = {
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
    val file = fresh("sample.png")
    ImageIO.write(image, "png", file.toFile)
    file.toUri.toString
  }

  /** Copies a picture the user chose into the folder: the document then holds the copy's address.
    */
  val chosen: PictureStore = (picture, done) =>
    done(
      try {
        val copy   = fresh(picture.name)
        val source = URI.create(picture.source).toURL.openStream()
        try Files.write(copy, source.readAllBytes())
        finally source.close()
        Right(copy.toUri.toString)
      } catch { case error: IOException => Left(ToolbarFailure(error.getMessage)) }
    )

  /** The pictures of a DOCX file, read and written. */
  val store: DocxMediaStore = new DocxMediaStore {

    def store(bytes: Array[Byte], contentType: String, name: String)(using
        ExecutionContext
    ): Future[Either[DocxError, MediaReference]] = Future.successful(
      try {
        val file = fresh(name)
        Files.write(file, bytes)
        media
          .parse(file.toUri.toString)
          .left
          .map(_ => DocxError.Unwritable("the media policy refuses a picture's file"))
          .map(MediaReference(_))
      } catch { case error: IOException => Left(DocxError.Unwritable(error.getMessage)) }
    )

    def load(reference: MediaReference)(using ExecutionContext): Future[Option[Array[Byte]]] =
      Future.successful(
        try {
          val file = Path.of(URI.create(reference.src.value)).toRealPath()
          Option.when(file.startsWith(folder))(Files.readAllBytes(file))
        } catch { case _: IOException | _: IllegalArgumentException => None }
      )
  }
}
