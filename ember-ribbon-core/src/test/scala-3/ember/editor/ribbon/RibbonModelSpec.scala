package ember.editor.ribbon

import ember.editor.toolbar.ToolbarGroup
import org.scalatest.funsuite.AnyFunSuite

/** The ribbon without a screen: what both renderers ask and tell (docs/RIBBON-PLAN.md, 5.5). */
final class RibbonModelSpec extends AnyFunSuite:

  private val t       = new RibbonTesting()
  private var inTable = false
  private var picture = false
  private var header  = false

  private def tab(id: String, label: String, context: Option[RibbonContext] = None) = new RibbonTab(
    id,
    label,
    Vector(
      new RibbonGroup(
        "g",
        "Group",
        Vector(
          GroupLayout.of(
            Column.stack(
              new Control.Button(s"do-$id"),
              new Control.Choice("align", ChoiceForm.Segmented)
            ),
            Column.Tall(new Control.Colour("ink", ColourChoice.Tints)),
            Column.Tall(new Control.Colour("marker"))
          )
        ),
        launcher = Some("dialog")
      )
    ),
    context
  )

  private val resolved =
    val ribbon = new Ribbon(
      Vector(
        tab("home", "Start"),
        tab("insert", "Einfügen"),
        tab(
          "table",
          "Tabelle",
          Some(new RibbonContext("table", () => inTable, ContextSelect.Never))
        ),
        tab(
          "picture",
          "Bild",
          Some(new RibbonContext("picture", () => picture, ContextSelect.OnActivate))
        ),
        tab(
          "header",
          "Kopfzeile",
          Some(new RibbonContext("header", () => header, ContextSelect.OnEnter, Some("do-header")))
        )
      )
    )
    RibbonResolver.resolve(
      ribbon,
      Vector(
        ToolbarGroup(
          "Tools",
          ribbon.tabs.map(tab => t.action(s"do-${tab.id}", s"Tun ${tab.id}")) ++ Vector(
            t.action("undo", "Rückgängig"),
            t.action("redo", "Wiederholen"),
            t.choice("align", "Ausrichtung", "Links" -> "l", "Mitte" -> "m"),
            t.colour("ink", "Automatisch"),
            t.colour("marker", "Keine"),
            t.dialog("dialog", "Alles…")
          )
        )
      )
    )

  private def model(initial: RibbonState = new RibbonState()) =
    var states = Vector.empty[RibbonState]
    (new RibbonModel(resolved, PlainWords, initial, state => states :+= state), () => states)

  test("it starts on the tab it remembers, and tells of what it remembers anew") {
    val (first, _) = model()
    assert(first.selected.map(_.id).contains("home") && first.hasStrip)
    val (again, states) = model(new RibbonState(Some("insert"), collapsed = true))
    assert(again.selected.map(_.id).contains("insert") && again.collapsed)
    again.select("home")
    again.collapsed = false
    again.collapsed = false
    assert(
      states().map(s => s.tab -> s.collapsed) == Vector(Some("home") -> true, Some("home") -> false)
    )
    // A tab the ribbon does not have any more.
    assert(model(new RibbonState(Some("gone")))._1.selected.map(_.id).contains("home"))
  }

  test("contexts come and go, announced once, and are not remembered") {
    val (ribbon, states) = model()
    inTable = true
    assert(ribbon.followContexts().map(_.name) == Vector("Tabelle"))
    assert(ribbon.followContexts().isEmpty)
    assert(ribbon.strip.map(_.id) == Vector("home", "insert", "table"))
    ribbon.select("table")
    assert(ribbon.selected.map(_.id).contains("table") && states().isEmpty)
    inTable = false
    assert(ribbon.followContexts().isEmpty)
    assert(ribbon.selected.map(_.id).contains("home"))
    picture = true
    ribbon.followContexts()
    ribbon.activate("picture")
    assert(ribbon.selected.map(_.id).contains("picture"))
    picture = false
    ribbon.followContexts()
  }

  test("a context's way out is its tab's command, marked on its button, while it can be used") {
    val (ribbon, _) = model()
    assert(ribbon.leave.isEmpty)
    header = true
    inTable = true
    ribbon.followContexts()
    // Of two contexts the one that has a way out.
    assert(ribbon.leave.map(_.id).contains("do-header"))
    val buttons = resolved.tabs.flatMap(_.groups).flatMap(_.layouts.head.controls).collect {
      case button: BoundControl.Button => button
    }
    assert(buttons.filter(_.leaves).map(_.id) == Vector("do-header"))
    assert(resolved.tab("header").flatMap(_.leave).map(_.id).contains("do-header"))
    assert(resolved.tab("table").flatMap(_.leave).isEmpty)
    t.unavailable += "do-header"
    assert(ribbon.leave.isEmpty)
    t.unavailable -= "do-header"
    header = false
    inTable = false
    ribbon.followContexts()
    assert(ribbon.leave.isEmpty)
  }

  test("the tabs that appeared are said in one line") {
    val said = new RibbonWords:
      def word(key: String): String                 = s"$key of %s"
      def tip(id: String): Option[String]           = None
      def shortcut(id: String): Option[String]      = None
      def ariaShortcut(id: String): Option[String]  = None
      def keyTips(tab: String): Map[String, String] = Map.empty
    val ribbon = new RibbonModel(resolved, said)
    assert(ribbon.announcement(Vector.empty).isEmpty)
    inTable = true
    assert(ribbon.announcement(ribbon.followContexts()).contains("ribbon-context of Tabelle"))
    // Still there: nothing appeared, nothing is said.
    assert(ribbon.announcement(ribbon.followContexts()).isEmpty)
    inTable = false
    ribbon.followContexts()
    inTable = true
    header = true
    assert(
      ribbon.announcement(ribbon.followContexts()).contains("ribbon-contexts of Tabelle, Kopfzeile")
    )
    inTable = false
    header = false
    ribbon.followContexts()
  }

  test("the colour used last is the one the main part applies") {
    val (ribbon, _) = model()
    val colours     = resolved.tabs.head.groups.head.layouts.head.controls.collect {
      case colour: BoundControl.Colour => colour
    }
    val Vector(ink, marker) = colours: @unchecked
    assert(ribbon.colourOf(ink) == Palette.Start && ribbon.colourOf(marker) == 0xffff00)
    ribbon.usedColour(ink, 0x2f5f9e)
    ribbon.usedColour(ink, 0x5b7a3a)
    assert(ribbon.colourOf(ink) == 0x5b7a3a && ribbon.colourOf(marker) == 0xffff00)
    assert(ribbon.recentColours(ink) == Vector(0x5b7a3a, 0x2f5f9e))
    assert(ribbon.recentSymbols == Symbols.start)
    ribbon.usedSymbol("Ω")
    assert(ribbon.recentSymbols == Vector("Ω"))
  }

  test(
    "key tips: the strip's with digits for the quick access, a tab's with its options and launcher"
  ) {
    val (ribbon, _) = model()
    val strip       = ribbon.stripTips
    assert(strip("undo") == "1" && strip("redo") == "2")
    assert(strip(RibbonModel.tabTip("home")) == "S" && strip(RibbonModel.tabTip("table")) == "T")
    assert(KeyTips.isPrefixFree(strip.values))
    val tips = ribbon.controlTips(resolved.tabs.head)
    assert(tips.keySet == Set("do-home", "align:0", "align:1", "ink", "marker", "dialog"))
    assert(KeyTips.isPrefixFree(tips.values))
  }
