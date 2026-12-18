package ember.editor.pageactions

import ember.editor.actions.EditorParts
import ember.editor.core.*
import ember.editor.richtext.Flow
import ember.editor.ribbon.*
import ember.editor.ribbon.ControlSize.*
import ember.editor.section.HeaderFooterNode

/** Where the page module's items go in a ribbon (docs/RIBBON-PLAN.md, 5.4 and section 6): each of
  * its additions brings its fragment.
  */
private[pageactions] object PageRibbon:

  private def large(id: String): Column = Column.Tall(new Control.Button(id, Large))

  private def largeMenu(id: String, extra: String*): Column = Column.Tall(choice(id, Large, extra*))

  private def choice(id: String, size: ControlSize, extra: String*): Control =
    new Control.Choice(id, ChoiceForm.MenuButton, size, extra.toVector.map(MenuEntry.Item(_)))

  private def stack(size: ControlSize, ids: String*): Column =
    Column.Stack(ids.toVector.map(new Control.Button(_, size)))

  /** The Layout tab, the text box on Insert, and a picture's place on its tab. */
  def layout(parts: EditorParts): RibbonFragment =
    val text                             = parts.text
    def arranged(size: ControlSize)      = Vector("position", "wrap-text").map(choice(_, size))
    def lineNumbers                      = choice("line-numbers", Medium, "suppress-line-numbers")
    def caption(id: String, key: String) = new Control.Stepper(id, 132, Some(text(key)))
    new RibbonFragment()
      .withTabs(
        new RibbonTab(
          "layout",
          text("ribbon-tab-layout"),
          Vector(
            new RibbonGroup(
              "page-setup",
              text("ribbon-group-page-setup"),
              Vector(
                GroupLayout.of(
                  largeMenu("margins", "page-setup"),
                  largeMenu("orientation"),
                  largeMenu("page-size"),
                  largeMenu("columns"),
                  Column.stack(
                    choice("breaks", Medium),
                    lineNumbers,
                    choice("hyphenation", Medium)
                  )
                ),
                GroupLayout.of(
                  Column.stack(
                    choice("margins", Medium, "page-setup"),
                    choice("orientation", Medium),
                    choice("page-size", Medium)
                  ),
                  Column.stack(choice("columns", Medium), choice("breaks", Medium), lineNumbers),
                  Column.stack(choice("hyphenation", Medium))
                )
              ),
              launcher = Some("page-setup"),
              icon = Some("fit_page"),
              essentials = Vector("margins", "orientation", "page-size", "columns")
            ),
            new RibbonGroup(
              "paragraph-layout",
              text("ribbon-group-paragraph-layout"),
              Vector(
                GroupLayout.of(
                  Column.stack(
                    new Control.Heading(text("ribbon-indent")),
                    caption("paragraph-indent-start", "indent-start"),
                    caption("paragraph-indent-end", "indent-end")
                  ),
                  Column.stack(
                    new Control.Heading(text("ribbon-spacing")),
                    caption("paragraph-space-before", "space-before"),
                    caption("paragraph-space-after", "space-after")
                  )
                )
              ),
              launcher = Some("paragraph-dialog"),
              icon = Some("format_paragraph")
            ),
            new RibbonGroup(
              "arrange",
              text("ribbon-group-arrange"),
              Vector(
                new GroupLayout(arranged(Large).map(Column.Tall(_))),
                GroupLayout.of(Column.Stack(arranged(Medium)))
              ),
              icon = Some("picture_in_picture")
            )
          ),
          scaling = Vector("arrange", "page-setup", "arrange", "page-setup", "paragraph-layout"),
          touch = Vector("margins", "orientation", "page-size", "columns", "breaks")
        ) -> Place.After("insert")
      )
      .withGroups(
        (
          "insert",
          textGroup(parts, large("text-box")),
          Place.After("header-footer", "comments", "links", "illustrations")
        ),
        (
          "picture",
          new RibbonGroup(
            "picture-arrange",
            text("ribbon-group-arrange"),
            // Turning by a quarter is the handles' (D-RB66): without them the menu has no entry and
            // is not there.
            Vector(
              new GroupLayout(
                arranged(Large).map(Column.Tall(_)) :+ Column.Tall(
                  new Control.Menu(
                    "picture-rotate",
                    text("ribbon-picture-rotate"),
                    "rotate_right",
                    Vector(
                      MenuEntry.Item("image-rotate-right"),
                      MenuEntry.Item("image-rotate-left")
                    ),
                    Large
                  )
                )
              )
            ),
            icon = Some("picture_in_picture")
          ),
          Place.First
        )
      )
      .withIcons(
        Map(
          "margins"     -> "margin",
          "orientation" -> "crop_portrait",
          // The set has no `crop_landscape`, a name of the older Material Icons (5.7).
          "orientation:1" -> "crop_3_2",
          "page-size"     -> "aspect_ratio",
          "columns"       -> "view_column",
          "breaks"        -> "insert_page_break",
          "line-numbers"  -> "123",
          "hyphenation"   -> "remove",
          "page-setup"    -> "fit_page",
          "text-box"      -> "insert_text",
          "position"      -> "picture_in_picture",
          "wrap-text"     -> "format_image_left"
        )
      )

  // Insert's group Text, which two additions fill.
  private def textGroup(parts: EditorParts, columns: Column*): RibbonGroup = new RibbonGroup(
    "text",
    parts.text("ribbon-group-text"),
    Vector(new GroupLayout(columns.toVector)),
    icon = Some("insert_text")
  )

  /** Headers, footers, page numbers and the date on Insert, and the contextual tab Header & Footer,
    * which is selected on entering one (D-RB14).
    */
  def headerFooter(parts: EditorParts): RibbonFragment =
    val text             = parts.text
    val session          = parts.session
    def inStory: Boolean = session.selection match
      case Some(range: RangeSelection) =>
        val document = session.document
        document
          .node(Flow.storyOfPoint(document, range.focus))
          .exists(_.isInstanceOf[HeaderFooterNode])
      case _ => false
    def place(size: ControlSize) = Vector(
      new Control.Button("header", size),
      new Control.Button("footer", size),
      choice("page-number", size)
    )
    new RibbonFragment()
      .withTabs(
        new RibbonTab(
          "header-footer",
          text("ribbon-tab-header-footer"),
          Vector(
            new RibbonGroup(
              "hf-insert",
              text("ribbon-group-hf-insert"),
              Vector(GroupLayout.of(largeMenu("page-number"), largeMenu("date-time"))),
              icon = Some("tag")
            ),
            new RibbonGroup(
              "hf-options",
              text("ribbon-group-hf-options"),
              Vector(
                GroupLayout.of(
                  Column.stack(
                    new Control.Check("different-first-page"),
                    new Control.Check("odd-even"),
                    new Control.Check("link-to-previous")
                  )
                )
              ),
              icon = Some("tune")
            ),
            new RibbonGroup(
              "hf-close",
              text("ribbon-group-hf-close"),
              Vector(
                GroupLayout.of(stack(Medium, "remove-header-footer"), large("close-header-footer"))
              ),
              icon = Some("close")
            )
          ),
          // Close is the way out: Esc in the header runs it, and the panel points to its button.
          context = Some(
            new RibbonContext(
              "header-footer",
              () => inStory,
              ContextSelect.OnEnter,
              Some("close-header-footer")
            )
          ),
          touch = Vector("page-number", "date-time", "close-header-footer")
        ) -> Place.Last
      )
      .withGroups(
        (
          "insert",
          new RibbonGroup(
            "header-footer",
            text("ribbon-group-header-footer"),
            Vector(
              new GroupLayout(place(Large).map(Column.Tall(_))),
              GroupLayout.of(Column.Stack(place(Medium)))
            ),
            icon = Some("page_header")
          ),
          Place.After("comments", "links", "illustrations")
        ),
        (
          "insert",
          textGroup(parts, largeMenu("date-time")),
          Place.After("header-footer", "comments", "links", "illustrations")
        )
      )
      .withIcons(
        Map(
          "header"               -> "page_header",
          "footer"               -> "page_footer",
          "page-number"          -> "tag",
          "date-time"            -> "calendar_today",
          "different-first-page" -> "looks_one",
          "odd-even"             -> "two_pager",
          "link-to-previous"     -> "link",
          "remove-header-footer" -> "delete",
          "close-header-footer"  -> "close"
        )
      )

  /** The References tab, and the cross-reference beside the link on Insert. */
  def references(parts: EditorParts): RibbonFragment =
    val text                     = parts.text
    def notes(size: ControlSize) = Column.stack(
      new Control.Button("insert-endnote", size),
      choice("go-to-note", size),
      new Control.Button("convert-note", size)
    )
    new RibbonFragment()
      .withTabs(
        new RibbonTab(
          "references",
          text("ribbon-tab-references"),
          Vector(
            new RibbonGroup(
              "contents",
              text("ribbon-group-contents"),
              Vector(GroupLayout.of(large("table-of-contents"))),
              icon = Some("toc")
            ),
            new RibbonGroup(
              "footnotes",
              text("ribbon-group-footnotes"),
              Vector(Medium, Small).map(size =>
                GroupLayout.of(large("insert-footnote"), notes(size))
              ),
              icon = Some("asterisk")
            ),
            new RibbonGroup(
              "captions",
              text("ribbon-group-captions"),
              Vector(GroupLayout.of(large("insert-caption"), large("cross-reference"))),
              icon = Some("subtitles")
            )
          ),
          scaling = Vector("footnotes", "captions", "footnotes", "contents"),
          touch = Vector(
            "insert-footnote",
            "table-of-contents",
            "insert-caption",
            "cross-reference"
          )
        ) -> Place.After("layout", "insert")
      )
      .withGroups(
        (
          "insert",
          new RibbonGroup(
            "links",
            text("ribbon-group-links"),
            Vector(
              GroupLayout.of(large("cross-reference")),
              GroupLayout.of(stack(Medium, "cross-reference"))
            ),
            icon = Some("link")
          ),
          Place.After("illustrations", "tables", "pages")
        )
      )
      .withIcons(
        Map(
          "insert-footnote" -> "asterisk",
          "insert-endnote"  -> "notes",
          "go-to-note"      -> "arrow_forward",
          "convert-note"    -> "sync_alt",
          "insert-caption"  -> "subtitles",
          "cross-reference" -> "quick_reference"
        )
      )

  /** The Mailings tab. */
  def mailings(parts: EditorParts): RibbonFragment =
    val text = parts.text
    new RibbonFragment()
      .withTabs(
        new RibbonTab(
          "mailings",
          text("ribbon-tab-mailings"),
          Vector(
            new RibbonGroup(
              "start-merge",
              text("ribbon-group-start-merge"),
              Vector(GroupLayout.of(large("select-recipients"))),
              icon = Some("group")
            ),
            new RibbonGroup(
              "write-fields",
              text("ribbon-group-write-fields"),
              Vector(GroupLayout.of(large("insert-merge-field"))),
              icon = Some("variable_insert")
            ),
            new RibbonGroup(
              "preview",
              text("ribbon-group-preview"),
              Vector(
                GroupLayout.of(
                  large("preview-results"),
                  Column.stack(new Control.Choice("go-to-record", ChoiceForm.Segmented))
                )
              ),
              icon = Some("preview")
            ),
            new RibbonGroup(
              "finish",
              text("ribbon-group-finish"),
              Vector(Medium, Small)
                .map(size => GroupLayout.of(large("finish-merge"), stack(size, "end-mail-merge"))),
              icon = Some("merge")
            )
          ),
          scaling = Vector("finish", "finish", "preview", "write-fields", "start-merge"),
          touch = Vector("insert-merge-field", "preview-results", "go-to-record")
        ) -> Place.After("references", "layout", "insert")
      )
      .withIcons(
        Map(
          "select-recipients"  -> "group",
          "insert-merge-field" -> "variable_insert",
          "preview-results"    -> "preview",
          "go-to-record"       -> "skip_next",
          "go-to-record:0"     -> "first_page",
          "go-to-record:1"     -> "chevron_left",
          "go-to-record:2"     -> "chevron_right",
          "go-to-record:3"     -> "last_page",
          "finish-merge"       -> "merge",
          "end-mail-merge"     -> "description"
        )
      )
