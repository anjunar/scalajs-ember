package ember.editor.ribbon

/** Which tabs are in the strip and which is selected, as contexts come and go (docs/RIBBON-PLAN.md,
  * 6.2): the fixed tabs never move, a contextual tab stands after them while its context holds.
  *
  * @param selected
  *   the id of the selected tab
  * @param active
  *   the ids of the contexts that hold
  * @param before
  *   the tabs selected before, the last one first: when a selected tab goes, the last of them that
  *   is still there is selected
  */
final case class TabSelection(
    selected: String,
    active: Set[String] = Set.empty,
    before: Vector[String] = Vector.empty
)

object RibbonContexts:

  /** How many earlier tabs are remembered. */
  private val Remembered = 8

  /** The tabs in the strip, in order. */
  def strip(tabs: Vector[ResolvedTab], active: Set[String]): Vector[ResolvedTab] =
    tabs.filter(tab => tab.context.forall(context => active(context.id)))

  /** The user, or a context, selects a tab that is in the strip. */
  def select(
      tabs: Vector[ResolvedTab],
      state: TabSelection,
      id: String
  ): TabSelection =
    if id == state.selected || !strip(tabs, state.active).exists(_.id == id) then state
    else
      state.copy(
        selected = id,
        before = (state.selected +: state.before.filterNot(_ == state.selected)).take(Remembered)
      )

  /** The contexts that hold now.
    *
    * @return
    *   the selection after it, and the tabs that appeared, for a screen reader to hear of once
    */
  def update(
      tabs: Vector[ResolvedTab],
      state: TabSelection,
      holds: Set[String]
  ): (TabSelection, Vector[ResolvedTab]) =
    if holds == state.active && strip(tabs, holds).exists(_.id == state.selected) then
      (state, Vector.empty)
    else
      val now      = state.copy(active = holds)
      val appeared = tabs.filter(tab =>
        tab.context.exists(context => holds(context.id) && !state.active(context.id))
      )
      val there = strip(tabs, holds).map(_.id)
      // A selected tab that goes gives way to the last one before it that is still there.
      val kept =
        if there.contains(now.selected) then now
        else
          now.copy(
            selected = now.before.find(there.contains).orElse(there.headOption).getOrElse(""),
            before = now.before.dropWhile(!there.contains(_)).drop(1)
          )
      val entered = appeared.findLast(_.context.exists(_.select == ContextSelect.OnEnter))
      (entered.fold(kept)(tab => select(tabs, kept, tab.id)), appeared)

  /** The object of a context was activated, by a double click: its tab is selected if it waits for
    * that.
    */
  def activate(tabs: Vector[ResolvedTab], state: TabSelection, context: String): TabSelection =
    tabs
      .find(
        _.context.exists(found => found.id == context && found.select == ContextSelect.OnActivate)
      )
      .fold(state)(tab => select(tabs, state, tab.id))
