package ember.editor.actions

import ember.editor.core.*
import ember.editor.ribbon.*
import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The base of the Word profile's ribbon and the mail composer's (docs/RIBBON-PLAN.md, 6.1 to 6.4;
  * gate of RB2). The whole Word ribbon, with the page module's and the review's tabs, is the golden
  * file of `ember-review-actions`.
  */
final class DocumentRibbonSpec extends AnyFunSuite:

  private val languages = Vector(ActionText.German, ActionText.English)

  private def model(
      base: RibbonAddition,
      text: ActionText = ActionText.German,
      options: RibbonOptions => RibbonOptions = identity,
      prepare: RibbonFixture => Unit = _ => ()
  ): RibbonModel =
    val fixture = new RibbonFixture(text, Vector("Hallo Welt"))
    fixture.caret("t0", 0)
    prepare(fixture)
    RibbonSetup.model(
      fixture.parts,
      fixture.actions.groups,
      Vector.empty,
      options(RibbonOptions().withBase(base))
    )

  // Every id the definition names, for the walks below.
  private def controls(ribbon: ResolvedRibbon): Vector[BoundControl] =
    ribbon.tabs.flatMap(_.groups).flatMap(_.layouts.head.controls)

  // What shows a screen tip: each control, and each option of one whose options are buttons.
  private def helped(ribbon: ResolvedRibbon): Vector[String] =
    controls(ribbon).filter(_.focusable).flatMap {
      case choice: BoundControl.Choice
          if choice.form == ChoiceForm.Segmented || choice.form == ChoiceForm.RadioLarge =>
        choice.choice.options.indices.map(index => s"${choice.id}:$index").toVector
      case control => Vector(control.id)
    }

  for (name, base) <- Vector("Word" -> DocumentRibbon.word, "mail" -> DocumentRibbon.mail) do
    test(s"The $name ribbon places every item: nothing is reported and there is no tab More"):
      for text <- languages do
        val ribbon = model(base, text).ribbon
        assert(ribbon.reports.isEmpty)
        assert(!ribbon.tabs.exists(_.id == RibbonResolver.More))
        assert(!ribbon.tabs.flatMap(_.groups).exists(_.id.startsWith(RibbonResolver.More)))

    test(s"Every word of the $name ribbon is there in both languages"):
      val Vector(german, english) = languages.map(model(base, _)): @unchecked
      def words(model: RibbonModel): Vector[(String, String)] =
        model.ribbon.tabs.map(tab => s"tab ${tab.id}" -> tab.label) ++
          model.ribbon.tabs.flatMap(_.groups).map(group => s"group ${group.id}" -> group.label) ++
          controls(model.ribbon).collect {
            case control if control.focusable => control.id -> control.name
          }
      for model <- Vector(german, english); (id, word) <- words(model) do
        assert(word.nonEmpty && !word.startsWith("ribbon-") && word != id, id)
      assert(words(german).map(_._1) == words(english).map(_._1))
      // A control without a line of help has a screen tip that only says its name again.
      for model <- Vector(german, english); id <- helped(model.ribbon) do
        assert(model.words.tip(id).isDefined, id)

    test(s"The key tips of the $name ribbon are complete and no one begins another"):
      for text <- languages do
        val shown = model(base, text)
        assert(shown.stripTips.keySet.size == shown.stripTips.values.toSet.size)
        for tab <- shown.ribbon.tabs do
          val targets = KeyTips.targets(tab)
          val tips    = shown.controlTips(tab)
          assert(targets.map(_.id).filterNot(tips.contains).isEmpty, tab.id)
          assert(KeyTips.isPrefixFree(tips.values.toVector), s"${tab.id}: $tips")

  test("The mail ribbon, as printed"):
    val printed = RibbonPrinter.render(model(DocumentRibbon.mail).ribbon)
    assert(printed == MailRibbonGolden.text, s"\n$printed")

  test("Home's key tips are the ones the plan fixes, in both languages"):
    def home(text: ActionText) =
      val shown = model(DocumentRibbon.word, text)
      shown.controlTips(shown.selected.get)
    val german  = home(ActionText.German)
    val english = home(ActionText.English)
    assert(german("bold") == "1" && german("font-family") == "SA" && german("style") == "F")
    assert(english("font-family") == "FF" && english("alignment:1") == "AC")
    assert(german("alignment:1") == "AZ")
    for id <- RibbonText.fixedTips("home") do
      assert(RibbonText.German(s"keytip.home.$id") == german(id), id)
      assert(RibbonText.English(s"keytip.home.$id") == english(id), id)

  test("Word's own styles are called by their names in the user's language"):
    def names(text: ActionText): Vector[String] =
      model(DocumentRibbon.word, text).ribbon.tabs.head.groups
        .flatMap(_.layouts.head.controls)
        .collectFirst { case gallery: BoundControl.Gallery => gallery.gallery.entries.map(_.label) }
        .get
    assert(names(ActionText.German).take(2) == Vector("Standard", "Überschrift 1"))
    assert(names(ActionText.German).contains("Titel"))
    assert(names(ActionText.English).take(2) == Vector("Normal", "Heading 1"))

  test("The tabs Table and Picture come with their selection"):
    var kept: RibbonFixture = null
    val shown               = model(DocumentRibbon.word, prepare = kept = _)
    def strip               =
      shown.followContexts(): Unit
      shown.strip.map(_.id)
    assert(strip == Vector("home", "insert", "view"))
    kept.item[ToolbarGrid]("table-grid").choose(2, 2): Unit
    assert(strip == Vector("home", "insert", "view", "table"))
    // It waits: the tab the user works on stays.
    assert(shown.selected.map(_.id).contains("home"))
    shown.select("table")
    assert(shown.selected.map(_.id).contains("table"))
    kept.caret("t0", 0)
    assert(strip == Vector("home", "insert", "view"))
    assert(shown.selected.map(_.id).contains("home"))
    kept.submit("picture-url", "picture-address" -> "https://example.org/a.png"): Unit
    val image = kept.nodes[ember.editor.image.ImageNode].head
    kept.session.update { tx =>
      tx.setSelection(Some(NodeSelection(Set(image.id)))): Unit
    }: Unit
    assert(strip == Vector("home", "insert", "view", "picture"))
    assert(shown.selected.map(_.id).contains("home"))
    shown.activate("picture")
    assert(shown.selected.map(_.id).contains("picture"))

  test("An application adds a tab, takes one away and hides a command"):
    val file = new RibbonFragment().withTabs(
      new RibbonTab(
        "file",
        "Datei",
        Vector(
          new RibbonGroup(
            "print",
            "Drucken",
            Vector(GroupLayout.of(Column.Tall(new Control.Button("print", ControlSize.Large))))
          )
        )
      ) -> Place.First
    )
    val shown = model(
      DocumentRibbon.word,
      options = _.withFragments(file).withCustomize(
        _.withoutTab("insert").withHidden(Set("insert-table", "font-dialog"))
      )
    )
    assert(
      shown.ribbon.tabs.filterNot(_.isContextual).map(_.id) == Vector("file", "home", "view")
    )
    assert(controls(shown.ribbon).exists(_.id == "print"))

  test("Without the tab More what is placed nowhere is reported"):
    val shown = model(
      DocumentRibbon.word,
      options = _.withMoreTab(false).withCustomize(_.withoutTab("home"))
    )
    assert(shown.ribbon.reports.contains(RibbonReport.NotPlaced("bold")))
    val with0 = model(DocumentRibbon.word, options = _.withCustomize(_.withoutTab("home")))
    assert(with0.ribbon.tabs.exists(_.id == RibbonResolver.More))

  test("The toolbar's groups and ids are what they were"):
    val fixture = RibbonFixture("Hallo")
    assert(
      fixture.actions.groups.flatMap(_.items).map(_.id) == Vector(
        "undo",
        "redo",
        "style",
        "font-family",
        "font-size",
        "bold",
        "italic",
        "underline",
        "strike",
        "superscript",
        "subscript",
        "text-color",
        "highlight",
        "clear-formatting",
        "font-dialog",
        "alignment",
        "line-spacing",
        "bullets",
        "numbering",
        "multilevel",
        "number-headings",
        "restart-numbering",
        "continue-numbering",
        "indent-decrease",
        "indent-increase",
        "paragraph-dialog",
        "insert-table",
        "insert-row-above",
        "insert-row-below",
        "insert-column-left",
        "insert-column-right",
        "delete-row",
        "delete-column",
        "delete-table",
        "merge-cells",
        "split-cell",
        "table-style",
        "find-replace"
      )
    )
