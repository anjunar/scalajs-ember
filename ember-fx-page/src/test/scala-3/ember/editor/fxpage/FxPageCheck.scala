package ember.editor.fxpage

import ember.editor.core.*
import ember.editor.fx.*
import ember.editor.fxdocument.FxDocumentViews
import ember.editor.layout.{Fragment, PageLayout}

import scala.jdk.CollectionConverters.*

/** The soundness checks of the page view, after spike S-WL3's: each split paragraph's flows show
  * the same text and break the same lines; each page shows the boxes the composer placed; no
  * fragment reaches below its page's body; and the pages equal those of a fresh layout of the same
  * document, made by a second view in a scene of its own that has seen nothing of how the document
  * came about (F-WL3-8).
  */
object FxPageCheck:

  /** The first thing that is not sound, or `None`. */
  def problems(editor: FxPageEditor): Option[String] =
    flows(editor).orElse(pages(editor)).orElse(fresh(editor))

  /** Every part of a split block shows the block's content, laid out alike, and stands on a page:
    * the blocks of the body and those in lists and tables.
    */
  def flows(editor: FxPageEditor): Option[String] =
    editor.view.textBlocks.iterator
      .flatMap(editor.view.textBlock)
      .filter(_.fragments.length > 1)
      .map { block =>
        val main  = shown(block.flow)
        val lines = block.fragments.head.allLines
        block.fragments.iterator
          .drop(1)
          .map { fragment =>
            val own = fragment.allLines
            if !onPage(fragment.node) then
              Some(s"${block.nodeId.value} part ${fragment.index} stands on no page")
            else if shown(fragment.flow) != main then
              Some(s"${block.nodeId.value} part ${fragment.index}: other text than the first part")
            else if own.map(l => (l.start, l.end)) != lines.map(l => (l.start, l.end)) then
              Some(s"${block.nodeId.value} part ${fragment.index}: other line breaks")
            else if own
                .zip(lines)
                .exists((a, b) =>
                  math.abs(a.top - b.top) > 0.01 || math.abs(a.bottom - b.bottom) > 0.01
                )
            then Some(s"${block.nodeId.value} part ${fragment.index}: other line bounds")
            else None
          }
          .collectFirst { case Some(problem) => problem }
      }
      .collectFirst { case Some(problem) => problem }

  /** Whether a node is in a page box, in the scene. */
  def onPage(node: javafx.scene.Node): Boolean =
    var current = node
    while current != null && !current.isInstanceOf[FxFragmentBox] do current = current.getParent
    current != null && current.getScene != null

  /** Each page shows the composer's fragments, none below its body. */
  def pages(editor: FxPageEditor): Option[String] =
    val column = editor.column
    column.layout.pages.zipWithIndex.iterator
      .map { (page, index) =>
        val boxes = column.page(index).shown
        val body  = page.geometry.bodyHeight
        if boxes.map(b => (b.block, b.part)) != page.fragments.map(f => (f.block, f.part)) then
          Some(s"page ${index + 1} shows other boxes than the composer placed")
        else
          page.regions
            .flatMap(region => region.fragments.map(f => (f, f.bottom)))
            .collectFirst {
              case (f, bottom) if bottom > body + 0.5 && f.to.isDefined =>
                s"page ${index + 1}: ${f.block.value} ends at $bottom, below the body ($body)"
            }
      }
      .collectFirst { case Some(problem) => problem }

  /** The pages equal a fresh layout of the same document. */
  def fresh(editor: FxPageEditor): Option[String] =
    compare(editor.column.layout, freshLayout(editor))

  /** The pages a second view composes for the editor's document, from nothing. */
  def freshLayout(editor: FxPageEditor): PageLayout =
    val document = editor.session.document
    val resolved =
      ExtensionResolver.resolve(
        FxPageEditor.extensions(editor.profile, NodeIdGenerator.sequential("fresh"))
      ) match
        case Right(value) => value
        case Left(errors) => sys.error(errors.map(_.render).mkString("; "))
    // The document again, against this resolution's schema.
    val copy = Document.build(
      resolved.schema,
      document.rootId,
      document.ids.flatMap(document.node).toVector,
      document.headId
    ) match
      case Right(value)     => value
      case Left(violations) => sys.error(violations.map(_.render).mkString("; "))
    val session = EditorSession.create(copy, resolved, resolved.sessionConfig()) match
      case Right(value) => value
      case Left(errors) => sys.error(errors.map(_.render).mkString("; "))
    editor.profile.labels.follow(session)
    val view = FxDocumentView.create(
      session,
      editor.pages.paged(editor.views.support),
      FxDocumentViews.theme,
      // The editor's images, loaded as they are there (F-WL11-2).
      FxViewOptions(cull = false, blink = false, images = editor.view.options.images)
    )
    val column = FxPageViews.column(view).get
    val follow = column.attach(view)
    // In a scene of its own, so that its containers get their CSS and skins as the shown ones do.
    val scene = new javafx.scene.Scene(view.node, 960, 1000)
    var round = 0
    while round == 0 || (column.needsPagination && round < 6) do
      column.paginate()
      view.node.applyCss()
      view.node.layout()
      round += 1
    scene.setRoot(new javafx.scene.Group())
    val layout = column.layout
    follow.dispose()
    view.dispose()
    editor.profile.labels.unfollow(session)
    session.dispose()
    layout

  /** The first difference between two layouts, lengths within half a pixel. */
  def compare(a: PageLayout, b: PageLayout): Option[String] =
    if a.pages.length != b.pages.length then
      Some(s"${a.pages.length} pages, a fresh layout has ${b.pages.length}")
    else
      a.pages.indices.iterator
        .map { index =>
          val (x, y) = (a.pages(index).fragments, b.pages(index).fragments)
          if a.pages(index).number != b.pages(index).number then
            Some(
              s"page ${index + 1}: number ${a.pages(index).number}, fresh ${b.pages(index).number}"
            )
          else if x.length != y.length then
            Some(s"page ${index + 1}: ${x.length} fragments, fresh ${y.length}")
          else
            x.indices.iterator
              .map(i => differs(x(i), y(i)).map(d => s"page ${index + 1}, fragment ${i + 1}: $d"))
              .collectFirst { case Some(problem) => problem }
        }
        .collectFirst { case Some(problem) => problem }

  private def differs(a: Fragment, b: Fragment): Option[String] =
    if a.block != b.block || a.part != b.part then
      Some(s"${a.block.value}/${a.part} against ${b.block.value}/${b.part}")
    else if a.from != b.from || a.to != b.to then
      Some(s"${a.block.value} lines ${a.from}-${a.to} against ${b.from}-${b.to}")
    else if math.abs(a.height - b.height) > 0.5 || math.abs(a.top - b.top) > 0.5 then
      Some(s"${a.block.value} at ${a.top} height ${a.height} against ${b.top} ${b.height}")
    else None

  /** A flow's text as JavaFX shows it: every `Text`, an embedded node as U+FFFC. */
  def shown(flow: javafx.scene.text.TextFlow): String =
    flow.getChildren.asScala.map {
      case text: javafx.scene.text.Text => text.getText
      case _                            => "￼"
    }.mkString
