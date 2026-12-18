package ember.editor.ribbon

import ember.editor.toolbar.*
import org.scalatest.funsuite.AnyFunSuite

/** The single line without a screen (docs/RIBBON-PLAN.md, 8.1 to 8.3): when a ribbon is one, what
  * each group shows in it and in which form, and a ribbon of one tab with its chips.
  */
final class RibbonLineSpec extends AnyFunSuite:

  import ControlSize.*
  import RibbonMode.{Auto, Classic, SingleLine as Line}

  // ---------------------------------------------------------------------------------------------
  // The look (8.1, 8.4)
  // ---------------------------------------------------------------------------------------------

  private def look(
      asked: RibbonMode = Auto,
      chosen: RibbonMode = Auto,
      density: RibbonDensity = RibbonDensity.Auto,
      strip: Boolean = true,
      width: Double = 1200,
      coarse: Boolean = false
  ) = RibbonLook.of(asked, chosen, density, strip, width, coarse)

  test("Auto is classic from 960 px of the ribbon's own width, and the single line below") {
    assert(look(width = 960) == RibbonLook(Classic, RibbonDensity.Mouse))
    assert(look(width = 959.5) == RibbonLook(Line, RibbonDensity.Mouse))
    assert(look(width = 320).singleLine && look(width = 4000).mode == Classic)
  }

  test("the application's mode wins over the user's, the user's over the width") {
    assert(look(asked = Classic, chosen = Line, width = 400).mode == Classic)
    assert(look(asked = Line, chosen = Classic).mode == Line)
    assert(look(chosen = Classic, width = 400).mode == Classic)
    assert(look(chosen = Line).mode == Line)
  }

  test("a ribbon of one tab is the single line, whatever is asked for") {
    for asked <- RibbonMode.values; chosen <- RibbonMode.values do
      assert(look(asked, chosen, strip = false).mode == Line)
  }

  test("fingers get the touch density, and with it Auto gives the single line at any width") {
    assert(look(coarse = true) == RibbonLook(Line, RibbonDensity.Touch))
    // A density the application fixed is not the pointer's to change.
    assert(
      look(density = RibbonDensity.Mouse, coarse = true) == RibbonLook(Classic, RibbonDensity.Mouse)
    )
    assert(look(density = RibbonDensity.Touch) == RibbonLook(Line, RibbonDensity.Touch))
    // Classic for fingers is the application's or the user's to ask for.
    assert(look(asked = Classic, coarse = true) == RibbonLook(Classic, RibbonDensity.Touch))
    assert(look(chosen = Classic, coarse = true).mode == Classic)
  }

  test("the look is a function of the width alone: growing and shrinking give the same") {
    val widths = (300 to 1400 by 7).map(_.toDouble)
    assert(widths.map(w => look(width = w)) == widths.reverse.map(w => look(width = w)).reverse)
    // One change, at the threshold.
    assert(widths.map(w => look(width = w).mode).distinct == Vector(Line, Classic))
  }

  // ---------------------------------------------------------------------------------------------
  // What a group shows (8.2)
  // ---------------------------------------------------------------------------------------------

  private val t = new RibbonTesting()

  private val items: Vector[ToolbarItem] = Vector(
    t.action("undo", "Rückgängig"),
    t.action("redo", "Wiederholen"),
    t.action("paste", "Einfügen", "content_paste"),
    t.action("paste-plain", "Nur Text"),
    t.action("cut", "Ausschneiden", "content_cut"),
    t.toggle("painter", "Format übertragen", "format_paint"),
    t.toggle("bold", "Fett", "format_bold"),
    t.toggle("italic", "Kursiv", "format_italic"),
    t.size("size"),
    t.colour("ink", "Automatisch"),
    t.choice("align", "Ausrichtung", "Links"   -> "l", "Mitte" -> "m", "Rechts" -> "r"),
    t.choice("spacing", "Zeilenabstand", "1,0" -> "", "1,5"    -> ""),
    t.choice("shown", "Anzeige", "Alles"       -> "", "Nichts" -> ""),
    t.gallery("style", "Formatvorlage", "Standard", "Titel"),
    t.gallery("symbol", "Symbol", "α", "β"),
    t.grid("grid", "Tabelle"),
    t.number("indent", "Einzug links"),
    t.toggle("ruler", "Lineal"),
    t.dialog("font-dialog", "Schriftart…"),
    t.action("in-table", "Zeile einfügen"),
    t.action("in-picture", "Bild ersetzen")
  )

  private def menu(ids: String*) = ids.toVector.map(MenuEntry.Item(_))

  private val clipboard = new RibbonGroup(
    "clipboard",
    "Zwischenablage",
    Vector(
      GroupLayout.of(
        Column.Tall(new Control.Split("paste", menu("paste", "paste-plain"), Large)),
        Column.stack(new Control.Button("cut", Medium), new Control.Button("painter", Medium))
      )
    ),
    essentials = Vector("paste", "painter")
  )

  // Kept in another order than it stands in: bold to the last, the size before the colour.
  private val font = new RibbonGroup(
    "font",
    "Schriftart",
    Vector(
      GroupLayout.of(
        Column.strip(
          Vector(new Control.Field("size", 54), new Control.Separator(), new Control.Colour("ink")),
          Vector(new Control.Button("bold"), new Control.Button("italic"))
        )
      )
    ),
    launcher = Some("font-dialog"),
    essentials = Vector("bold", "italic", "size", "ink")
  )

  private val every = new RibbonGroup(
    "every",
    "Alles",
    Vector(
      GroupLayout.of(
        Column.stack(
          new Control.Heading("Absatz"),
          new Control.Choice("align", ChoiceForm.Segmented),
          new Control.Choice("spacing", ChoiceForm.MenuButton, Medium)
        ),
        Column.stack(
          new Control.Choice("shown", ChoiceForm.Dropdown, Medium),
          new Control.Stepper("indent", 132, Some("Links")),
          new Control.Check("ruler")
        ),
        Column.Tall(new Control.Gallery("style", 4)),
        Column.Tall(new Control.GalleryButton("symbol", Large, GalleryForm.Symbols)),
        Column.Tall(new Control.Grid("grid", Large)),
        Column.Tall(new Control.Menu("more", "Mehr", "more_horiz", menu("cut"), Large))
      )
    )
  )

  private def contextual(
      id: String,
      label: String,
      item: String,
      holds: () => Boolean,
      select: ContextSelect
  ) =
    new RibbonTab(
      id,
      label,
      Vector(
        new RibbonGroup("g", label, Vector(GroupLayout.of(Column.stack(new Control.Button(item)))))
      ),
      Some(new RibbonContext(id, holds, select))
    )

  private var inTable = false
  private var picture = false

  private def resolved(tabs: RibbonTab*) =
    RibbonResolver.resolve(
      new Ribbon(
        tabs.toVector ++ Vector(
          contextual("table", "Tabelle", "in-table", () => inTable, ContextSelect.Never),
          contextual("picture", "Bild", "in-picture", () => picture, ContextSelect.OnActivate)
        )
      ),
      Vector(ToolbarGroup("Tools", items)),
      written = identity
    )

  private val one = resolved(new RibbonTab("mail", "Nachricht", Vector(clipboard, font, every)))
  private val two = resolved(
    new RibbonTab("home", "Start", Vector(clipboard, font)),
    new RibbonTab("more", "Mehr", Vector(every))
  )

  private def group(id: String) = one.tabs.head.groups.find(_.id == id).get

  test("a group's line is what it keeps, in the order of its widest layout") {
    val g = group("font")
    assert(g.essentials.map(_.id) == Vector("bold", "italic", "size", "ink"))
    assert(g.line(4).map(_.id) == Vector("size", "ink", "bold", "italic"))
    assert(g.line(3).map(_.id) == Vector("size", "bold", "italic"))
    assert(g.line(2).map(_.id) == Vector("bold", "italic"))
    assert(g.line(1).map(_.id) == Vector("bold"))
    assert(g.line(0).isEmpty)
    // Without essentials of its own a group shows its controls as they stand.
    assert(group("every").line(99).map(_.id) == group("every").essentials.map(_.id))
  }

  test("a group has its arrow while it holds more than its line shows") {
    // The launcher's dialog is behind the arrow at every count.
    assert((0 to 4).forall(group("font").more))
    // Paste's menu comes with paste; cut is behind the arrow.
    assert(group("clipboard").more(2) && group("clipboard").hasMore)
    assert(!group("every").more(group("every").essentials.size) && group("every").more(3))
    assert(group("clipboard").folded(2).map(_.id) == Vector("cut"))
    assert(group("clipboard").folded(1).map(_.id) == Vector("cut", "painter"))
    assert(group("font").folded(4).isEmpty)
    assert(group("every").folded(0).forall(_.focusable))
  }

  test("a group whose named essentials are not there shows its first control") {
    val odd = resolved(
      new RibbonTab(
        "a",
        "A",
        Vector(
          new RibbonGroup(
            "g",
            "G",
            Vector(
              GroupLayout.of(Column.stack(new Control.Button("cut"), new Control.Button("bold")))
            ),
            essentials = Vector("gone", "missing")
          )
        )
      ),
      new RibbonTab("b", "B", Vector(clipboard))
    )
    val g = odd.tabs.head.groups.head
    assert(
      g.essentials.map(_.id) == Vector("cut") && g.more(1) && g.line(1).map(_.id) == Vector("cut")
    )
  }

  test("every control has its form in the line") {
    val forms = one.tabs.head.groups.flatMap(_.layouts.head.controls).filter(_.focusable)
    assert(
      forms.map(control => control.id -> LineForm.of(control)) == Vector(
        "paste"   -> LineForm.Split,
        "cut"     -> LineForm.Button,
        "painter" -> LineForm.Button,
        "size"    -> LineForm.Field,
        "ink"     -> LineForm.Colour,
        "bold"    -> LineForm.Button,
        "italic"  -> LineForm.Button,
        "align"   -> LineForm.Current,
        "spacing" -> LineForm.Menu,
        "shown"   -> LineForm.List,
        "indent"  -> LineForm.Stepper,
        "ruler"   -> LineForm.Check,
        "style"   -> LineForm.List,
        "symbol"  -> LineForm.Menu,
        "grid"    -> LineForm.Menu,
        "more"    -> LineForm.Menu
      )
    )
    // A choice of buttons is one stop in the line, which holds its options for their key tips.
    val align = forms.find(_.id == "align").get
    assert(LineForm.holds(align) == Vector("align:0", "align:1", "align:2", "align"))
    assert(LineForm.holds(forms.find(_.id == "paste").get) == Vector("paste", "paste-plain"))
    // A stepper wears its item's icon where the line has no room for its caption.
    assert(forms.collectFirst { case s: BoundControl.Stepper => s.icon }.contains(None))
    assert(
      LineForm.fieldWidth(ValueKind.FontSize) == 52 && LineForm.fieldWidth(
        ValueKind.FontFamily
      ) == 124
    )
  }

  test("the solver's groups come from the tab and what was measured") {
    val tab    = one.tabs.head
    val widths = tab.groups.map(_.essentials.map(_ => 30.0))
    val groups = SingleLine.groups(tab, widths, 18)
    assert(groups.map(_.essentials.size) == tab.groups.map(_.essentials.size))
    val full = SingleLine.solve(groups, 2, 13, 34, Double.MaxValue)
    assert(full.shown == tab.groups.map(_.essentials.size))
    // The clipboard keeps its arrow, the group of everything loses it when all of it shows.
    val clipboardWidth = 30 + 2 + 30 + 18 + 13
    val fontWidth      = 4 * 30 + 3 * 2 + 18 + 13
    val everyWidth     = 9 * 30 + 8 * 2 + 13
    assert(full.width == clipboardWidth + fontWidth + everyWidth + 34)
  }

  // ---------------------------------------------------------------------------------------------
  // The model of a ribbon of one tab (8.3)
  // ---------------------------------------------------------------------------------------------

  private def model(
      ribbon: ResolvedRibbon,
      state: RibbonState = new RibbonState(),
      mode: RibbonMode = Auto
  ) =
    var states = Vector.empty[RibbonState]
    (new RibbonModel(ribbon, PlainWords, state, s => states :+= s, mode), () => states)

  test("a ribbon of one tab has no strip, no mode to choose and nothing to collapse") {
    val (ribbon, states) = model(one, new RibbonState(collapsed = true, mode = Classic))
    assert(!ribbon.hasStrip && ribbon.modes.isEmpty && !ribbon.collapsed)
    assert(ribbon.look(1600).mode == Line && ribbon.look(400).mode == Line)
    ribbon.collapsed = true
    assert(!ribbon.collapsed && states().isEmpty)
  }

  test("with a strip the user chooses the mode, it is remembered, and an application's is fixed") {
    val (ribbon, states) = model(two)
    assert(ribbon.hasStrip && ribbon.modes == Vector(Auto, Classic, Line))
    assert(ribbon.look(1200).mode == Classic && ribbon.look(700).mode == Line)
    ribbon.chooseMode(Line)
    assert(ribbon.chosenMode == Line && ribbon.look(1200).mode == Line)
    ribbon.chooseMode(Classic)
    assert(ribbon.look(700).mode == Classic)
    ribbon.chooseMode(Auto)
    ribbon.chooseMode(Auto)
    assert(states().map(_.mode) == Vector(Line, Classic, Auto))
    assert(RibbonState.decode(states()(1).encode).map(_.mode).contains(Classic))
    // What an application remembered for the user counts from the start.
    assert(model(two, new RibbonState(mode = Line))._1.look(1200).mode == Line)
    val (fixed, _) = model(two, new RibbonState(mode = Line), mode = Classic)
    assert(fixed.modes.isEmpty && fixed.look(700).mode == Classic)
  }

  test("without a strip a context's tab is a chip: it comes and goes, and the one tab stays") {
    val (ribbon, states) = model(one)
    assert(ribbon.chips.isEmpty && ribbon.selected.map(_.id).contains("mail"))
    inTable = true
    assert(ribbon.followContexts().map(_.id) == Vector("table"))
    assert(ribbon.chips.map(_.id) == Vector("table"))
    assert(ribbon.selected.map(_.id).contains("mail"))
    // A chip is opened, not selected.
    ribbon.select("table")
    assert(ribbon.selected.map(_.id).contains("mail"))
    picture = true
    assert(ribbon.followContexts().map(_.id) == Vector("picture"))
    assert(ribbon.chips.map(_.id) == Vector("table", "picture"))
    // The double click on a picture answers with the chip to open.
    assert(ribbon.activate("picture").map(_.id).contains("picture"))
    assert(ribbon.activate("table").isEmpty)
    assert(ribbon.selected.map(_.id).contains("mail"))
    inTable = false
    picture = false
    assert(ribbon.followContexts().isEmpty && ribbon.chips.isEmpty)
    assert(ribbon.selected.map(_.id).contains("mail") && states().isEmpty)
  }

  test("with a strip there are no chips, and a double click selects the tab") {
    val (ribbon, _) = model(two)
    picture = true
    ribbon.followContexts()
    assert(ribbon.chips.isEmpty && ribbon.strip.map(_.id) == Vector("home", "more", "picture"))
    assert(ribbon.activate("picture").map(_.id).contains("picture"))
    assert(ribbon.selected.map(_.id).contains("picture"))
    picture = false
    ribbon.followContexts()
    assert(ribbon.selected.map(_.id).contains("home"))
  }

  test("a chip is announced as commands, a tab as a tab") {
    val said = new RibbonWords:
      def word(key: String): String                 = s"$key of %s"
      def tip(id: String): Option[String]           = None
      def shortcut(id: String): Option[String]      = None
      def ariaShortcut(id: String): Option[String]  = None
      def keyTips(tab: String): Map[String, String] = Map.empty
    val line = new RibbonModel(one, said)
    inTable = true
    picture = true
    assert(line.announcement(line.followContexts()).contains("ribbon-chip of Tabelle, Bild"))
    val tabs = new RibbonModel(two, said)
    assert(tabs.announcement(tabs.followContexts()).contains("ribbon-contexts of Tabelle, Bild"))
    inTable = false
    picture = false
    line.followContexts()
    tabs.followContexts()
  }

  test("the key tips of a ribbon of one tab are one level: quick access, controls and chips") {
    val (ribbon, _) = model(one)
    val tab         = ribbon.selected.get
    val tips        = ribbon.controlTips(tab)
    assert(tips("undo") == "1" && tips("redo") == "2")
    assert(
      tips.contains(RibbonModel.tabTip("table")) && tips.contains(RibbonModel.tabTip("picture"))
    )
    assert(KeyTips.targets(tab).forall(target => tips.contains(target.id)))
    assert(KeyTips.isPrefixFree(tips.values))
    // A contextual tab's own tips are its controls' alone, as with a strip.
    assert(ribbon.controlTips(one.tab("table").get).keySet == Set("in-table"))
    // With a strip the tab's tips are its controls' alone, and the quick access is the strip's.
    val (strip, _) = model(two)
    assert(!strip.controlTips(strip.selected.get).contains("undo"))
    assert(strip.stripTips("undo") == "1")
  }

  test("a digit a tab's own tips use is not a quick access item's as well") {
    val fixed = new RibbonWords:
      def word(key: String): String                 = key
      def tip(id: String): Option[String]           = None
      def shortcut(id: String): Option[String]      = None
      def ariaShortcut(id: String): Option[String]  = None
      def keyTips(tab: String): Map[String, String] =
        if tab == "mail" then Map("bold" -> "1", "italic" -> "2X") else Map.empty
    val ribbon = new RibbonModel(one, fixed)
    val tips   = ribbon.controlTips(ribbon.selected.get)
    assert(tips("bold") == "1" && tips("italic") == "2X")
    assert(tips("undo") != "1" && tips("redo") != "2")
    assert(KeyTips.isPrefixFree(tips.values))
  }

  test("Escape leaves from the one level of a ribbon without a strip") {
    assert(KeyTipSession.escape(KeyTipState.Controls("mail"), strip = false) == KeyTipStep.Leave)
    assert(
      KeyTipSession.escape(KeyTipState.Controls("mail", "S"), strip = false) ==
        KeyTipStep.Show(KeyTipState.Controls("mail"))
    )
    assert(
      KeyTipSession.escape(KeyTipState.Controls("home")) == KeyTipStep.Show(KeyTipState.Tabs())
    )
  }
