package ember.editor.page

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.field.TocEntries
import ember.editor.note.{NoteIndex, NoteLabels, NoteValue}
import ember.editor.ui.{ContainerElement, DocumentView}
import com.anjunar.scalaee.ui.component.Runtime

import scala.collection.mutable

/** The notes after the body in the continuous view (docs/WORD-LEVEL-PLAN.md, 5.2.1; WL6): each
  * note's text, numbered, under a short line, edited there as the body is. The twin of
  * `FxFlowRoot`.
  *
  * Each note is a story of the view ([[DocumentView.mountStory]]): its blocks follow every commit
  * through the view's projection, and the input finds them as it finds the body's. The list follows
  * the notes' order after each commit, before the selection is written, so that a note just made
  * has its place when the caret goes into it. A table of contents is brought up to date when a
  * heading it may list changed.
  */
private[page] final class FlowNotes(
    view: DocumentView,
    session: EditorSession,
    profile: DocumentProfile,
    labels: NoteLabels = NoteLabels.shared
):

  private val list    = new PageElement("div")
  private val entries = mutable.LinkedHashMap.empty[NodeId, PageElement]
  private var value   = Option.empty[NoteValue]

  /** The notes listed, in the order of their references. */
  def listed: Vector[NodeId] = entries.keys.toVector

  private[page] def attach(): Subscription =
    view.root match
      case null => Subscription.cancelled
      case root =>
        Runtime.mount(list, root): Unit
        list.setAttribute("class", "ember-flow-notes")
        list.setAttribute("data-ember-flow-notes", "")
        sync()
        val following = view.onApplied { commit =>
          sync()
          refreshTocs(commit)
        }
        Subscription { () =>
          following.dispose()
          entries.keys.foreach(view.unmountStory)
          entries.clear()
          if list.isBound && !list.isDisposed then Runtime.unmount(list)
        }

  private def sync(): Unit =
    val now = session.state.fields.get(NoteIndex)
    if !value.exists(known => now.exists(_ eq known)) then
      value = now
      val notes  = now.fold(Vector.empty[NodeId])(found => found.footnotes ++ found.endnotes)
      val wanted = notes.toSet
      entries.filterInPlace { (id, entry) =>
        val keep = wanted(id) && session.document.contains(id)
        if !keep then
          view.unmountStory(id)
          if entry.isBound && !entry.isDisposed then Runtime.unmount(entry)
        keep
      }
      notes.zipWithIndex.foreach { (id, at) =>
        val entry = entries.getOrElseUpdate(
          id, {
            val made = Runtime.mount(new PageElement("div"), list, at)
            made.setAttribute("class", "ember-flow-note")
            view
              .mountStory(id, () => new ContainerElement("div"))
              .foreach(story => Runtime.mount(story, made): Unit)
            made
          }
        )
        if !list.children.lift(at).exists(_ eq entry) then Runtime.move(entry, list, at)
      }
      val ordered = notes.flatMap(id => entries.get(id).map(id -> _))
      entries.clear()
      entries ++= ordered
      if notes.isEmpty then list.setAttribute("hidden", "") else list.removeAttribute("hidden")
    val document = session.document
    entries.foreach { (id, entry) =>
      val label = labels.labelOf(document, id)
      if !entry.attribute(StoryViews.NoteLabel).contains(label) then
        entry.setAttribute(StoryViews.NoteLabel, label)
    }

  // A table of contents shows the headings: a change of one draws it again.
  private def refreshTocs(commit: Commit): Unit =
    val tocs = TocEntries.tocsOf(commit.current.document)
    if tocs.nonEmpty && TocEntries.listedChange(
        commit,
        commit.changes.changedNodes,
        profile.resolver.contextOf
      )
    then view.refresh(tocs)

private[page] object FlowNotes:

  /** Lists the notes after the body of a continuous view and follows its session. */
  def attach(view: DocumentView, session: EditorSession, profile: DocumentProfile): Subscription =
    view.root match
      case null => Subscription.cancelled
      case root =>
        root.hostNodeOption
          .flatMap(com.anjunar.scalaee.ui.browser.DomNodes.option)
          .collect { case element: org.scalajs.dom.Element => element }
          .foreach(StoryViews.install)
        new FlowNotes(view, session, profile).attach()
