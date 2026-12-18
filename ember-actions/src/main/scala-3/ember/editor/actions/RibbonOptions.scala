package ember.editor.actions

import ember.editor.ribbon.*
import ember.editor.toolbar.IconSet

/** How an application wants its ribbon (docs/RIBBON-PLAN.md, 16.2): one value for both platforms,
  * which each platform's ribbon addition takes. A final class with `with…` methods, so that it can
  * gain members in 3.x (D-RB4).
  *
  * @param mode
  *   classic or the single line. By default the user chooses in the ribbon's own menu, and where
  *   they did not the width does: classic from 960 px of the ribbon's own container, the single
  *   line below. A ribbon of one tab is the single line whatever is asked for.
  * @param density
  *   for a mouse or for fingers; by the pointer by default, in the browser. JavaFX cannot tell a
  *   screen for fingers from one that has a mouse as well, and takes `Auto` for a mouse.
  * @param base
  *   the definition to start from: [[DocumentRibbon.word]], [[DocumentRibbon.mail]], or an
  *   application's own
  * @param fragments
  *   more to merge after the additions': an application's tab
  * @param customize
  *   a change of the merged ribbon: the whole customisation API
  * @param icons
  *   the drawings; `EmberIcons` of `ember-icons` is the set that ships. Without one a browser shows
  *   an icon font's ligatures and JavaFX the labels.
  * @param state
  *   what the ribbon remembers from before
  * @param onState
  *   called with what it remembers after each change, for an application that stores it
  * @param keyTips
  *   whether the ribbon answers the keys of key tips
  * @param moreTab
  *   whether items no control places stand on a tab "More"
  * @param theme
  *   the browser's light or dark colours; JavaFX takes its colours from the scene
  * @param pictures
  *   where a picture file goes the user chose
  */
final class RibbonOptions private (
    val mode: RibbonMode,
    val density: RibbonDensity,
    val base: RibbonAddition,
    val fragments: Vector[RibbonFragment],
    val customize: Ribbon => Ribbon,
    val icons: IconSet,
    val state: Option[RibbonState],
    val onState: RibbonState => Unit,
    val keyTips: Boolean,
    val moreTab: Boolean,
    val theme: RibbonTheme,
    val pictures: Option[PictureStore]
):

  private def copy(
      mode: RibbonMode = mode,
      density: RibbonDensity = density,
      base: RibbonAddition = base,
      fragments: Vector[RibbonFragment] = fragments,
      customize: Ribbon => Ribbon = customize,
      icons: IconSet = icons,
      state: Option[RibbonState] = state,
      onState: RibbonState => Unit = onState,
      keyTips: Boolean = keyTips,
      moreTab: Boolean = moreTab,
      theme: RibbonTheme = theme,
      pictures: Option[PictureStore] = pictures
  ): RibbonOptions = new RibbonOptions(
    mode,
    density,
    base,
    fragments,
    customize,
    icons,
    state,
    onState,
    keyTips,
    moreTab,
    theme,
    pictures
  )

  def withMode(mode: RibbonMode): RibbonOptions                = copy(mode = mode)
  def withDensity(density: RibbonDensity): RibbonOptions       = copy(density = density)
  def withBase(base: RibbonAddition): RibbonOptions            = copy(base = base)
  def withFragments(fragments: RibbonFragment*): RibbonOptions =
    copy(fragments = fragments.toVector)
  def withCustomize(change: Ribbon => Ribbon): RibbonOptions    = copy(customize = change)
  def withIcons(icons: IconSet): RibbonOptions                  = copy(icons = icons)
  def withState(state: RibbonState): RibbonOptions              = copy(state = Some(state))
  def withOnState(listener: RibbonState => Unit): RibbonOptions = copy(onState = listener)
  def withKeyTips(on: Boolean): RibbonOptions                   = copy(keyTips = on)
  def withMoreTab(on: Boolean): RibbonOptions                   = copy(moreTab = on)
  def withTheme(theme: RibbonTheme): RibbonOptions              = copy(theme = theme)
  def withPictures(store: PictureStore): RibbonOptions          = copy(pictures = Some(store))

object RibbonOptions:

  /** The Word profile's ribbon with every default. */
  def apply(): RibbonOptions = new RibbonOptions(
    RibbonMode.Auto,
    RibbonDensity.Auto,
    DocumentRibbon.word,
    Vector.empty,
    identity,
    IconSet.empty,
    None,
    _ => (),
    keyTips = true,
    moreTab = true,
    RibbonTheme.Light,
    None
  )
