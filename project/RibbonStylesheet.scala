import sbt.*

import java.nio.charset.StandardCharsets
import java.nio.file.Files

/** Writes `ember-ribbon.css` as a Scala string, `RibbonCss.text`, so that the ribbon can put it into the page
  * without a request and the file stays the one source of it: an application with a strict content security policy
  * links the same file from the jar. Without its comments and its indentation, which only a reader needs.
  */
object RibbonStylesheet {

  def generate(css: File, target: File): Seq[File] = {
    val out  = target / "ember" / "editor" / "ribbon" / "RibbonCss.scala"
    val text = small(new String(Files.readAllBytes(css.toPath), StandardCharsets.UTF_8))
    if (text.contains("\"\"\"") || text.contains("\\u")) sys.error(s"${css.getName} cannot be written as a string.")
    val source =
      s"""package ember.editor.ribbon
         |
         |/** The text of `ember-ribbon.css`, generated from it by the build. */
         |private[ribbon] object RibbonCss:
         |
         |  val text: String = \"\"\"$text\"\"\"
         |""".stripMargin
    val unchanged = out.isFile && new String(Files.readAllBytes(out.toPath), StandardCharsets.UTF_8) == source
    if (!unchanged) {
      Files.createDirectories(out.toPath.getParent)
      Files.write(out.toPath, source.getBytes(StandardCharsets.UTF_8))
    }
    Seq(out)
  }

  private def small(css: String): String =
    css
      .replaceAll("(?s)/\\*.*?\\*/", "")
      .linesIterator
      .map(_.trim)
      .filter(_.nonEmpty)
      .mkString("\n")
}
