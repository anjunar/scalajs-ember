package ember.editor.core

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.scalajs.js

/** Grenztests aus P01: der Kern laeuft in einer Umgebung ohne Browserglobals.
  *
  * FX0: Scala.js only, under `src/test/scala-js`; the platform-neutral half of P01's tests (the
  * error convention and diagnostic paths) is `CoreConventionSpec` and runs on both rows.
  *
  * Die *Abhaengigkeitsgrenze* selbst prueft dieser Test nicht -- das kann er nicht. Ein gelinktes
  * Scala.js-Modul hat weder Classpath noch Dateisystem. Diese Pruefung liegt im Build
  * (`boundaryCheck` in build.sbt, `project/EditorBoundary.scala`) und haengt an
  * `Compile / sources`, laeuft also vor jedem Compile und damit auch vor diesem Test.
  */
final class CoreEnvironmentSpec extends AnyFlatSpec with Matchers {

  // Namen des Global Scope muessen statisch stehen -- Scala.js lehnt `selectDynamic` darauf ab,
  // weil ein nicht existierender Name sonst je nach Ziel ein ReferenceError statt `undefined`
  // waere. `js.typeOf` ist die Form, die auch bei fehlendem Binding nicht wirft.
  "The core test environment" should "not provide a browser window" in {
    // Scala.js testet per Default auf Node.js. Waere hier ein DOM vorhanden, koennte ein
    // versehentlicher Browserzugriff im Kern unbemerkt gruen laufen und erst serverseitig
    // auffallen. Der Test haelt diese Annahme fest, statt sie vorauszusetzen.
    js.typeOf(js.Dynamic.global.window) shouldBe "undefined"
  }

  it should "not provide a document" in {
    js.typeOf(js.Dynamic.global.document) shouldBe "undefined"
  }

  it should "still be a JavaScript runtime" in {
    // Gegenprobe: die beiden Zusicherungen oben sind nur dann aussagekraeftig, wenn ueberhaupt
    // eine JS-Umgebung laeuft. Ohne sie wuerde ein kaputter Testlauf faelschlich gruen wirken.
    js.typeOf(js.Dynamic.global.globalThis) shouldBe "object"
  }

  "The core package" should "load without touching browser globals" in {
    // Initialisierung des Pakets im Node-Prozess: der Zugriff auf `DiagnosticPath.Root`
    // erzwingt, dass das Companion-Objekt geladen wird.
    DiagnosticPath.Root.segments shouldBe empty
  }
}
