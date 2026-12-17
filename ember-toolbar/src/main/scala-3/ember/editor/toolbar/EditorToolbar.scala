package ember.editor.toolbar

import ember.editor.core.*
import ember.editor.browser.*
import ember.editor.input.WriteIntent
import org.scalajs.dom
import com.anjunar.scalaee.ui.component.{AbstractComponent, Runtime}
import com.anjunar.scalaee.ui.browser.DomNodes
import com.anjunar.scalaee.ui.html.TextComponent
import com.anjunar.scalaee.property.{Subscription, Property}
import scala.scalajs.js
import com.anjunar.scalaee.ui.browser.Rendering
import com.anjunar.scalaee.ui.html.ElementComponent

/** Composable toolbar with one Tab stop, arrow navigation and native button activation.
  *
  * With `groups` set, this renders a ribbon: each group becomes a labelled section with its own
  * disclosure caption. Below `RibbonMobileQuery`, sections collapse and exactly one stays open at a
  * time -- above it, every section stays visibly open and the caption is inert. The mobile
  * threshold and the open/closed state live entirely in this component; the host page only needs to
  * give it room to lay out in.
  */
final class EditorToolbar(
    session: EditorSession,
    selection: SelectionPort,
    actions: Vector[ToolbarAction],
    name: String = "Text bearbeiten",
    groups: Vector[ToolbarGroup] = Vector.empty,
    // Lets a caller distinguish an instance for its own CSS, e.g. FloatingToolbar's positioning.
    extraClasses: Vector[String] = Vector.empty
) extends ElementComponent:
  import EditorToolbar.RibbonMobileQuery
  val tagName         = "div"
  private val message = Property("")
  private var buttons = Vector.empty[CommandButton]
  private var current = 0
  // Parallel to `buttons`: the owning ribbon group's index, or -1 outside ribbon mode.
  private var buttonGroup     = Vector.empty[Int]
  private var ribbonSections  = Vector.empty[(ElementComponent, ElementComponent)]
  private var ribbonMobile    = false
  private var ribbonOpenGroup = 0
  private var fields          = Vector.empty[ToolbarField]
  private var dialog          = Option.empty[FormDialog]

  /** The open dialog of a [[ToolbarDialog]] item, if one is open. */
  def openDialog: Option[FormDialog] = dialog

  // Back to the editor, at the selection the session holds: after a value was set or a list entry
  // picked, as Word goes back to the document.
  private def backToEditor(): Unit =
    if !session.isDisposed then
      selection.scope.focus()
      selection.write(session.selection, WriteIntent.Explicit): Unit

  // Each refresh asks every button and field for its state once; the states of a choice's buttons are
  // one state, read once in a refresh (WL5.6). Outside a refresh it is read whenever asked.
  private var refreshing = false
  private var round      = 0

  private def perRefresh[A](read: () => A): () => A =
    var seen            = -1
    var kept: Option[A] = None
    () =>
      if !refreshing then read()
      else
        if seen != round || kept.isEmpty then
          kept = Some(read())
          seen = round
        kept.get

  // A choice whose options all have icons: one button per option, pressed where it is the current
  // value.
  private def choiceButtons[A](choice: ToolbarChoice[A]): Vector[ToolbarAction] =
    val stateOf = perRefresh(choice.state)
    choice.options.map { option =>
      ToolbarAction(
        s"${choice.id}:${option.label}",
        option.label,
        () =>
          val state = stateOf()
          CommandState(state.enabled, Some(state.current.contains(option.value).toString))
        ,
        () => choice.choose(option.value),
        icon = option.icon
      )
    }

  /** Opens the dialog of the [[ToolbarDialog]] item `id`, as its button does: for a key such as
    * Ctrl+H. Refused while the item is disabled.
    */
  def showDialog(id: String): Either[EditorError, Unit] =
    groups.iterator.flatMap(_.items).collectFirst {
      case item: ToolbarDialog if item.id == id => item
    } match
      case None                                => Left(ToolbarFailure(id))
      case Some(item) if !item.state().enabled => Left(ToolbarFailure(id))
      case Some(item)                          => item.form().map(open)

  // A dialog item: a button that opens its form.
  private def opener(item: ToolbarDialog): ToolbarAction =
    ToolbarAction(item.id, item.label, item.state, () => item.form().map(open), icon = item.icon)

  private def open(form: DialogForm): Unit =
    dialog.foreach(_.close())
    val wasEditor = selection.scope.focusWithin
    val previous  = DomNodes
      .option(host)
      .flatMap(node => Option(node.ownerDocument.asInstanceOf[dom.HTMLDocument].activeElement))
      .map(_.asInstanceOf[dom.HTMLElement])
    lazy val opened: FormDialog = new FormDialog(
      form,
      () =>
        dialog = None
        DomNodes.option(opened.host).foreach(_.asInstanceOf[js.Dynamic].close())
        Runtime.unmount(opened)
        refresh()
        if wasEditor then backToEditor() else previous.filter(_.isConnected).foreach(_.focus())
    )
    Runtime.mount(opened, this)
    dialog = Some(opened)
    opened.show()

  private def fieldOf(item: ToolbarItem): Option[ToolbarField] = item match
    case value: ToolbarValue[?] if value.kind == ValueKind.Color => Some(colorList(value))
    case value: ToolbarValue[?]                                  =>
      Some(new ValueBox(value, announce, () => backToEditor()))
    case choice: ToolbarChoice[?]   => Some(choiceList(choice))
    case gallery: ToolbarGallery[?] => Some(galleryList(gallery))
    case _                          => None

  private def colorList[A](value: ToolbarValue[A]): ToolbarField =
    new ListBox(
      value.id,
      value.label,
      "color",
      () =>
        value.suggestions().map { color =>
          val shown = value.show(color)
          ListBox.Entry(
            shown,
            ToolbarField.hex(shown).map(ToolbarField.swatchStyle)
          )
        },
      () =>
        val state = value.state()
        (state.enabled, state.current.map(value.suggestions().indexOf).filter(_ >= 0))
      ,
      index => value.set(value.suggestions()(index)),
      announce,
      () => backToEditor()
    )

  private def choiceList[A](choice: ToolbarChoice[A]): ToolbarField =
    new ListBox(
      choice.id,
      choice.label,
      "choice",
      () => choice.options.map(option => ListBox.Entry(option.label)),
      () =>
        val state = choice.state()
        (
          state.enabled,
          state.current.map(current => choice.options.indexWhere(_.value == current)).filter(_ >= 0)
        )
      ,
      index => choice.choose(choice.options(index).value),
      announce,
      () => backToEditor()
    )

  private def galleryList[A](gallery: ToolbarGallery[A]): ToolbarField =
    // The entries drawn from the gallery's, made again only when it gives other ones.
    var from  = Vector.empty[GalleryEntry[A]]
    var drawn = Vector.empty[ListBox.Entry]
    new ListBox(
      gallery.id,
      gallery.label,
      "gallery",
      () =>
        val entries = gallery.entries()
        if !(entries eq from) then
          drawn = entries.map(entry =>
            ListBox.Entry(entry.label, Some(ToolbarField.previewStyle(entry.preview)))
          )
          from = entries
        drawn
      ,
      () =>
        val state = gallery.state()
        (
          state.enabled,
          state.current
            .map(current => gallery.entries().indexWhere(_.value == current))
            .filter(_ >= 0)
        )
      ,
      index => gallery.choose(gallery.entries()(index).value),
      announce,
      () => backToEditor()
    )

  def announce(text: String): Unit = message.set(text)

  private def isVisible(index: Int): Boolean =
    buttonGroup.lift(index) match
      case Some(group) if group >= 0 => !ribbonMobile || group == ribbonOpenGroup
      case _                         => true

  private def applyRibbonCollapse(): Unit =
    ribbonSections.zipWithIndex.foreach { case ((caption, controls), index) =>
      val expanded = !ribbonMobile || index == ribbonOpenGroup
      if expanded then controls.removeAttribute("hidden") else controls.setAttribute("hidden", "")
      caption.setAttribute("aria-expanded", expanded.toString)
    }

  override def compose(): Unit =
    setAttribute("role", "toolbar")
    setAttribute("aria-label", name)
    addClass("ember-toolbar")
    extraClasses.foreach(addClass)
    def mountButton(
        action: ToolbarAction,
        owner: AbstractComponent,
        groupIndex: Int = -1,
        command: Option[String] = None,
        value: Option[String] = None
    ): Unit =
      val button = new CommandButton(action)
      Runtime.mount(button, owner)
      button.buttonType("button")
      action.icon match
        case Some(iconName) =>
          button.label(iconName)
          button.addClass("material-icons")
          button.addClass("ember-toolbar__icon")
        case None =>
          button.label(action.shortLabel.getOrElse(action.label))
      button.setAttribute("aria-label", action.label)
      button.setAttribute("title", action.label)
      button.setAttribute("data-command", command.getOrElse(action.id))
      value.foreach(button.setAttribute("data-value", _))
      button.onHandler("mousedown") { event =>
        val mouse = event.raw.asInstanceOf[dom.MouseEvent]
        // Only a primary mouse press from the editor preserves its focus. Keyboard and
        // touch activation keep their native focus semantics.
        if mouse.button == 0 && selection.scope.focusWithin then
          selection.importNative(): Unit
          event.preventDefault()
      }
      button.onClickHandler { _ =>
        val focused = selection.scope.focusWithin
        if focused then selection.importNative(): Unit
        if action.state().enabled && !session.isDisposed then
          action.activate().fold(error => announce(error.message), _ => announce(""))
          // A command may have moved the caret, into a new note or a header: the editor that kept
          // the focus shows it where the session has it, as Word does (WL6).
          if focused && selection.scope.focusWithin && !session.isDisposed then
            selection.write(session.selection, WriteIntent.Explicit): Unit
        refresh()
      }
      button.onHandler("focus") { _ =>
        current = buttons.indexOf(button)
        updateTabStops()
      }
      button.onHandler("keydown") { event =>
        val key = event.raw.asInstanceOf[dom.KeyboardEvent]
        if !key.altKey && !key.ctrlKey && !key.metaKey then
          val enabled = buttons.indices.filter(i => !buttons(i).disabled && isVisible(i)).toVector
          if enabled.nonEmpty then
            val position    = enabled.indexOf(buttons.indexOf(button))
            val destination = key.key match
              case "ArrowRight" => Some(enabled((position + 1) % enabled.size))
              case "ArrowLeft"  => Some(enabled((position - 1 + enabled.size) % enabled.size))
              case "Home"       => Some(enabled.head)
              case "End"        => Some(enabled.last)
              case _            => None
            destination.foreach { index =>
              event.preventDefault()
              current = index
              updateTabStops()
              DomNodes
                .option(buttons(index).host)
                .foreach(_.asInstanceOf[dom.HTMLElement].focus())
            }
      }
      buttons :+= button
      buttonGroup :+= groupIndex
    def mountItem(item: ToolbarItem, owner: AbstractComponent, groupIndex: Int): Unit =
      item match
        case action: ToolbarAction => mountButton(action, owner, groupIndex)
        case choice: ToolbarChoice[?] if choice.options.forall(_.icon.nonEmpty) =>
          choiceButtons(choice).zipWithIndex.foreach { (action, index) =>
            mountButton(action, owner, groupIndex, Some(choice.id), Some(index.toString))
          }
        case dialog: ToolbarDialog => mountButton(opener(dialog), owner, groupIndex)
        case other                 =>
          fieldOf(other).foreach { field =>
            Runtime.mount(field.component, owner)
            fields :+= field
          }
    if groups.isEmpty then actions.foreach(mountButton(_, this))
    else
      addClass("ember-toolbar--ribbon")
      val visibleGroups = groups.filter(_.items.nonEmpty)
      visibleGroups.zipWithIndex.foreach { (group, groupIndex) =>
        val section = new ElementComponent:
          val tagName                  = "div"
          override def compose(): Unit =
            addClass("ember-ribbon-group")
            setAttribute("role", "group")
            setAttribute("aria-label", group.label)
            val caption = new ElementComponent:
              val tagName                  = "button"
              override def compose(): Unit =
                addClass("ember-ribbon-group__caption")
                setAttribute("type", "button")
                setAttribute("aria-expanded", "true")
                Runtime.mount(new TextComponent(group.label), this)
                val chevron = new ElementComponent:
                  val tagName                  = "span"
                  override def compose(): Unit =
                    addClass("material-icons")
                    addClass("ember-ribbon-group__chevron")
                    setAttribute("aria-hidden", "true")
                    Runtime.mount(new TextComponent("expand_more"), this)
                Runtime.mount(chevron, this)
                // Only a live disclosure below RibbonMobileQuery; a no-op above it, where every
                // section stays open (see `applyRibbonCollapse`).
                onHandler("click") { _ =>
                  if ribbonMobile && ribbonOpenGroup != groupIndex then
                    ribbonOpenGroup = groupIndex
                    applyRibbonCollapse()
                }
            Runtime.mount(caption, this)
            val controls = new ElementComponent:
              val tagName                  = "div"
              override def compose(): Unit =
                addClass("ember-ribbon-group__controls")
                group.items.foreach(mountItem(_, this, groupIndex))
            Runtime.mount(controls, this)
            ribbonSections :+= (caption -> controls)
        Runtime.mount(section, this)
      }
      // SSR has no window/matchMedia; it renders the desktop-open markup, and a real browser
      // corrects it to the actual viewport once mounted (during hydration or a fresh mount).
      if Rendering.isBrowser(using this) then
        val media = dom.window.matchMedia(RibbonMobileQuery)
        ribbonMobile = media.matches
        val onRibbonMediaChange: js.Function1[dom.Event, Unit] = _ =>
          ribbonMobile = media.matches
          applyRibbonCollapse()
        media.addEventListener("change", onRibbonMediaChange)
        own(Subscription.onClose(media.removeEventListener("change", onRibbonMediaChange)))
      applyRibbonCollapse()
    val status = new ElementComponent:
      val tagName                  = "span"
      override def compose(): Unit =
        setAttribute("role", "status")
        setAttribute("aria-live", "polite")
        setAttribute("aria-atomic", "true")
        addClass("ember-toolbar-status")
        Runtime.mount(TextComponent.bind(message), this)
    Runtime.mount(status, this)
    val listener = session.onCommit(_ => refresh())
    own(Subscription.onClose(listener.dispose()))
    refresh()

  /** Call after application-owned mode/availability changes as well as session commits. */
  def refresh(): Unit =
    round += 1
    refreshing = true
    try
      buttons.foreach(_.refresh())
      fields.foreach(_.refresh())
    finally refreshing = false
    if !buttons.indices.contains(current) || buttons(current).disabled || !isVisible(current) then
      current = buttons.indices.find(i => !buttons(i).disabled && isVisible(i)).getOrElse(-1)
    updateTabStops()

  private def updateTabStops(): Unit =
    buttons.zipWithIndex.foreach { (button, index) =>
      val wanted = if index == current && !button.disabled then "0" else "-1"
      if !button.attribute("tabindex").contains(wanted) then button.setAttribute("tabindex", wanted)
    }

object EditorToolbar:
  /** Below this width, ribbon sections collapse to one open at a time. */
  private val RibbonMobileQuery = "(max-width: 640px)"
