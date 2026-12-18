package ember.editor.icons

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path, Paths}

/** The generated source is what the pinned data gives: `icons.json` is read here as the generator
  * (`ember-icons/generate.mjs`) reads it. Only the JVM has files.
  */
final class EmberIconsDataSpec extends AnyFunSuite:

  private def data: Option[Path] =
    Iterator
      .iterate(Paths.get("").toAbsolutePath)(_.getParent)
      .takeWhile(_ != null)
      .map(_.resolve("ember-icons").resolve("icons.json"))
      .find(Files.isRegularFile(_))

  test("every drawing is the one of icons.json") {
    val file = data.getOrElse(cancel("no ember-icons/icons.json above the working directory"))
    val text = Files.readString(file)
    val at   = text.indexOf("\"icons\"")
    val Pair = "\"([a-z0-9_]+)\"\\s*:\\s*\"([Mm][^\"]*)\"".r
    val read = Pair.findAllMatchIn(text.drop(at)).map(m => m.group(1) -> m.group(2)).toMap
    assert(read.size == 138)
    assert(read.keySet == EmberIcons.names.toSet)
    read.foreach((name, path) => assert(EmberIcons.shape(name).exists(_.path == path), name))
    assert(text.contains("\"version\": \"0.51.0\"") && text.contains("\"license\": \"Apache-2.0\""))
  }
