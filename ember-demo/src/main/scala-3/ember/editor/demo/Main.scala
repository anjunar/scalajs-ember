package ember.editor.demo

import com.anjunar.scalaee.ui.component.Runtime
import com.anjunar.scalaee.ui.ssr.SsrRoot
import org.scalajs.dom

import scala.scalajs.js.annotation.JSExportTopLevel
import com.anjunar.scalaee.ui.ssr.UiServer
import com.anjunar.scalaee.ui.browser.HydratingRoot
import com.anjunar.scalaee.ui.browser.UiBrowser

/** Demo entry points.
  *
  * No initialization at module scope: §15.2 requires that loading the bundle reads neither `window`
  * nor `document`. All browser-dependent work starts in [[boot]].
  *
  * [[renderForSsr]] runs in Node during the Pages build and produces the same component tree that
  * [[boot]] claims in the browser. Local development still falls back to a fresh DOM mount when
  * `#root` is empty.
  */
object Main:

  @JSExportTopLevel("renderForSsr")
  def renderForSsr(): String =
    val cursor = new SsrRoot()
    val app    = Runtime.mountRoot(new DemoApp, cursor, UiServer.environment())
    try cursor.collectHtml()
    finally Runtime.unmount(app)

  @JSExportTopLevel("boot")
  def boot(): Unit =
    val root = dom.document.getElementById("root")
    if root == null then
      throw new IllegalStateException("Die Seite hat kein Element mit der id `root`.")

    val app = new DemoApp
    if root.childElementCount > 0 then
      val serverRoot = root.firstElementChild
      val cursor     = new HydratingRoot(root)
      Runtime.mountRoot(app, cursor, UiBrowser.environment()): Unit
      cursor.completeHydration()
      if root.firstElementChild ne serverRoot then
        throw new IllegalStateException("Die Hydration hat den serverseitigen App-Host ersetzt.")
      root.setAttribute("data-rendering", "hydrated")
    else
      UiBrowser.render(root)(app): Unit
      root.setAttribute("data-rendering", "client")
