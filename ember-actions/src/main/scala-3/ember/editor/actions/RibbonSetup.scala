package ember.editor.actions

import ember.editor.ribbon.*
import ember.editor.toolbar.ToolbarGroup

/** From an editor's parts to the ribbon both renderers draw (docs/RIBBON-PLAN.md, 16.1): the items
  * of the toolbar's groups and of every addition, the definition merged from the fragments in their
  * order, its controls bound to the items. All of it is headless; a renderer measures and draws.
  */
object RibbonSetup:

  /** The ribbon of an editor.
    *
    * @param groups
    *   the toolbar's groups as the editor builds them, whose every item the ribbon shows
    * @param additions
    *   the editor's additions in use; those that are [[RibbonAddition]]s place their items
    * @param mac
    *   whether shortcuts are written as on a Mac
    */
  def model(
      parts: EditorParts,
      groups: Vector[ToolbarGroup],
      additions: Vector[EditorAddition],
      options: RibbonOptions,
      mac: Boolean = false
  ): RibbonModel =
    val modules = options.base +: additions.collect { case addition: RibbonAddition => addition }
    // The application's words, then each module's, then the ribbon's own.
    val text = RibbonText.over(
      modules.foldLeft(parts.text)((known, module) =>
        known.orElse(module.ribbonTexts(parts.text.language))
      )
    )
    val named  = parts.withText(text).withPictures(options.pictures.orElse(parts.pictures))
    val merged = RibbonMerge.merge(modules.map(_.ribbon(named)) ++ options.fragments)
    val ribbon = options.customize(merged.ribbon)
    val bound  = RibbonResolver.resolve(
      ribbon,
      groups,
      modules.flatMap(_.ribbonItems(named)),
      Option.when(options.moreTab)(text("ribbon-more")),
      RibbonText.written(text),
      RibbonText.named(text),
      merged.reports
    )
    // One starts writing on Home, as in Word, also where a File tab stands before it: an application
    // that remembers another tab says so with its state.
    val remembered = options.state.getOrElse(new RibbonState())
    val state      =
      if remembered.tab.isEmpty && bound.tab(Home).exists(!_.isContextual) then
        remembered.withTab(Some(Home))
      else remembered
    new RibbonModel(
      bound,
      new EditorRibbonWords(text, mac),
      state,
      options.onState,
      options.mode,
      options.density
    )

  private val Home = "home"

/** The ribbon's words out of an [[ActionText]] with [[RibbonText]] beneath it. */
final class EditorRibbonWords(text: ActionText, mac: Boolean) extends RibbonWords:

  def word(key: String): String = text(key)

  def tip(id: String): Option[String] = RibbonText.tip(text, id)

  def shortcut(id: String): Option[String] =
    ShortcutHints
      .chord(id)
      .map(ShortcutHints.show(_, text, mac))
      .orElse(ShortcutHints.ribbonChord(id).map(ShortcutHints.show(_, text, mac = false)))

  def ariaShortcut(id: String): Option[String] =
    ShortcutHints
      .chord(id)
      .map(ShortcutHints.aria(_, mac))
      .orElse(ShortcutHints.ribbonChord(id).map(ShortcutHints.aria(_, mac = false)))

  def keyTips(tab: String): Map[String, String] =
    RibbonText.fixedTips
      .getOrElse(tab, Vector.empty)
      .flatMap { id =>
        val key = s"keytip.$tab.$id"
        Some(text(key)).filter(_ != key).map(id -> _)
      }
      .toMap
