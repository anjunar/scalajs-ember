package ember.editor.document

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.list.{NumberLabel, NumberingValue}
import ember.editor.ui.ProjectedView
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.component.AbstractComponent
import org.scalajs.dom

/** The labels of numbered blocks in the browser (docs/WORD-LEVEL-PLAN.md, 5.4 and section 8).
  *
  * A block's shape names its label in `data-ember-label` ([[DocumentSemantics]]); a rule of this
  * pass's style sheet draws it in front of the first line as generated content, which the caret
  * cannot enter and the selection does not count (D-WL48). Where the level puts a tab behind the
  * label, the label is as wide as the hanging indent, so that the text starts at the indent as in
  * Word; a wider label pushes the text on. This pass gives each such block that width, after every
  * projection, for the blocks whose label, format or element changed.
  *
  * It makes the profile's [[ember.editor.list.NumberingLabels]] read the session's numbering index
  * while it is attached.
  */
final class DocumentLabels private (
    view: ProjectedView,
    session: EditorSession,
    profile: DocumentProfile,
    host: dom.Element
):

  private var done: Map[NodeId, (dom.Element, String)]      = Map.empty
  private var seen: Option[(NumberingValue, FormatContext)] = None
  private var projected                                     = Subscription.cancelled

  /** Gives the labels of the blocks that changed their width. */
  def update(): Unit =
    if !view.isDisposed then
      val document = session.document
      val value    = profile.labels.of(document)
      val context  = profile.resolver.contextOf(document)
      val same     = seen.exists((known, was) => (known eq value) && (was eq context))
      seen = Some(value -> context)
      done = value.labels.flatMap { (id, label) =>
        element(view.componentFor(id)).map { found =>
          val width = DocumentLabels.width(label, context.block(document, id))
          if !same || !done.get(id).exists((was, written) => (was eq found) && written == width)
          then
            if width.isEmpty then found.style.removeProperty(DocumentLabels.WidthProperty)
            else found.style.setProperty(DocumentLabels.WidthProperty, width)
          id -> (found, width)
        }
      }

  def dispose(): Unit =
    projected.dispose()
    profile.labels.unfollow(session)
    done = Map.empty

  private def attach(): Unit =
    profile.labels.follow(session)
    DocumentLabels.install(host)
    projected = view.onProjected(_ => update())
    update()

  private def element(component: Option[AbstractComponent]): Option[dom.html.Element] =
    component
      .filter(_.isBound)
      .flatMap(_.hostNodeOption)
      .flatMap(DomNodes.option)
      .collect { case element: dom.html.Element => element }

object DocumentLabels:

  /** Draws the labels of a view's numbered blocks while the view lives. */
  def attach(
      view: ProjectedView,
      session: EditorSession,
      profile: DocumentProfile,
      host: dom.Element
  ): DocumentLabels =
    val labels = new DocumentLabels(view, session, profile, host)
    labels.attach()
    labels

  /** The custom property that holds a label's width. */
  val WidthProperty: String = "--ember-label-width"

  private val Owner = "data-ember-labels"

  /** The rule that draws a label: no indent of its own, the paragraph's font, never selected. */
  val rules: String =
    s"[${DocumentSemantics.LabelAttribute}]::before{" +
      s"content:attr(${DocumentSemantics.LabelAttribute});display:inline-block;" +
      s"min-width:var($WidthProperty,0);text-indent:0;white-space:pre;" +
      "user-select:none;-webkit-user-select:none}" +
      // The name of a foreign object of an imported file, inside its frame.
      s"[${ForeignObjects.LabelAttribute}]::before{content:attr(${ForeignObjects.LabelAttribute});" +
      "font-size:0.85em;user-select:none;-webkit-user-select:none}"

  // One style element per page, written by the first editor and left there: it draws nothing
  // where no block has a label.
  private def install(host: dom.Element): Unit =
    Option(host.ownerDocument).foreach { page =>
      if page.querySelector(s"style[$Owner]") == null then
        Option(page.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
          val created = page.createElement("style")
          created.setAttribute(Owner, "")
          created.textContent = rules
          head.appendChild(created): Unit
        }
    }

  /** The width a label takes: the hanging indent where a tab follows it, otherwise its own. */
  def width(label: NumberLabel, format: ResolvedBlockFormat): String =
    val hanging = -format.firstLineIndent
    if label.suffix != LevelSuffix.Tab || !format.firstLineIndent.isNegative then ""
    else hanging.pointsText + "pt"
