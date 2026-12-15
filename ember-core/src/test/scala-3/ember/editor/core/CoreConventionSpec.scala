package ember.editor.core

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** P01's boundary tests that hold on every platform: the error convention of `package.scala` and
  * diagnostic paths.
  *
  * FX0: split from `CoreEnvironmentSpec`, which keeps what only Scala.js can show (no browser
  * globals on Node.js) under `src/test/scala-js`. The test names are unchanged.
  */
final class CoreConventionSpec extends AnyFlatSpec with Matchers {

  "A diagnostic path" should "render the document root when empty" in {
    DiagnosticPath.Root.render shouldBe "<root>"
  }

  it should "render fields, indices and node ids in order" in {
    val path = DiagnosticPath.field("children").index(2).node("p-17").field("text")

    path.render shouldBe "<root>.children[2]#p-17.text"
  }

  it should "append without mutating the receiver" in {
    val base     = DiagnosticPath.field("children")
    val extended = base.index(0)

    base.render shouldBe "<root>.children"
    extended.render shouldBe "<root>.children[0]"
  }

  it should "compare by value" in {
    DiagnosticPath.field("children").index(1) shouldBe DiagnosticPath.field("children").index(1)
    DiagnosticPath.field("children") should not be DiagnosticPath.field("text")
  }

  "The error convention" should "allow modules outside the core to contribute errors" in {
    // Beleg fuer den offenen Trait aus §8.1: dieser Fehler ist hier lokal definiert und
    // braucht keine Aenderung an `EditorError`. Waere der Trait `sealed`, kompilierte das nicht.
    final case class UnknownNodeType(typeId: String, override val path: DiagnosticPath)
        extends EditorError:
      def message: String = s"Unbekannter Node-Typ `$typeId`."

    val error: EditorError = UnknownNodeType("caption", DiagnosticPath.node("n-4").field("type"))

    error.message shouldBe "Unbekannter Node-Typ `caption`."
    error.path.render shouldBe "<root>#n-4.type"
    error.render shouldBe "<root>#n-4.type: Unbekannter Node-Typ `caption`."
  }

  it should "default to the document root when an error has no location" in {
    final case class NestedUpdate() extends EditorError:
      def message: String = "Verschachteltes update ist nicht erlaubt."

    NestedUpdate().render shouldBe "<root>: Verschachteltes update ist nicht erlaubt."
  }

  it should "carry data rather than a stack trace" in {
    // Ein EditorError ist kein Throwable. Das ist die Zusicherung, die ihn ueber eine
    // Prozess-/Wire-Grenze transportierbar macht.
    final case class Rejected() extends EditorError:
      def message: String = "abgewiesen"

    Rejected() shouldBe a[EditorError]
    Rejected() should not be a[Throwable]
  }

  "A contract violation" should "be thrown rather than returned" in {
    // Gegenstueck zur Regel oben: Aufrufvertragsverletzungen sind keine Werte.
    val thrown = intercept[EditorContractViolation] {
      throw new EditorContractViolation("Das Transaktions-Handle ist abgelaufen.")
    }

    thrown.getMessage shouldBe "Das Transaktions-Handle ist abgelaufen."
    thrown shouldBe an[IllegalStateException]
    thrown should not be an[EditorError]
  }
}
