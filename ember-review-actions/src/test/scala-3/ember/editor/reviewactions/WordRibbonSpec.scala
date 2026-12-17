package ember.editor.reviewactions

import ember.editor.actions.*
import ember.editor.clipboard.ClipboardExtension
import ember.editor.core.*
import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.field.FieldExtension
import ember.editor.history.History
import ember.editor.icons.EmberIcons
import ember.editor.image.MediaUrlPolicy
import ember.editor.note.NoteExtension
import ember.editor.pageactions.*
import ember.editor.review.*
import ember.editor.ribbon.*
import ember.editor.richtext.RichText
import ember.editor.section.SectionExtension
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The whole ribbon of the Word profile, as both demos have it: the base, the page module's four
  * additions, the review's and Compare (docs/RIBBON-PLAN.md, section 6; gate of RB2).
  */
final class WordRibbonSpec extends AnyFunSuite:

  // An editor that can do everything a shell may offer.
  private final class FullShell extends EditorShell:
    private val clip = new ShellClipboard:
      def canPaste: Boolean                       = true
      def cut(): Either[EditorError, Unit]        = Right(())
      def copy(): Either[EditorError, Unit]       = Right(())
      def paste(): Either[EditorError, Unit]      = Right(())
      def pastePlain(): Either[EditorError, Unit] = Right(())
    def clipboard: Option[ShellClipboard]     = Some(clip)
    def canShowPages: Boolean                 = true
    def showsPages: Boolean                   = true
    def showPages(on: Boolean): Boolean       = true
    def zoom: Double                          = 1
    def setZoom(value: Double): Unit          = ()
    def zoomToFit(fit: ZoomFit): Unit         = ()
    def rulerShown: Option[Boolean]           = Some(true)
    def showRuler(on: Boolean): Unit          = ()
    def print: Option[() => Unit]             = Some(() => ())
    def choosePicture: Option[PictureChooser] = Some(new PictureChooser:
      val scheme: String                           = "data"
      def choose(use: PickedPicture => Unit): Unit = ())
    def onPointerSelection(listener: () => Unit): Subscription = Subscription.cancelled
    def focusDocument(): Unit                                  = ()
    def report(error: EditorError): Unit                       = fail(error.render)

  private final class Editor(text: ActionText):
    private val generator = NodeIdGenerator.sequential("g")
    private val profile   = new DocumentProfile(
      additions = Vector(
        ProfileAddition(
          "pages",
          generator =>
            Vector(SectionExtension(generator), NoteExtension(generator), FieldExtension(generator))
        ),
        Review.addition()
      )
    )
    private val history  = new History()
    private val resolved = ExtensionResolver
      .resolve(
        profile.extensions(generator) ++ Vector(new ClipboardExtension(generator), history)
      )
      .fold(errors => fail(errors.map(_.render).mkString("; ")), identity)
    val session: EditorSession = EditorSession
      .create(
        profile
          .emptyDocument(resolved.schema, generator)
          .fold(errors => fail(errors.toString), identity),
        resolved,
        resolved.sessionConfig(errorSink = error => fail(error.render))
      )
      .fold(error => fail(error.toString), identity)

    private val first = session.document.childrenOf(session.document.rootId).head
    session.update(_.select(RangeSelection.caret(Point.childrenBefore(first, 0))): Unit)
    session.dispatch(RichText.InsertText, "Ein Satz hier.").fold(e => fail(e.render), identity)

    val additions: Vector[EditorAddition] = Vector(
      PageActions,
      HeaderFooterActions,
      ReferenceActions,
      MailingsActions,
      new ReviewAddition(),
      new CompareAddition(DocumentVersions.none),
      new ProtectAddition()
    )

    val actions = new DocumentActions(
      session,
      profile.resolver,
      text,
      Some(history),
      () => true,
      Some(new ember.editor.search.FindReplace(session))
    )

    val groups: Vector[ToolbarGroup] =
      actions.groups ++ additions.flatMap(_.groups(session, text, () => true))

    val parts = new EditorParts(
      session,
      actions,
      text,
      () => true,
      new FullShell,
      media = MediaUrlPolicy(schemes = Set("https", "data"))
    )

    def model(options: RibbonOptions = RibbonOptions()): RibbonModel =
      RibbonSetup.model(parts, groups, additions, options)

    def press(id: String): Unit =
      groups.flatMap(_.items).find(_.id == id) match
        case Some(action: ToolbarAction) => assert(action.activate() == Right(()), id)
        case other                       => fail(s"$id: $other")

  private val languages = Vector(ActionText.German, ActionText.English)

  private def groups(ribbon: ResolvedRibbon): Vector[(String, ResolvedGroup)] =
    ribbon.tabs.flatMap(tab => tab.groups.map(tab.id -> _))

  private def controls(ribbon: ResolvedRibbon): Vector[BoundControl] =
    groups(ribbon).flatMap(_._2.layouts.head.controls)

  test("The resolved ribbon is the golden one"):
    val printed = RibbonPrinter.render(new Editor(ActionText.German).model().ribbon)
    assert(printed == WordRibbonGolden.text, s"\n$printed")

  test("Every item has its place: nothing is reported and there is no tab More"):
    for text <- languages do
      val editor = new Editor(text)
      val ribbon = editor.model().ribbon
      assert(ribbon.reports.isEmpty)
      assert(!ribbon.tabs.exists(_.id == RibbonResolver.More))
      // Every item that is there is reached: the toolbar's, but the one the table grid stands for,
      // and the ribbon's own, but printing, which is for an application's File tab.
      val reached = ribbon.quickAccess.map(_.id) ++ groups(ribbon).flatMap(_._2.items) ++
        groups(ribbon).flatMap(_._2.launcher).map(_.id)
      val items = editor.groups.flatMap(_.items) ++
        DocumentRibbon.word.ribbonItems(editor.parts)
      assert(items.map(_.id).distinct.size == items.size)
      assert(items.map(_.id).diff(reached) == Vector("insert-table", "print"))

  test("Every layout of a group holds the same items"):
    for
      (tab, group) <- groups(new Editor(ActionText.German).model().ribbon);
      layout       <- group.layouts
    do assert(layout.items.toSet == group.layouts.head.items.toSet, s"$tab ${group.id}")

  test("Every control has its words in both languages, and an icon where it shows one"):
    for text <- languages do
      val model = new Editor(text).model()
      for tab <- model.ribbon.tabs do
        assert(!tab.label.startsWith("ribbon-"), tab.id)
        for group <- tab.groups do
          assert(!group.label.startsWith("ribbon-"), group.id)
          assert(group.icon.isDefined, group.id)
      for control <- controls(model.ribbon) if control.focusable do
        assert(control.name.nonEmpty && control.name != control.id, control.id)
        val shown = control match
          case choice: BoundControl.Choice
              if choice.form == ChoiceForm.Segmented || choice.form == ChoiceForm.RadioLarge =>
            assert(choice.choice.options.forall(_.icon.isDefined), choice.id)
            choice.choice.options.indices.map(index => s"${choice.id}:$index").toVector
          case _ => Vector(control.id)
        shown.foreach(id => assert(model.words.tip(id).isDefined, id))

  test("Every control that shows an icon has one, and the set that ships draws it"):
    val ribbon = new Editor(ActionText.German).model().ribbon
    val drawn  = groups(ribbon).flatMap((_, group) =>
      group.icon.map(group.id -> _) ++ group.layouts.flatMap(_.controls).flatMap {
        case c: BoundControl.Button        => Vector(c.id -> c.command.icon.getOrElse(""))
        case c: BoundControl.Split         => Vector(c.id -> c.command.icon.getOrElse(""))
        case c: BoundControl.Menu          => Vector(c.id -> c.icon.getOrElse(""))
        case c: BoundControl.GalleryButton => Vector(c.id -> c.gallery.icon.getOrElse(""))
        case c: BoundControl.Grid          => Vector(c.id -> c.icon.getOrElse(""))
        case c: BoundControl.Colour        => Vector(c.id -> c.colour.icon.getOrElse(""))
        case c: BoundControl.Choice        =>
          if c.form == ChoiceForm.MenuButton then Vector(c.id -> c.choice.icon.getOrElse(""))
          else if c.form == ChoiceForm.Dropdown then Vector.empty
          else c.choice.options.map(option => c.id -> option.icon.getOrElse(""))
        case _ => Vector.empty
      }
    ) ++ ribbon.quickAccess.map(command => command.id -> command.icon.getOrElse(""))
    for (id, icon) <- drawn do assert(EmberIcons.shape(icon).isDefined, s"$id: $icon")

  test("The key tips of every tab are complete, and no one begins another"):
    for text <- languages do
      val model = new Editor(text).model()
      assert(KeyTips.isPrefixFree(model.stripTips.values.toVector), model.stripTips)
      for tab <- model.ribbon.tabs do
        val tips = model.controlTips(tab)
        assert(KeyTips.targets(tab).map(_.id).forall(tips.contains), tab.id)
        assert(KeyTips.isPrefixFree(tips.values.toVector), s"${tab.id}: $tips")

  test("The tabs' key tips are the plan's"):
    val tips = new Editor(ActionText.German).model().stripTips
    val tabs = Vector(
      "home",
      "insert",
      "layout",
      "references",
      "mailings",
      "review",
      "view",
      "table",
      "picture",
      "header-footer"
    )
    assert(
      tabs.map(tab => tips(RibbonModel.tabTip(tab))) ==
        Vector("S", "E", "L", "R", "N", "U", "A", "T", "B", "K")
    )
    assert(tips("undo") == "1" && tips("redo") == "2")

  // ---------------------------------------------------------------------------------------------
  // The arrow keys over every tab (9.3)
  // ---------------------------------------------------------------------------------------------

  // A panel laid out by round numbers, for the walk alone: the renderers measure real ones.
  private def cells(tab: ResolvedTab, layout: ResolvedGroup => ResolvedLayout): Vector[FocusCell] =
    var left                                 = 0.0
    val found                                = Vector.newBuilder[FocusCell]
    def width(control: BoundControl): Double = control match
      case c: BoundControl.Field            => c.width
      case c: BoundControl.Stepper          => c.width
      case _: BoundControl.Colour           => 40
      case c: BoundControl.Gallery          => c.columns * 82 + 18
      case c: BoundControl.Choice           => if c.form == ChoiceForm.Dropdown then 150 else 60
      case c if c.name.length.toDouble > 14 => 120
      case _                                => 60
    for (group, at) <- tab.groups.zipWithIndex do
      for (column, index) <- layout(group).columns.zipWithIndex do
        val rows: Vector[(Double, Double, Vector[BoundControl])] = column match
          case ResolvedColumn.Tall(control)  => Vector((0.0, 82.0, Vector(control)))
          case ResolvedColumn.Stack(stacked) =>
            stacked.zipWithIndex.map((control, row) => (row * 28.0, 26.0, Vector(control)))
          case ResolvedColumn.Strip(strip) =>
            val space = (82.0 - strip.size * 26) / (strip.size + 1)
            strip.zipWithIndex.map((row, index) => (space + index * (26 + space), 26.0, row))
        val widths = rows.map { (top, height, row) =>
          var x = left
          row.foreach {
            case choice: BoundControl.Choice if choice.form == ChoiceForm.Segmented =>
              choice.choice.options.foreach { _ =>
                found += FocusCell(at, index, Box(x, top, 26, height))
                x += 27
              }
            case control =>
              if control.focusable then
                found += FocusCell(at, index, Box(x, top, width(control), height))
              x += width(control) + 1
          }
          x - left
        }
        left += widths.max + 6
      left += 18
    found.result()

  test("Every control of every tab is reached by the arrow keys, and a step back goes back"):
    import FocusKey.*
    val ribbon = new Editor(ActionText.German).model().ribbon
    for
      tab    <- ribbon.tabs;
      layout <- Vector[ResolvedGroup => ResolvedLayout](_.layouts.head, _.layouts.last)
    do
      val panel   = cells(tab, layout)
      val reached = scala.collection.mutable.Set(0)
      val queue   = scala.collection.mutable.Queue(0)
      while queue.nonEmpty do
        val from = queue.dequeue()
        for key <- Vector(Left, Right, Up, Down) do
          FocusGrid
            .next(panel, FocusGrid.at(panel, from), key)
            .foreach(to => if reached.add(to.cell) then queue.enqueue(to.cell))
      assert(reached.size == panel.size, tab.id)
      for from <- panel.indices; (there, back) <- Vector(Right -> Left, Left -> Right) do
        FocusGrid.next(panel, FocusGrid.at(panel, from), there).foreach { to =>
          assert(FocusGrid.next(panel, to, back).map(_.cell).contains(from), s"${tab.id} $from")
        }

  // ---------------------------------------------------------------------------------------------
  // The contextual tab of headers and footers
  // ---------------------------------------------------------------------------------------------

  test("Header and Footer opens its tab, and closing it goes back to where one was"):
    val editor = new Editor(ActionText.German)
    val model  = editor.model()
    val fixed  =
      Vector("home", "insert", "layout", "references", "mailings", "review", "view")
    model.followContexts(): Unit
    assert(model.strip.map(_.id) == fixed)
    assert(model.leave.isEmpty)
    model.select("insert")
    editor.press("header")
    val appeared = model.followContexts()
    assert(appeared.map(_.id) == Vector("header-footer"))
    assert(model.announcement(appeared).contains("Kopf- und Fußzeile: Registerkarte verfügbar"))
    assert(model.strip.map(_.id) == fixed :+ "header-footer")
    assert(model.selected.map(_.id).contains("header-footer"))
    // Close is the way out, which Esc runs and the panel points to (6.2).
    assert(model.leave.map(_.id).contains("close-header-footer"))
    assert(
      controls(model.ribbon).collect {
        case button: BoundControl.Button if button.leaves => button.id
      } ==
        Vector("close-header-footer")
    )
    assert(model.leave.get.run(form => fail(form.title)) == Right(()))
    model.followContexts(): Unit
    assert(model.strip.map(_.id) == fixed)
    assert(model.selected.map(_.id).contains("insert"))
    assert(model.leave.isEmpty)

  test("A table in a header: both tabs, the header's selected, and its way out stays"):
    val editor = new Editor(ActionText.German)
    val model  = editor.model()
    model.followContexts(): Unit
    editor.press("header")
    model.followContexts(): Unit
    editor.session
      .dispatch(
        ember.editor.table.TableCommands.InsertTable,
        ember.editor.table.TableSize(2, 2, header = false)
      )
      .fold(error => fail(error.render), identity)
    val appeared = model.followContexts()
    assert(appeared.map(_.id) == Vector("table"))
    // In the definition's order, and the table's tab waits.
    assert(model.strip.filter(_.isContextual).map(_.id) == Vector("table", "header-footer"))
    assert(model.selected.map(_.id).contains("header-footer"))
    model.select("table")
    assert(model.leave.map(_.id).contains("close-header-footer"))
    editor.press("close-header-footer")
    model.followContexts(): Unit
    assert(!model.strip.exists(_.isContextual))
    assert(model.selected.map(_.id).contains("home"))

  test("Closing the header goes back to the selection, though no item was asked for its state"):
    // F-RB3: the toolbar asked every item after each commit, and the group kept the selection then.
    val editor = new Editor(ActionText.German)
    val block  = editor.session.document.childrenOf(editor.session.document.rootId).head
    val run    = editor.session.document.childrenOf(block).head
    val place  = RangeSelection(Point.textBefore(run, 4), Point.textBefore(run, 8))
    editor.session.update(_.select(place): Unit): Unit
    editor.press("header")
    assert(!editor.session.selection.contains(place))
    editor.press("close-header-footer")
    assert(editor.session.selection.contains(place))

  test("The ids of the toolbar's groups of the additions are what they were"):
    val editor = new Editor(ActionText.German)
    val ids    = editor.groups.drop(editor.actions.groups.size).map(_.items.map(_.id))
    assert(ids == WordRibbonGolden.additionIds)
