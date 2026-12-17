package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.field.TocNode
import ember.editor.fx.*
import ember.editor.note.{NoteIndex, NoteValue}
import javafx.collections.ObservableList
import javafx.geometry.Insets
import javafx.scene.Node
import javafx.scene.layout.{Background, BackgroundFill, Region, VBox}

/** The root of the flow view of a document with pages: the body's blocks, then its notes
  * (docs/WORD-LEVEL-PLAN.md, 5.2.1: "the flow view lists notes after the body").
  *
  * Each note is its own story, mounted with the view's projection ([[FxDocumentView.mountStory]]),
  * so that its text is edited where it is listed. The notes follow the document once [[attach]] was
  * called ([[FxPageViews.attachFlow]] does it), as do the tables of contents, which are drawn again
  * after a change of a heading.
  */
final class FxFlowRoot(
    val nodeId: NodeId,
    context: FxViewContext,
    resolver: ember.editor.format.FormatMarkResolver
) extends FxContainerView:

  private val body = new VBox(context.theme.blockSpacing)
  body.setFillWidth(true)

  private val separator = new Region()
  separator.setMinHeight(1)
  separator.setPrefHeight(1)
  separator.setMaxHeight(1)
  separator.setMaxWidth(160)
  separator.setBackground(
    new Background(new BackgroundFill(context.theme.mutedColor, null, null))
  )
  VBox.setMargin(separator, new Insets(context.theme.blockSpacing, 0, 4, 0))

  private val notes = new VBox(2)
  notes.setFillWidth(true)
  notes.getStyleClass.add("ember-fx-notes")

  private val box = new VBox(0, body, notes)
  box.setFillWidth(true)
  box.setPadding(context.theme.padding)

  def node: Node = box

  def children: ObservableList[Node] = body.getChildren

  private var shown: NoteValue = null

  /** The notes listed, in the order of their references. */
  def listed: Vector[NodeId] =
    Option(shown).fold(Vector.empty)(value => value.footnotes ++ value.endnotes)

  /** Lists the notes of a view's document below its body and follows it. */
  def attach(view: FxDocumentView): Subscription =
    shown = null
    list(view)
    val commits = view.session.onCommit { commit =>
      list(view)
      if !commit.changes.documentReplaced && commit.documentChanged then refreshTocs(view, commit)
    }
    Subscription { () =>
      commits.dispose()
      notes.getChildren.clear()
      shown = null
    }

  private def list(view: FxDocumentView): Unit =
    val value = view.session.state.fields.get(NoteIndex).getOrElse(NoteValue.empty)
    if !(value eq shown) then
      shown = value
      val nodes = (value.footnotes ++ value.endnotes).flatMap(view.mountStory).map(_.node)
      notes.getChildren.setAll((if nodes.isEmpty then Vector.empty else separator +: nodes)*)

  // A table of contents shows the headings: a change of one draws it again.
  private def refreshTocs(view: FxDocumentView, commit: Commit): Unit =
    val document = commit.current.document
    val tocs     = FxFlowRoot.tocsOf(document)
    if tocs.nonEmpty then
      val changes = commit.changes
      if FxFlowRoot.listedChange(commit, changes.changedNodes, resolver.contextOf) then
        view.refresh(tocs)

object FxFlowRoot:

  /** The tables of contents among the body's blocks. */
  private[fxpage] def tocsOf(document: DocumentRead): Set[NodeId] =
    document
      .childrenOf(document.rootId)
      .filter(id => document.node(id).exists(_.isInstanceOf[TocNode]))
      .toSet

  /** Whether a commit changed a block that a table of contents may list: a heading, or a paragraph
    * with an outline level, as it was or is now.
    */
  private[fxpage] def listedChange(
      commit: Commit,
      ids: Iterable[NodeId],
      contextOf: DocumentRead => ember.editor.format.FormatContext
  ): Boolean =
    lazy val before = contextOf(commit.previous.document)
    lazy val after  = contextOf(commit.current.document)
    def listed(document: DocumentRead, format: => ember.editor.format.FormatContext, id: NodeId) =
      blockOf(document, id).exists(block =>
        ember.editor.field.TocEntries.levelOf(document, format, block).isDefined
      )
    ids.exists(id =>
      listed(commit.current.document, after, id) || listed(commit.previous.document, before, id)
    )

  // The paragraph or heading a node is in, or is.
  private def blockOf(document: DocumentRead, id: NodeId): Option[NodeId] =
    var current = Option(id)
    var found   = Option.empty[NodeId]
    while found.isEmpty && current.nonEmpty do
      document.node(current.get) match
        case Some(_: ember.editor.richtext.HeadingNode | _: ember.editor.richtext.ParagraphNode) =>
          found = current
        case Some(_) => current = document.parentOf(current.get)
        case None    => current = None
    found
