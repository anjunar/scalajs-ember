package ember.editor.fxdocumentcontrol

import com.anjunar.scalaee.ui.javafx.component.NodeComponent
import ember.editor.actions.{ActionText, DocumentStatus}
import javafx.animation.PauseTransition
import javafx.geometry.Pos
import javafx.scene.control as jfxc
import javafx.scene.layout.{HBox, Priority, Region}
import javafx.util.Duration

import java.util.Locale

/** The status bar of `FxDocumentEditor` (docs/WORD-LEVEL-PLAN.md, 5.12): the page of the selection
  * and the number of pages, the words, the language at the caret, the view buttons and the zoom,
  * drawn from [[DocumentStatus]]. The twin of the browser's status bar, with the same labels; the
  * words are counted after a pause, so that typing does not count them at every key.
  */
final class FxDocumentStatusBar private[fxdocumentcontrol] (
    status: DocumentStatus,
    text: ActionText,
    canSwitch: Boolean,
    switchTo: Boolean => Unit,
    zoomTo: Double => Unit
) extends NodeComponent[HBox]:

  /** The page label: "Seite 3 von 12". */
  val page: jfxc.Label = new jfxc.Label()

  /** The word count. */
  val words: jfxc.Label = new jfxc.Label()

  /** The language at the caret, by its name. */
  val language: jfxc.Label = new jfxc.Label()

  /** The view buttons: pages and the continuous view. */
  val pagesButton: jfxc.ToggleButton = new jfxc.ToggleButton("▭")
  val flowButton: jfxc.ToggleButton  = new jfxc.ToggleButton("≡")

  /** The zoom: smaller, the slider, larger and the percentage. */
  val smaller: jfxc.Button = new jfxc.Button("−")
  val slider: jfxc.Slider  = new jfxc.Slider(10, 500, 100)
  val larger: jfxc.Button  = new jfxc.Button("+")
  val percent: jfxc.Label  = new jfxc.Label()

  private val zoomBox = new HBox(4, smaller, slider, larger, percent)
  private val viewBox = new HBox(2, pagesButton, flowButton)

  private var shownZoom = 1.0
  private var showing   = false
  private val counting  = new PauseTransition(Duration.millis(300))
  counting.setOnFinished(_ => countWords())

  override protected def createNode(): HBox =
    val gap = new Region()
    HBox.setHgrow(gap, Priority.ALWAYS)
    val box = new HBox(12, page, words, language, gap, viewBox, zoomBox)
    box.getStyleClass.add("ember-fx-document-status")
    Vector(box, viewBox, zoomBox).foreach(_.setAlignment(Pos.CENTER_LEFT))
    box.setAccessibleText(text("status"))
    language.setTooltip(new jfxc.Tooltip(text("status-language")))
    pagesButton.setAccessibleText(text("view-pages"))
    pagesButton.setTooltip(new jfxc.Tooltip(text("view-pages")))
    flowButton.setAccessibleText(text("view-flow"))
    flowButton.setTooltip(new jfxc.Tooltip(text("view-flow")))
    smaller.setAccessibleText(text("zoom-out"))
    larger.setAccessibleText(text("zoom-in"))
    slider.setAccessibleText(text("zoom"))
    slider.setPrefWidth(120)
    Vector(pagesButton, flowButton, smaller, larger, slider).foreach(_.setFocusTraversable(false))
    viewBox.setVisible(canSwitch)
    viewBox.setManaged(canSwitch)
    pagesButton.setOnAction(_ => switchTo(true))
    flowButton.setOnAction(_ => switchTo(false))
    smaller.setOnAction(_ => zoomTo(DocumentStatus.nextZoom(shownZoom, up = false)))
    larger.setOnAction(_ => zoomTo(DocumentStatus.nextZoom(shownZoom, up = true)))
    slider
      .valueProperty()
      .addListener((_, _, value) =>
        if !showing && math.abs(value.doubleValue / 100 - shownZoom) > 1e-6 then
          zoomTo(value.doubleValue / 100)
      )
    box

  /** Shows what the editor reads now: the page of the selection and the count (none without pages),
    * the language and the zoom; the words after a pause, or now with `wordsNow`.
    */
  def show(pages: Option[(Option[Int], Int)], zoomFactor: Double, wordsNow: Boolean): Unit =
    showing = true
    try
      pages match
        case Some((at, count)) => page.setText(status.pageLabel(at.getOrElse(0), count))
        case None              => page.setText("")
      page.setVisible(pages.isDefined)
      page.setManaged(pages.isDefined)
      val tag = status.language
      language.setText(tag.fold("")(FxDocumentStatusBar.languageName(_, text.language)))
      language.setVisible(tag.isDefined)
      language.setManaged(tag.isDefined)
      pagesButton.setSelected(pages.isDefined)
      flowButton.setSelected(pages.isEmpty)
      zoomBox.setVisible(pages.isDefined)
      zoomBox.setManaged(pages.isDefined)
      shownZoom = zoomFactor
      slider.setValue(math.round(zoomFactor * 100).toDouble)
      percent.setText(status.zoomLabel(zoomFactor))
    finally showing = false
    if wordsNow then countWords() else counting.playFromStart()

  private def countWords(): Unit =
    counting.stop()
    words.setText(status.wordsLabel(status.words))

  override protected def onDispose(): Unit =
    counting.stop()
    super.onDispose()

object FxDocumentStatusBar:

  /** A language's name in the editor's language, "Deutsch (Deutschland)" for `de-DE`; else the tag.
    */
  def languageName(tag: String, in: String): String =
    val locale = Locale.forLanguageTag(tag)
    val name   = locale.getDisplayName(Locale.forLanguageTag(in))
    if name.isEmpty then tag else name
