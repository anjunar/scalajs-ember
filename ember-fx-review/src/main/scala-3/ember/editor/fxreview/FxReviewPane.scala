package ember.editor.fxreview

import ember.editor.core.*
import ember.editor.review.{ChangeEntry, ThreadEntry}
import ember.editor.reviewactions.ReviewPane
import javafx.geometry.Insets
import javafx.scene.control.{Button, Label, ScrollPane, TextField}
import javafx.scene.layout.{FlowPane, VBox}

/** The reviewing pane on JavaFX (docs/WORD-LEVEL-PLAN.md, 5.9; WL8, D-WL202), the twin of
  * `BrowserReviewPane`: the changes and the comment threads of [[ReviewPane]], each with its
  * buttons, drawn again after the document changed while it is visible.
  *
  * @param refreshed
  *   called after an action of the pane ran, for the toolbar to show the new state
  */
final class FxReviewPane(pane: ReviewPane, refreshed: () => Unit):

  private val text    = pane.text
  private val entries = new VBox(6.0)
  entries.setPadding(new Insets(6.0))
  entries.getStyleClass.add("ember-review-pane__entries")

  /** The pane's node: a scrolling column. */
  val node: ScrollPane = new ScrollPane(entries)
  node.setFitToWidth(true)
  node.setPrefWidth(280.0)
  node.setMinWidth(200.0)
  node.getStyleClass.add("ember-review-pane")
  node.setAccessibleText(text("reviewing-pane"))

  private var shown    = false
  private var message  = ""
  private val changing = pane.onChange(() => if shown then draw())

  /** Whether the pane is shown. */
  def visible: Boolean = shown

  def visible_=(on: Boolean): Unit =
    shown = on
    if on then draw()

  /** Stops following the document. */
  def dispose(): Unit = changing.dispose()

  /** The labels of the pane's entries as drawn, in order: for tests. */
  def labels: Vector[String] =
    import scala.jdk.CollectionConverters.*
    def walk(node: javafx.scene.Node): Vector[String] = node match
      case label: Label                => Vector(label.getText)
      case parent: javafx.scene.Parent =>
        parent.getChildrenUnmodifiable.asScala.toVector.flatMap(walk)
      case _ => Vector.empty
    walk(entries)

  /** The pane's buttons with their labels: for tests. */
  def buttons: Vector[Button] =
    import scala.jdk.CollectionConverters.*
    def walk(node: javafx.scene.Node): Vector[Button] = node match
      case button: Button              => Vector(button)
      case parent: javafx.scene.Parent =>
        parent.getChildrenUnmodifiable.asScala.toVector.flatMap(walk)
      case _ => Vector.empty
    walk(entries)

  // -----------------------------------------------------------------------------------------

  private def run(action: => Either[EditorError, Unit]): Unit =
    message = action.fold(_.message, _ => "")
    draw()
    refreshed()

  private def label(content: String, style: String): Label =
    val created = new Label(content)
    created.setWrapText(true)
    created.getStyleClass.add(style)
    created

  private def button(content: String, action: => Either[EditorError, Unit]): Button =
    val created = new Button(content)
    created.setOnAction(_ => run(action))
    created

  private def draw(): Unit =
    entries.getChildren.clear()
    val overview = pane.overview
    if message.nonEmpty then entries.getChildren.add(label(message, "ember-review-pane__message"))
    if overview.isEmpty then
      entries.getChildren.add(label(text("no-changes"), "ember-review-pane__empty"))
    else
      if overview.changes.nonEmpty then
        entries.getChildren.add(
          label(s"${text("changes")} (${overview.changes.size})", "ember-review-pane__heading")
        )
        overview.changes.foreach(entry => entries.getChildren.add(change(entry)))
      if overview.threads.nonEmpty then
        entries.getChildren.add(
          label(s"${text("comments")} (${overview.threads.size})", "ember-review-pane__heading")
        )
        overview.threads.foreach(entry => entries.getChildren.add(thread(entry)))

  private def change(entry: ChangeEntry): VBox =
    val item = new VBox(2.0)
    item.getStyleClass.add("ember-review-pane__change")
    item.getChildren.addAll(
      label(pane.byline(entry.change.author, entry.change.at), "ember-review-pane__byline"),
      label(pane.describe(entry), "ember-review-pane__kind")
    )
    if entry.text.nonEmpty then
      item.getChildren.add(label(s"“${entry.text}”", "ember-review-pane__quote"))
    val actions = new FlowPane(4.0, 4.0)
    actions.getChildren.addAll(
      button(text("go-to"), pane.goTo(entry)),
      button(text("accept"), pane.accept(entry)),
      button(text("reject"), pane.reject(entry))
    )
    item.getChildren.add(actions)
    item

  private def thread(entry: ThreadEntry): VBox =
    val item = new VBox(2.0)
    item.getStyleClass.add("ember-review-pane__thread")
    if entry.quoted.nonEmpty then
      item.getChildren.add(label(s"“${entry.quoted}”", "ember-review-pane__quote"))
    entry.comments.foreach { comment =>
      item.getChildren.addAll(
        label(pane.byline(comment.author, comment.at), "ember-review-pane__byline"),
        label(comment.text, "ember-review-pane__text")
      )
    }
    if entry.resolved then item.getChildren.add(label(text("resolved"), "ember-review-pane__kind"))
    val reply = new TextField()
    reply.setPromptText(text("reply-text"))
    reply.setAccessibleText(text("reply-text"))
    reply.getStyleClass.add("ember-review-pane__reply")
    val actions = new FlowPane(4.0, 4.0)
    actions.getChildren.add(button(text("reply"), pane.reply(entry, reply.getText)))
    if entry.range.isDefined then actions.getChildren.add(button(text("go-to"), pane.goTo(entry)))
    actions.getChildren.addAll(
      if entry.resolved then button(text("reopen"), pane.resolve(entry, resolved = false))
      else button(text("resolve"), pane.resolve(entry, resolved = true)),
      button(text("delete-thread"), pane.delete(entry))
    )
    item.getChildren.addAll(reply, actions)
    item
