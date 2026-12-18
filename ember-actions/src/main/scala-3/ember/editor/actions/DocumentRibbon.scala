package ember.editor.actions

import ember.editor.core.*
import ember.editor.image.ImageNode
import ember.editor.ribbon.*
import ember.editor.ribbon.ControlSize.*
import ember.editor.table.Tables
import ember.editor.toolbar.ToolbarItem

/** The ribbons of the Word profile (docs/RIBBON-PLAN.md, section 6): what goes where. [[word]] is
  * the base of the full editor, to which the page module's and the review's additions bring their
  * tabs; [[mail]] is the mail composer's, one tab from the same items.
  */
object DocumentRibbon:

  /** Home, Insert and View, the contextual tabs Table and Picture, and the items the toolbar does
    * not have.
    */
  val word: RibbonAddition = new RibbonAddition:

    override def ribbonItems(parts: EditorParts): Vector[ToolbarItem] = items(parts)

    override def ribbonTexts(language: String): Map[String, String] = texts(language)

    def ribbon(parts: EditorParts): RibbonFragment =
      val text = parts.text
      new RibbonFragment()
        .withTabs(
          home(text)     -> Place.Last,
          insert(text)   -> Place.Last,
          view(text)     -> Place.Last,
          table(parts)   -> Place.Last,
          picture(parts) -> Place.Last
        )
        .withQuickAccess("undo", "redo")
        // The grid picker of the Insert tab stands in for the table of three by three.
        .withHidden("insert-table")
        .withIcons(icons)

  /** The mail composer's ribbon (6.4): one tab with the styles, the font, the paragraph and what
    * one puts into a mail; the contextual tabs of tables and pictures.
    */
  val mail: RibbonAddition = new RibbonAddition:

    override def ribbonItems(parts: EditorParts): Vector[ToolbarItem] = items(parts)

    override def ribbonTexts(language: String): Map[String, String] = texts(language)

    def ribbon(parts: EditorParts): RibbonFragment =
      new RibbonFragment()
        .withTabs(
          message(parts.text) -> Place.Last,
          table(parts)        -> Place.Last,
          picture(parts)      -> Place.Last
        )
        .withQuickAccess("undo", "redo")
        // What a mail seldom needs is left out on purpose, so that no "More" appears.
        .withHidden(
          "superscript",
          "subscript",
          "multilevel",
          "number-headings",
          "restart-numbering",
          "continue-numbering",
          "find-replace",
          "insert-table"
        )
        .withIcons(icons)

  /** The id of the File tab. Opening, saving and printing are an application's, so the tab is the
    * application's to bring (6.5); a module with something for it joins the tab of this id.
    */
  val FileTab: String = "file"

  /** A group on the File tab, as a module's fragment: in the application's File tab where it has
    * one, and else in one of its own, the first tab of the ribbon.
    *
    * @param place
    *   where the group goes among the tab's groups
    */
  def onFileTab(parts: EditorParts, group: RibbonGroup, place: Place): RibbonFragment =
    new RibbonFragment()
      .withTabs(new RibbonTab(FileTab, parts.text("ribbon-tab-file"), Vector.empty) -> Place.First)
      .withGroups((FileTab, group, place))

  private def items(parts: EditorParts): Vector[ToolbarItem] =
    parts.actions.ribbonItems(parts.links, parts.media) ++ new ShellActions(parts).items

  private def texts(language: String): Map[String, String] =
    if language == "de" then RibbonText.German else RibbonText.English

  // ---------------------------------------------------------------------------------------------
  // The notation of a layout
  // ---------------------------------------------------------------------------------------------

  private def button(id: String, size: ControlSize = Small): Control = new Control.Button(id, size)
  private def large(id: String): Column                      = Column.Tall(button(id, Large))
  private def small(ids: String*): Vector[Control]           = ids.toVector.map(button(_, Small))
  private def stack(size: ControlSize, ids: String*): Column =
    Column.Stack(ids.toVector.map(button(_, size)))
  private def menu(ids: String*): Vector[MenuEntry] = ids.toVector.map {
    case "-" => MenuEntry.Separator
    case id  => MenuEntry.Item(id)
  }
  private def split(item: String, size: ControlSize, more: String*): Control =
    new Control.Split(item, menu((item +: more)*), size)
  private def choice(item: String, form: ChoiceForm, size: ControlSize = Small): Control =
    new Control.Choice(item, form, size)
  private val line: Control = new Control.Separator()

  // ---------------------------------------------------------------------------------------------
  // Home
  // ---------------------------------------------------------------------------------------------

  private def home(text: ActionText): RibbonTab = new RibbonTab(
    "home",
    text("ribbon-tab-home"),
    Vector(clipboard(text), font(text), paragraph(text), styles(text), editing(text)),
    scaling = Vector(
      "styles",
      "styles",
      "editing",
      "clipboard",
      "styles",
      "font",
      "paragraph",
      "styles",
      "font",
      "styles",
      "editing",
      "clipboard",
      "paragraph",
      "font"
    ),
    touch = Vector(
      "bold",
      "italic",
      "underline",
      "highlight",
      "text-color",
      "bullets",
      "numbering",
      "indent-decrease",
      "indent-increase",
      "alignment",
      "style"
    )
  )

  private def clipboard(text: ActionText): RibbonGroup =
    val paste = Column.Tall(split("paste", Large, "paste-plain"))
    new RibbonGroup(
      "clipboard",
      text("ribbon-group-clipboard"),
      Vector(Medium, Small).map(size =>
        GroupLayout.of(paste, stack(size, "cut", "copy", "format-painter"))
      ),
      icon = Some("content_paste"),
      essentials = Vector("paste", "format-painter")
    )

  private def font(text: ActionText): RibbonGroup =
    val colours = Vector(
      new Control.Colour("highlight"),
      new Control.Colour("text-color", ColourChoice.Tints)
    )
    def fields(family: Double, size: Double) =
      Vector(new Control.Field("font-family", family), new Control.Field("font-size", size))
    val toggles = small("bold", "italic", "underline", "strike", "subscript", "superscript")
    val more    = new Control.Menu(
      "more-font",
      text("ribbon-more-font"),
      "more_horiz",
      menu("subscript", "superscript", "-", "grow-font", "shrink-font", "clear-formatting")
    )
    new RibbonGroup(
      "font",
      text("ribbon-group-font"),
      Vector(
        GroupLayout.of(
          Column.strip(
            fields(136, 54) ++ small("grow-font", "shrink-font") ++ (line +: small(
              "clear-formatting"
            )),
            toggles ++ (line +: colours)
          )
        ),
        GroupLayout.of(
          Column.strip(
            fields(118, 54),
            toggles,
            colours ++ small("grow-font", "shrink-font", "clear-formatting")
          )
        ),
        GroupLayout.of(
          Column.strip(
            fields(96, 50),
            small("bold", "italic", "underline", "strike"),
            colours :+ more
          )
        )
      ),
      launcher = Some("font-dialog"),
      icon = Some("text_format"),
      essentials = Vector(
        "bold",
        "italic",
        "underline",
        "font-size",
        "font-family",
        "text-color",
        "highlight"
      )
    )

  private def paragraph(text: ActionText): RibbonGroup =
    val lists = small("bullets", "numbering") :+ new Control.Menu(
      "multilevel-menu",
      text("ribbon-multilevel-menu"),
      "segment",
      menu("multilevel", "number-headings", "-", "restart-numbering", "continue-numbering")
    )
    val indents = small("indent-decrease", "indent-increase")
    val align   = choice("alignment", ChoiceForm.Segmented)
    val spacing = choice("line-spacing", ChoiceForm.MenuButton)
    new RibbonGroup(
      "paragraph",
      text("ribbon-group-paragraph"),
      Vector(
        GroupLayout.of(
          Column.strip(lists ++ (line +: indents), Vector(align, line, spacing))
        ),
        GroupLayout.of(Column.strip(lists, Vector(align), indents :+ spacing))
      ),
      launcher = Some("paragraph-dialog"),
      icon = Some("format_paragraph"),
      essentials = Vector("bullets", "numbering", "alignment")
    )

  private def styles(text: ActionText): RibbonGroup = new RibbonGroup(
    "styles",
    text("ribbon-group-styles"),
    Vector(6, 5, 4, 3, 2).map(columns =>
      GroupLayout.of(Column.Tall(new Control.Gallery("style", columns, menu("clear-formatting"))))
    ),
    icon = Some("style"),
    essentials = Vector("style")
  )

  private def editing(text: ActionText): RibbonGroup = new RibbonGroup(
    "editing",
    text("ribbon-group-editing"),
    Vector(Medium, Small).map(size => GroupLayout.of(stack(size, "find-replace", "select-all"))),
    icon = Some("search"),
    essentials = Vector("find-replace")
  )

  // ---------------------------------------------------------------------------------------------
  // Insert
  // ---------------------------------------------------------------------------------------------

  private def insert(text: ActionText): RibbonTab = new RibbonTab(
    "insert",
    text("ribbon-tab-insert"),
    Vector(
      new RibbonGroup(
        "pages",
        text("ribbon-group-pages"),
        Vector(GroupLayout.of(large("page-break"))),
        icon = Some("insert_page_break"),
        essentials = Vector("page-break")
      ),
      new RibbonGroup(
        "tables",
        text("ribbon-group-tables"),
        Vector(GroupLayout.of(Column.Tall(tableGrid(Large)))),
        icon = Some("table"),
        essentials = Vector("table-grid")
      ),
      new RibbonGroup(
        "illustrations",
        text("ribbon-group-illustrations"),
        Vector(GroupLayout.of(Column.Tall(pictures(text)))),
        icon = Some("image"),
        essentials = Vector("picture")
      ),
      new RibbonGroup(
        "links",
        text("ribbon-group-links"),
        Vector(
          GroupLayout.of(Column.Tall(split("link", Large, "remove-link"))),
          GroupLayout.of(Column.stack(split("link", Medium, "remove-link")))
        ),
        icon = Some("link"),
        essentials = Vector("link")
      ),
      new RibbonGroup(
        "symbols",
        text("ribbon-group-symbols"),
        // A middle step, as Links has (D-RB67): the line keeps its icon beside the symbols and gives
        // up its long label first, so that Insert keeps every group at 960 px also in a wider font
        // than the plan's, DejaVu Sans on Linux (F-WL11-5).
        Vector(
          GroupLayout.of(
            Column.Tall(new Control.GalleryButton("symbol", Large, GalleryForm.Symbols)),
            large("rule")
          ),
          GroupLayout.of(
            Column.Tall(new Control.GalleryButton("symbol", Large, GalleryForm.Symbols)),
            Column.stack(button("rule"))
          )
        ),
        icon = Some("special_character"),
        essentials = Vector("symbol")
      )
    ),
    scaling = Vector(
      "header-footer",
      "links",
      "symbols",
      "text",
      "header-footer",
      "links",
      "comments",
      "illustrations",
      "pages",
      "tables"
    ),
    touch = Vector("table-grid", "picture", "link", "new-comment", "page-break", "symbol")
  )

  private def tableGrid(size: ControlSize): Control =
    new Control.Grid("table-grid", size, menu("insert-table-dialog"))

  private def pictures(text: ActionText): Control = new Control.Menu(
    "picture",
    text("ribbon-picture"),
    "image",
    menu("picture-file", "picture-url"),
    Large
  )

  // ---------------------------------------------------------------------------------------------
  // View
  // ---------------------------------------------------------------------------------------------

  private def view(text: ActionText): RibbonTab =
    val zoom = new Control.Stepper("zoom", 112)
    new RibbonTab(
      "view",
      text("ribbon-tab-view"),
      Vector(
        new RibbonGroup(
          "views",
          text("ribbon-group-views"),
          Vector(GroupLayout.of(Column.Tall(choice("view-mode", ChoiceForm.RadioLarge, Large)))),
          icon = Some("description"),
          essentials = Vector("view-mode")
        ),
        new RibbonGroup(
          "show",
          text("ribbon-group-show"),
          Vector(GroupLayout.of(Column.stack(new Control.Check("show-ruler")))),
          icon = Some("visibility")
        ),
        new RibbonGroup(
          "zoom",
          text("ribbon-group-zoom"),
          Vector(
            GroupLayout.of(
              large("zoom-100"),
              Column.stack(button("zoom-page-width", Medium), button("zoom-one-page", Medium), zoom)
            ),
            GroupLayout.of(
              stack(Small, "zoom-100", "zoom-page-width", "zoom-one-page"),
              Column.stack(zoom)
            )
          ),
          icon = Some("zoom_in"),
          essentials = Vector("zoom")
        )
      ),
      scaling = Vector("zoom", "zoom", "show", "views"),
      touch = Vector("view-mode", "zoom")
    )

  // ---------------------------------------------------------------------------------------------
  // The contextual tabs
  // ---------------------------------------------------------------------------------------------

  /** Table: while the selection is in one; it appears and waits (D-RB14). */
  private def table(parts: EditorParts): RibbonTab =
    val text                      = parts.text
    val session                   = parts.session
    def delete(size: ControlSize) = new Control.Menu(
      "table-delete",
      text("ribbon-table-delete"),
      "delete",
      menu("delete-row", "delete-column", "-", "delete-table"),
      size
    )
    new RibbonTab(
      "table",
      text("ribbon-tab-table"),
      Vector(
        new RibbonGroup(
          "table-format",
          text("ribbon-group-table-format"),
          Vector(
            GroupLayout.of(
              Column.stack(
                choice("table-style", ChoiceForm.Dropdown, Medium),
                new Control.Check("header-row")
              )
            )
          ),
          icon = Some("table_chart")
        ),
        new RibbonGroup(
          "rows-columns",
          text("ribbon-group-rows-columns"),
          Vector(
            GroupLayout.of(
              stack(Medium, "insert-row-above", "insert-row-below"),
              stack(Medium, "insert-column-left", "insert-column-right"),
              Column.Tall(delete(Large))
            ),
            GroupLayout.of(
              stack(Small, "insert-row-above", "insert-row-below"),
              stack(Small, "insert-column-left", "insert-column-right"),
              Column.stack(delete(Medium))
            )
          ),
          icon = Some("add_row_below"),
          essentials = Vector("insert-row-below", "insert-column-right")
        ),
        new RibbonGroup(
          "merge",
          text("ribbon-group-merge"),
          Vector(Medium, Small).map(size =>
            GroupLayout.of(stack(size, "merge-cells", "split-cell"))
          ),
          icon = Some("cell_merge")
        ),
        new RibbonGroup(
          "cell-alignment",
          text("ribbon-group-cell-alignment"),
          Vector(GroupLayout.of(Column.stack(choice("column-alignment", ChoiceForm.Segmented)))),
          icon = Some("align_horizontal_left")
        ),
        new RibbonGroup(
          "table-props",
          text("ribbon-group-table-props"),
          // Selecting the table, a command of the handles (D-RB66), stands before its properties as
          // in Word; an editor without the handles has no entry for the menu, and so no menu.
          Vector(
            GroupLayout.of(
              Column.Tall(
                new Control.Menu(
                  "table-select-menu",
                  text("ribbon-table-select"),
                  "select_all",
                  menu("table-select"),
                  Large
                )
              ),
              large("table-properties")
            )
          ),
          icon = Some("table_edit")
        )
      ),
      context = Some(
        new RibbonContext(
          "table",
          () => Tables.contextAt(session.document, session.selection).isDefined,
          ContextSelect.Never
        )
      ),
      scaling = Vector(
        "rows-columns",
        "merge",
        "table-format",
        "rows-columns",
        "table-props",
        "cell-alignment",
        "merge"
      ),
      touch = Vector(
        "insert-row-below",
        "insert-column-right",
        "merge-cells",
        "split-cell",
        "table-delete",
        "column-alignment"
      )
    )

  /** Picture: while one is selected; a double click on it selects the tab. */
  private def picture(parts: EditorParts): RibbonTab =
    val text                                              = parts.text
    val session                                           = parts.session
    def group(id: String, icon: String, columns: Column*) =
      new RibbonGroup(
        id,
        text(s"ribbon-group-$id"),
        Vector(GroupLayout.of(columns*)),
        icon = Some(icon)
      )
    new RibbonTab(
      "picture",
      text("ribbon-tab-picture"),
      Vector(
        // Crop and the reset are the handles' (D-RB66): where an editor has no handles, the two
        // groups are what they were.
        group(
          "picture-size",
          "aspect_ratio",
          large("image-crop"),
          Column.stack(
            new Control.Stepper("picture-width", 132),
            new Control.Stepper("picture-height", 132)
          )
        ),
        group("picture-access", "accessibility_new", large("alt-text")),
        group(
          "picture-adjust",
          "image",
          large("replace-picture"),
          stack(Medium, "image-reset-size")
        )
      ),
      context = Some(
        new RibbonContext(
          "picture",
          () =>
            session.selection match
              case Some(selection: NodeSelection) if selection.nodes.size == 1 =>
                selection.nodes.headOption
                  .flatMap(session.document.node)
                  .exists(_.isInstanceOf[ImageNode])
              case _ => false
          ,
          ContextSelect.OnActivate
        )
      ),
      touch = Vector("wrap-text", "position", "alt-text", "replace-picture")
    )

  // ---------------------------------------------------------------------------------------------
  // The mail composer's one tab
  // ---------------------------------------------------------------------------------------------

  private def message(text: ActionText): RibbonTab =
    val colours = Vector(
      new Control.Colour("highlight"),
      new Control.Colour("text-color", ColourChoice.Tints)
    )
    new RibbonTab(
      "mail",
      text("ribbon-tab-mail"),
      Vector(
        new RibbonGroup(
          "styles",
          text("ribbon-group-styles"),
          Vector(
            GroupLayout.of(
              Column.Tall(new Control.Gallery("style", 4, menu("clear-formatting")))
            )
          ),
          icon = Some("style"),
          essentials = Vector("style")
        ),
        new RibbonGroup(
          "font",
          text("ribbon-group-font"),
          Vector(
            GroupLayout.of(
              Column.strip(
                Vector(
                  new Control.Field("font-family", 136),
                  new Control.Field("font-size", 54),
                  line,
                  button("clear-formatting")
                ),
                small("bold", "italic", "underline", "strike") ++ (line +: colours)
              )
            )
          ),
          launcher = Some("font-dialog"),
          icon = Some("text_format"),
          essentials = Vector(
            "bold",
            "italic",
            "underline",
            "font-size",
            "font-family",
            "text-color",
            "highlight"
          )
        ),
        new RibbonGroup(
          "paragraph",
          text("ribbon-group-paragraph"),
          Vector(
            GroupLayout.of(
              Column.strip(
                small("bullets", "numbering") ++
                  (line +: small("indent-decrease", "indent-increase")),
                Vector(
                  choice("alignment", ChoiceForm.Segmented),
                  line,
                  choice("line-spacing", ChoiceForm.MenuButton)
                )
              )
            )
          ),
          launcher = Some("paragraph-dialog"),
          icon = Some("format_paragraph"),
          essentials = Vector("bullets", "numbering", "alignment")
        ),
        new RibbonGroup(
          "insert",
          text("ribbon-group-insert"),
          Vector(
            GroupLayout.of(
              Column.Tall(split("link", Large, "remove-link")),
              Column.Tall(pictures(text)),
              Column.Tall(tableGrid(Large)),
              Column.Tall(new Control.GalleryButton("symbol", Large, GalleryForm.Symbols))
            )
          ),
          icon = Some("add"),
          essentials = Vector("link", "picture", "table-grid", "symbol")
        )
      ),
      touch = Vector("bold", "italic", "underline", "bullets", "numbering", "link", "picture")
    )

  // The ribbon's icons where an item has none, or one that reads poorly beside the others (A.1).
  private val icons: Map[String, String] = Map(
    "style"            -> "style",
    "font-family"      -> "font_download",
    "font-size"        -> "format_size",
    "alignment"        -> "format_align_left",
    "line-spacing"     -> "format_line_spacing",
    "multilevel"       -> "segment",
    "number-headings"  -> "format_h1",
    "paragraph-dialog" -> "format_paragraph",
    "split-cell"       -> "split_scene",
    "table-style"      -> "table_chart",
    "view-mode"        -> "description",
    "symbol"           -> "special_character",
    "column-alignment" -> "align_horizontal_left"
  )
