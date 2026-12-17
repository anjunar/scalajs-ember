package ember.editor.actions

import ember.editor.core.*
import ember.editor.decoration.{BlockText, Misspelling}
import ember.editor.format.*
import ember.editor.history.{History, HistoryCommands}
import ember.editor.image.{ImageNode, MediaUrlPolicy}
import ember.editor.link.LinkUrlPolicy
import ember.editor.list.{ListNumberings, NumberingCommands}
import ember.editor.richtext.{Flow, RangeFormatting, RichText, StandardMarks, TypingMarks}
import ember.editor.search.{FindReplace, SearchProblem, SearchQuery}
import ember.editor.table.*
import ember.editor.toolbar.*

/** The actions of the Word profile's toolbar (docs/WORD-LEVEL-PLAN.md, 5.12): described once, with
  * their state read from the selection's resolved formatting and what they do as commands of
  * `ember-format`, and drawn by the browser's toolbar and by JavaFX's.
  *
  * The groups are Word's Home tab, as far as WL3 has it: history, styles (a gallery of the styles
  * the document marks for it), font (family, size, the toggles, script, colour, highlight, clear
  * formatting, the font dialog) and paragraph (alignment, line spacing, bullets, numbering, a
  * multilevel list, numbered headings, restart and continue, indent, the paragraph dialog) and
  * table (a new table, rows and columns, merge and split, the table style), and editing (find and
  * replace, WL4).
  *
  * @param resolver
  *   the profile's resolver (`DocumentProfile.resolver`), shared with its views
  * @param history
  *   for undo and redo; without one the history group is left out
  * @param available
  *   whether the editor takes commands now: not while read-only or while an input method composes
  * @param find
  *   the editor's find and replace (`ember-search`); without one the Editing group is left out
  */
final class DocumentActions(
    session: EditorSession,
    resolver: FormatMarkResolver,
    text: ActionText = ActionText.English,
    history: Option[History] = None,
    available: () => Boolean = () => true,
    val find: Option[FindReplace] = None
):

  private def context: FormatContext = resolver.contextOf(session.document)

  // What the toolbar's states read many times after one change, read once for each state of the
  // session: every toggle, list and alignment asks for the runs or the paragraphs (WL5.6).
  private var runsRead: (EditorState, Vector[ResolvedRunFormat]) | Null          = null
  private var blocksRead: (EditorState, Vector[ResolvedBlockFormat]) | Null      = null
  private var galleryRead: (FormatContext, Vector[GalleryEntry[StyleId]]) | Null = null

  /** The resolved formatting of the selection's runs: at a caret, the formatting typing would get.
    */
  def runs: Vector[ResolvedRunFormat] =
    val state = session.state
    val known = runsRead
    if known != null && (known._1 eq state) then known._2
    else
      val read = runsOf(state)
      runsRead = (state, read)
      read

  private def runsOf(state: EditorState): Vector[ResolvedRunFormat] =
    val document = state.document
    state.selection match
      case Some(range: RangeSelection) if range.isCollapsed =>
        val marks = TypingMarks.marksFor(state.fields(TypingMarks), document, Some(range.focus))
        val node  = range.focus match
          case Point.Text(id, _, _)     => id
          case Point.Children(id, _, _) => id
        Vector(context.textWith(document, node, marks))
      case Some(range: RangeSelection) =>
        RangeFormatting
          .runsIn(document, range)
          .map(run => context.textWith(document, run.id, run.marks))
      case _ => Vector.empty

  /** The resolved formatting of the selection's paragraphs. */
  def blocks: Vector[ResolvedBlockFormat] =
    val state = session.state
    val known = blocksRead
    if known != null && (known._1 eq state) then known._2
    else
      val document = state.document
      val read     = TextBlocks.blocksIn(document, state.selection).map(context.block(document, _))
      blocksRead = (state, read)
      read

  /** The font dialog's fields for the selection. */
  def font: FontSettings = FontSettings.of(runs)

  /** The paragraph dialog's fields for the selection. */
  def paragraph: ParagraphSettings = ParagraphSettings.of(blocks)

  /** Sets what the font dialog changed, from `before` to `after`, as one step of the history. */
  def applyFont(before: FontSettings, after: FontSettings): Either[EditorError, Unit] =
    steps("font-dialog") { tx =>
      def changed[A](field: FontSettings => Option[A]): Option[A] =
        field(after).filter(value => !field(before).contains(value))
      changed(_.family)
        .filter(FontName.isValid)
        .foreach(name => tx.dispatch(FormatCommands.SetMark, FontFamily(FontName(name))): Unit)
      changed(_.size)
        .flatMap(DocumentActions.points)
        .foreach(size => tx.dispatch(FormatCommands.SetMark, FontSize(size)): Unit)
      def presence(field: FontSettings => Option[Boolean], mark: TextMark): Unit =
        changed(field).foreach { on =>
          // The toggle sets the mark on every run where one lacks it and takes it from all where
          // all have it, against the style as well: twice where the runs were mixed and it goes.
          tx.dispatch(RichText.ToggleMark, mark): Unit
          if !on && field(before).isEmpty then tx.dispatch(RichText.ToggleMark, mark): Unit
        }
      presence(_.bold, StandardMarks.Strong)
      presence(_.italic, StandardMarks.Emphasis)
      presence(_.strike, StandardMarks.Strike)
      presence(_.smallCaps, SmallCaps)
      presence(_.allCaps, AllCaps)
      presence(_.hidden, Hidden)
      val underlined = changed(_.underline).map(_.isDefined)
      presence(settings => settings.underline.map(_.isDefined), StandardMarks.Underline)
      val kind = after.underline.flatten
      if underlined.contains(true) || (kind.isDefined && changed(_.underline).isDefined) ||
        (kind.isDefined && changed(_.underlineColor).isDefined)
      then
        kind.foreach(found =>
          tx.dispatch(
            FormatCommands.SetMark,
            UnderlineStyle(found, after.underlineColor.getOrElse(Color.Auto))
          ): Unit
        )
      changed(_.color).foreach(color => tx.dispatch(FormatCommands.SetMark, TextColor(color)): Unit)
      changed(_.script).foreach {
        case Some(script) => tx.dispatch(FormatCommands.SetMark, VerticalPosition(script)): Unit
        case None         => tx.dispatch(FormatCommands.ClearMark, VerticalPosition.markId): Unit
      }
    }

  /** Sets what the paragraph dialog changed, from `before` to `after`, as one step of the history.
    */
  def applyParagraph(
      before: ParagraphSettings,
      after: ParagraphSettings
  ): Either[EditorError, Unit] =
    steps("paragraph-dialog") { tx =>
      def changed[A](field: ParagraphSettings => Option[A]): Option[A] =
        field(after).filter(value => !field(before).contains(value))
      def set(property: FormatProperty): Unit =
        tx.dispatch(FormatCommands.SetBlockFormat, property): Unit
      changed(_.alignment).foreach(align => set(Alignment(align)))
      changed(_.indentStart).foreach(length => set(IndentStart(length)))
      changed(_.indentEnd).foreach(length => set(IndentEnd(length)))
      changed(_.firstLine).foreach(length => set(FirstLineIndent(length)))
      changed(_.spaceBefore).foreach(length => set(SpaceBefore(length)))
      changed(_.spaceAfter).foreach(length => set(SpaceAfter(length)))
      changed(_.contextualSpacing).foreach(on => set(ContextualSpacing(on)))
      changed(_.lineSpacing).foreach {
        case Some(rule) => set(LineSpacing(rule))
        case None => tx.dispatch(FormatCommands.ClearBlockFormat, LineSpacing.propertyId): Unit
      }
    }

  private def steps(label: String)(body: Transaction => Unit): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .update(TransactionMeta.labelled(label).withHistory(HistoryPolicy.Push))(body)
        .map(_ => ())

  // ---------------------------------------------------------------------------------------------
  // The toolbar
  // ---------------------------------------------------------------------------------------------

  /** The groups of the toolbar, in order. */
  def groups: Vector[ToolbarGroup] =
    history.map(historyGroup).toVector ++ Vector(
      stylesGroup,
      fontGroup,
      paragraphGroup,
      tableGroup
    ) ++
      find.map(editingGroup)

  private def enabled: Boolean = available() && session.selection.isDefined

  private def command[A](
      id: String,
      command: EditorCommand[A],
      payload: A
  ): Either[EditorError, Unit] =
    if !available() then Left(ToolbarFailure(text("not-available")))
    else
      session
        .dispatch(TransactionMeta.labelled(id).withHistory(HistoryPolicy.Push))(command, payload)
        .flatMap(outcome =>
          if outcome.wasHandled then Right(()) else Left(ToolbarFailure(text(id)))
        )

  private def historyGroup(history: History): ToolbarGroup =
    ToolbarGroup(
      text("history"),
      Vector(
        ToolbarAction(
          "undo",
          text("undo"),
          () => CommandState(available() && history.canUndo),
          () => command("undo", HistoryCommands.Undo, ()),
          icon = Some("undo")
        ),
        ToolbarAction(
          "redo",
          text("redo"),
          () => CommandState(available() && history.canRedo),
          () => command("redo", HistoryCommands.Redo, ()),
          icon = Some("redo")
        )
      )
    )

  /** The styles the gallery shows: paragraph and character styles the document marks for it, by
    * their priority, then by name.
    */
  def galleryStyles: Vector[StyleNode] =
    StyleSheet
      .of(session.document)
      .styles
      .filter(style =>
        style.gallery && !style.hidden &&
          (style.kind == StyleKind.Paragraph || style.kind == StyleKind.Character)
      )
      .sortBy(style => (style.priority.getOrElse(Int.MaxValue), style.displayName))

  // The gallery's entries, made again only when the styles or their resolution changed.
  private def gallery: Vector[GalleryEntry[StyleId]] =
    val now   = context
    val known = galleryRead
    if known != null && (known._1 eq now) then known._2
    else
      val made =
        galleryStyles.map(style => GalleryEntry(style.styleId, style.displayName, preview(style)))
      galleryRead = (now, made)
      made

  private def preview(style: StyleNode): Preview =
    val run =
      if style.kind == StyleKind.Character then
        context.resolver.run(ParagraphInput(), RunInput(MarkSet.of(CharacterStyle(style.styleId))))
      else
        context.resolver.run(
          ParagraphInput(FormatSet.of(ParagraphStyle(style.styleId))),
          RunInput()
        )
    Preview(
      family = run.font.map(_.name),
      size = run.size.map(DocumentActions.pixels),
      color = run.color match
        case Color.Rgb(rgb, _) => Some(rgb)
        case _                 => None
      ,
      bold = run.bold,
      italic = run.italic
    )

  private def stylesGroup: ToolbarGroup =
    ToolbarGroup(
      text("styles"),
      Vector(
        ToolbarGallery[StyleId](
          "style",
          text("style"),
          () => gallery,
          () =>
            ValueState(
              enabled,
              blocks.map(_.style).distinct match
                case Vector(single) =>
                  single.orElse(
                    StyleSheet.of(session.document).default(StyleKind.Paragraph).map(_.styleId)
                  )
                case _ => None
            ),
          style => command("style", FormatCommands.ApplyStyle, style)
        )
      )
    )

  private def toggle(id: String, mark: TextMark, on: ResolvedRunFormat => Boolean, icon: String) =
    ToolbarAction(
      id,
      text(id),
      () =>
        val values  = runs
        val count   = values.count(on)
        val pressed =
          if count == 0 then "false" else if count == values.size then "true" else "mixed"
        CommandState(enabled && values.nonEmpty, Some(pressed))
      ,
      () => command(id, RichText.ToggleMark, mark),
      shortLabel = Some(text(s"short-$id")),
      icon = Some(icon)
    )

  private def script(id: String, script: Script, icon: String) =
    ToolbarAction(
      id,
      text(id),
      () =>
        val values  = runs
        val count   = values.count(_.script.contains(script))
        val pressed =
          if count == 0 then "false" else if count == values.size then "true" else "mixed"
        CommandState(enabled && values.nonEmpty, Some(pressed))
      ,
      () =>
        if runs.nonEmpty && runs.forall(_.script.contains(script)) then
          command(id, FormatCommands.ClearMark, VerticalPosition.markId)
        else command(id, FormatCommands.SetMark, VerticalPosition(script)),
      shortLabel = Some(text(s"short-$id")),
      icon = Some(icon)
    )

  private def common[A](values: Vector[A]): Option[A] =
    values.headOption.filter(first => values.forall(_ == first))

  private def fontGroup: ToolbarGroup =
    ToolbarGroup(
      text("font"),
      Vector(
        ToolbarValue[String](
          "font-family",
          text("font-family"),
          ValueKind.FontFamily,
          () => (DocumentActions.fonts ++ usedFonts).distinct.sorted,
          () => ValueState(enabled, common(runs.map(_.font.fold("")(_.name))).filter(_.nonEmpty)),
          name => command("font-family", FormatCommands.SetMark, FontFamily(FontName(name))),
          identity,
          name => Option(name.trim).filter(FontName.isValid)
        ),
        ToolbarValue[Double](
          "font-size",
          text("font-size"),
          ValueKind.FontSize,
          () => DocumentActions.sizes,
          () => ValueState(enabled, common(runs.map(_.size)).flatten.map(FontSettings.points)),
          size =>
            DocumentActions.points(size) match
              case Some(length) => command("font-size", FormatCommands.SetMark, FontSize(length))
              case None         => Left(ToolbarFailure(text("font-size")))
          ,
          DocumentActions.showPoints,
          DocumentActions.parsePoints
        ),
        toggle("bold", StandardMarks.Strong, _.bold, "format_bold"),
        toggle("italic", StandardMarks.Emphasis, _.italic, "format_italic"),
        toggle("underline", StandardMarks.Underline, _.underline, "format_underlined"),
        toggle("strike", StandardMarks.Strike, _.strike, "strikethrough_s"),
        script("superscript", Script.Superscript, "superscript"),
        script("subscript", Script.Subscript, "subscript"),
        ToolbarValue[Option[Int]](
          "text-color",
          text("text-color"),
          ValueKind.Color,
          () => DocumentActions.colors.map(Some(_)) :+ None,
          () =>
            ValueState(
              enabled,
              common(runs.map(_.color)).map {
                case Color.Rgb(rgb, _) => Some(rgb)
                case _                 => None
              }
            ),
          {
            case Some(rgb) =>
              command("text-color", FormatCommands.SetMark, TextColor(Color.rgb(rgb)))
            case None => command("text-color", FormatCommands.SetMark, TextColor(Color.Auto))
          },
          DocumentActions.showColor(text("automatic")),
          DocumentActions.parseColor(text("automatic")),
          icon = Some("format_color_text")
        ),
        ToolbarValue[Option[Int]](
          "highlight",
          text("highlight"),
          ValueKind.Color,
          () => DocumentActions.highlights.map(Some(_)) :+ None,
          () => ValueState(enabled, common(runs.map(_.highlight.map(_.value)))),
          {
            case Some(rgb) =>
              command("highlight", FormatCommands.SetMark, Highlight(Color.rgb(rgb)))
            case None => command("highlight", FormatCommands.ClearMark, Highlight.markId)
          },
          DocumentActions.showColor(text("none")),
          DocumentActions.parseColor(text("none")),
          icon = Some("format_ink_highlighter")
        ),
        ToolbarAction(
          "clear-formatting",
          text("clear-formatting"),
          () => CommandState(enabled),
          () => command("clear-formatting", FormatCommands.ClearDirectFormatting, ()),
          icon = Some("format_clear")
        ),
        ToolbarDialog(
          "font-dialog",
          text("font-dialog"),
          () => CommandState(enabled),
          () => Right(DocumentForms.font(this, text)),
          icon = Some("text_format")
        )
      )
    )

  private def usedFonts: Vector[String] =
    session.document.nodes
      .collect { case run: TextNode => run.marks.get(FontFamily.markId) }
      .flatten
      .collect { case FontFamily(font) => font.name }
      .toVector
      .distinct

  private def paragraphGroup: ToolbarGroup =
    ToolbarGroup(
      text("paragraph"),
      Vector(
        ToolbarChoice[Align](
          "alignment",
          text("alignment"),
          Vector(
            ToolbarOption(Align.Start, text("align-start"), Some("format_align_left")),
            ToolbarOption(Align.Center, text("align-center"), Some("format_align_center")),
            ToolbarOption(Align.End, text("align-end"), Some("format_align_right")),
            ToolbarOption(Align.Justify, text("align-justify"), Some("format_align_justify"))
          ),
          () => ValueState(enabled, common(blocks.map(_.alignment))),
          align => command("alignment", FormatCommands.SetBlockFormat, Alignment(align))
        ),
        ToolbarChoice[Int](
          "line-spacing",
          text("line-spacing"),
          DocumentActions.spacings.map(per240 =>
            ToolbarOption(per240, DocumentActions.showSpacing(per240))
          ),
          () =>
            ValueState(
              enabled,
              common(blocks.map(_.lineSpacing)).flatMap {
                case Some(LineRule.Multiple(per240)) => Some(per240)
                case None                            => Some(240)
                case _                               => None
              }
            ),
          per240 =>
            command(
              "line-spacing",
              FormatCommands.SetBlockFormat,
              LineSpacing(LineRule.Multiple(per240))
            )
        ),
        listAction("bullets", DefaultTemplate.Bullets, "format_list_bulleted"),
        listAction("numbering", DefaultTemplate.Numbers, "format_list_numbered"),
        listAction("multilevel", DefaultTemplate.Outline, "toc"),
        ToolbarAction(
          "number-headings",
          text("number-headings"),
          () => CommandState(enabled, Some(headingsNumbered.toString)),
          () =>
            command(
              "number-headings",
              NumberingCommands.NumberHeadings,
              Option.when(!headingsNumbered)(DefaultTemplate.Headings)
            ),
          icon = Some("format_list_numbered_rtl")
        ),
        ToolbarAction(
          "restart-numbering",
          text("restart-numbering"),
          () => CommandState(enabled && numbered),
          () => command("restart-numbering", NumberingCommands.RestartNumbering, 1),
          icon = Some("restart_alt")
        ),
        ToolbarAction(
          "continue-numbering",
          text("continue-numbering"),
          () => CommandState(enabled && numbered),
          () => command("continue-numbering", NumberingCommands.ContinueNumbering, ()),
          icon = Some("playlist_add")
        ),
        ToolbarAction(
          "indent-decrease",
          text("indent-decrease"),
          () => CommandState(enabled && blocks.exists(_.indentStart.toEmu > 0)),
          () => indent(-1),
          icon = Some("format_indent_decrease")
        ),
        ToolbarAction(
          "indent-increase",
          text("indent-increase"),
          () => CommandState(enabled),
          () => indent(1),
          icon = Some("format_indent_increase")
        ),
        ToolbarDialog(
          "paragraph-dialog",
          text("paragraph-dialog"),
          () => CommandState(enabled),
          () => Right(DocumentForms.paragraph(this, text)),
          icon = Some("format_line_spacing")
        )
      )
    )

  // ---------------------------------------------------------------------------------------------
  // Spelling
  // ---------------------------------------------------------------------------------------------

  /** Replaces a misspelt word with `word`, as a choice of the spelling menu does: one step of the
    * history. The word takes the formatting of its first letter.
    */
  def correct(misspelling: Misspelling, word: String): Either[EditorError, Unit] =
    steps("spelling-correction") { tx =>
      tx.select(RangeSelection(misspelling.from, misspelling.to)) match
        case Left(_)  => ()
        case Right(_) =>
          if word.isEmpty then tx.dispatch(RichText.DeleteBackward): Unit
          else tx.dispatch(RichText.InsertText, word): Unit
    }

  // ---------------------------------------------------------------------------------------------
  // The ribbon's items
  // ---------------------------------------------------------------------------------------------

  /** The items a ribbon shows beyond [[groups]] (docs/RIBBON-PLAN.md, 5.6 and appendix A.2): the
    * format painter, larger and smaller text, select all, a page break, a table by a grid and by
    * numbers, a picture from an address, links, symbols, a line, indents and spacing as numbers, a
    * table's header row, alignment and properties, a picture's size and alternative text. The
    * toolbar does not have them; an application may put one into a group of its own.
    *
    * @param links
    *   the link targets the profile accepts (`DocumentProfile.links`)
    * @param media
    *   the pictures' addresses it accepts (`DocumentProfile.media`)
    */
  def ribbonItems(
      links: LinkUrlPolicy = LinkUrlPolicy.default,
      media: MediaUrlPolicy = MediaUrlPolicy.default
  ): Vector[ToolbarItem] =
    new RibbonItems(session, this, text, available, links, media).all

  /** The picture the selection names: one selected as a node, or the one after a caret between
    * children.
    */
  def picture: Option[ImageNode] =
    val document = session.document
    session.selection match
      case Some(selection: NodeSelection) =>
        selection.nodes.toVector.flatMap(document.node).collectFirst { case image: ImageNode =>
          image
        }
      case Some(range: RangeSelection) =>
        range.focus match
          case Point.Children(parent, index, _) =>
            document.childrenOf(parent).lift(index).flatMap(document.node).collect {
              case image: ImageNode => image
            }
          case _ => None
      case _ => None

  /** The resolved alignment of a text block. */
  private[actions] def alignmentOf(block: NodeId): Align =
    context.block(session.document, block).alignment

  private var brush = false

  /** Whether the format painter holds a formatting and waits for a selection to put it on. */
  def painting: Boolean = brush && session.state.fields(FormatPainter).isDefined

  /** Copies the formatting at the selection for [[paint]], or lets go of it. */
  private[actions] def togglePainter(): Either[EditorError, Unit] =
    val held = painting
    brush = !held
    session
      .update(TransactionMeta.labelled("format-painter")) { tx =>
        if held then tx.setField(FormatPainter, None)
        else tx.dispatch(FormatCommands.CopyFormat): Unit
      }
      .map(_ => ())

  /** Puts the copied formatting on the selection, once, if the format painter waits for one: what
    * an editor calls after the pointer made a selection in the document.
    */
  def paint(): Either[EditorError, Unit] =
    if !painting then Right(())
    else
      brush = false
      command("format-painter", FormatCommands.PasteFormat, ())

  // ---------------------------------------------------------------------------------------------
  // Find and replace
  // ---------------------------------------------------------------------------------------------

  private var replacementText = ""

  /** The text last put into the Replace with field. */
  def replacement: String = replacementText

  /** The query the find dialog's values make. */
  def queryOf(values: Map[String, String]): SearchQuery =
    SearchQuery(
      values.getOrElse("find", ""),
      matchCase = values.get("match-case").contains("true"),
      wholeWord = values.get("whole-words").contains("true"),
      regex = values.get("regex").contains("true")
    )

  /** The text a new find dialog starts with: the query searched for last, or the selected text if
    * it lies in one block and is short, as Word takes it.
    */
  def findText: String =
    find.flatMap(_.query).map(_.text).getOrElse {
      session.selection match
        case Some(range: RangeSelection) if !range.isCollapsed =>
          (range.anchor, range.focus) match
            case (a: Point.Text, f: Point.Text) =>
              val document = session.document
              val block    = Flow.blockOf(document, a.node)
              if block.isEmpty || block != Flow.blockOf(document, f.node) then ""
              else
                val text = BlockText.of(document, block.get)
                (text.offsetOf(a), text.offsetOf(f)) match
                  case (Some(x), Some(y)) if math.abs(x - y) <= 255 =>
                    text.text
                      .slice(math.min(x, y), math.max(x, y))
                      .filterNot(_ == BlockText.ObjectReplacement)
                  case _ => ""
            case _ => ""
        case _ => ""
    }

  /** Searches for `query` unless it is what is searched for already. */
  private def prepare(search: FindReplace, query: SearchQuery): Either[EditorError, Unit] =
    if search.query.contains(query) && search.problem.isEmpty then Right(())
    else
      search.search(query).map(_ => ()).left.map {
        case SearchProblem.Empty                  => ToolbarFailure(text("find-nothing"))
        case SearchProblem.InvalidPattern(reason) => ToolbarFailure(text("not-a-pattern", reason))
      }

  /** Where the current match stands among all, for the dialog. */
  private def position(search: FindReplace): String =
    search.currentIndexOf
      .map(index => text("match-position", s"${index + 1} / ${search.matches.length}"))
      .getOrElse(text("match-count", search.matches.length.toString))

  private def withFind[A](body: FindReplace => Either[EditorError, A]): Either[EditorError, A] =
    find.fold[Either[EditorError, A]](Left(ToolbarFailure(text("find-replace"))))(body)

  /** Selects the next match of `values`' query (`forward`) or the one before, and says where it
    * stands.
    */
  def findNext(values: Map[String, String], forward: Boolean = true): Either[EditorError, String] =
    withFind { search =>
      prepare(search, queryOf(values)).flatMap { _ =>
        (if forward then search.next() else search.previous())
          .toRight(ToolbarFailure(text("not-found")))
          .map(_ => position(search))
      }
    }

  /** Finds again with the query searched for last: F3, Shift+F3. */
  def findAgain(forward: Boolean): Either[EditorError, String] =
    withFind { search =>
      search.query match
        case None    => Left(ToolbarFailure(text("find-nothing")))
        case Some(_) =>
          (if forward then search.next() else search.previous())
            .toRight(ToolbarFailure(text("not-found")))
            .map(_ => position(search))
    }

  /** Replaces the selected match of `values`' query and selects the next, as Word's Replace does.
    */
  def replaceNext(values: Map[String, String]): Either[EditorError, String] =
    withFind { search =>
      replacementText = values.getOrElse("replace", "")
      if !available() then Left(ToolbarFailure(text("not-available")))
      else
        prepare(search, queryOf(values)).flatMap { _ =>
          search.replace(replacementText) match
            case Left(error)    => Left(error)
            case Right(None)    => Left(ToolbarFailure(text("not-found")))
            case Right(Some(_)) => Right(position(search))
        }
    }

  /** Replaces every match of `values`' query, in one step of the history. */
  def replaceAll(values: Map[String, String]): Either[EditorError, String] =
    withFind { search =>
      replacementText = values.getOrElse("replace", "")
      if !available() then Left(ToolbarFailure(text("not-available")))
      else
        prepare(search, queryOf(values)).flatMap { _ =>
          search.replaceAll(replacementText).map(count => text("replaced-count", count.toString))
        }
    }

  /** Word's Editing group: Find and Replace. */
  private def editingGroup(search: FindReplace): ToolbarGroup =
    ToolbarGroup(
      text("editing"),
      Vector(
        ToolbarDialog(
          "find-replace",
          text("find-replace"),
          () => CommandState(!session.isDisposed && !search.isDisposed),
          () =>
            search.highlighted = true
            Right(DocumentForms.find(this, search, text))
          ,
          icon = Some("find_replace")
        )
      )
    )

  // The cell the selection is in, and its table.
  private def cellAt: Option[CellContext] =
    Tables.contextAt(session.document, session.selection)

  private def inTable: Boolean = enabled && cellAt.isDefined

  /** The table styles of the document's sheet a table may take, by priority, then by name. */
  def tableStyles: Vector[StyleNode] =
    StyleSheet
      .of(session.document)
      .styles
      .filter(style => style.kind == StyleKind.Table && style.gallery && !style.hidden)
      .sortBy(style => (style.priority.getOrElse(Int.MaxValue), style.displayName))

  private def tableAction[A](
      id: String,
      command: EditorCommand[A],
      payload: A,
      when: => Boolean,
      icon: Option[String]
  ) =
    ToolbarAction(
      id,
      text(id),
      () => CommandState(when),
      () => this.command(id, command, payload),
      icon = icon
    )

  /** Word's table tools, as far as WL3 has them: a new table of three rows and three columns in the
    * Table Grid style, rows and columns in and out, merge and split, and the table's style.
    */
  private def tableGroup: ToolbarGroup =
    ToolbarGroup(
      text("table"),
      Vector(
        ToolbarAction(
          "insert-table",
          text("insert-table"),
          () => CommandState(enabled && cellAt.isEmpty),
          () =>
            steps("insert-table") { tx =>
              tx.dispatch(TableCommands.InsertTable, TableSize(3, 3, header = false)): Unit
              tx.dispatch(TableFormatCommands.SetTableStyle, Some(DefaultTemplate.TableGrid)): Unit
            },
          icon = Some("table")
        ),
        tableAction(
          "insert-row-above",
          TableCommands.InsertRow,
          RowPosition.Above,
          inTable,
          Some("add_row_above")
        ),
        tableAction(
          "insert-row-below",
          TableCommands.InsertRow,
          RowPosition.Below,
          inTable,
          Some("add_row_below")
        ),
        tableAction(
          "insert-column-left",
          TableCommands.InsertColumn,
          ColumnPosition.Before,
          inTable,
          Some("add_column_left")
        ),
        tableAction(
          "insert-column-right",
          TableCommands.InsertColumn,
          ColumnPosition.After,
          inTable,
          Some("add_column_right")
        ),
        tableAction("delete-row", TableCommands.DeleteRow, (), inTable, None),
        tableAction("delete-column", TableCommands.DeleteColumn, (), inTable, None),
        tableAction("delete-table", TableCommands.DeleteTable, (), inTable, None),
        tableAction(
          "merge-cells",
          TableCommands.MergeCells,
          (),
          enabled && (session.selection match
            case Some(cells: TableSelection) => cells.cells(session.document).size > 1
            case _                           => false),
          Some("cell_merge")
        ),
        tableAction(
          "split-cell",
          TableCommands.SplitCell,
          (),
          inTable && cellAt.exists { at =>
            val (rows, columns) = at.grid.extentOf(at.row, at.column)
            rows.size > 1 || columns.size > 1
          },
          None
        ),
        ToolbarChoice[StyleId](
          "table-style",
          text("table-style"),
          tableStyles.map(style => ToolbarOption(style.styleId, style.displayName)),
          () =>
            ValueState(
              inTable,
              cellAt.flatMap(at => at.grid.table.format.get(TableStyle).map(_.style))
            ),
          style => command("table-style", TableFormatCommands.SetTableStyle, Some(style))
        )
      )
    )

  // The definitions of the selection's blocks: the list each is in, or its own numbering.
  private def definitions: Vector[Option[NumberingId]] =
    val document = session.document
    val ctx      = context
    TextBlocks.blocksIn(document, session.selection).map { block =>
      ListNumberings
        .listOf(document, block)
        .map(_.definition)
        .orElse(ctx.block(document, block).numbering.map(_.definition))
    }

  private def numbered: Boolean = definitions.exists(_.isDefined)

  // Whether the first heading style is numbered, as "number headings" numbers them all.
  private def headingsNumbered: Boolean =
    val sheet = StyleSheet.of(session.document)
    sheet
      .style(DefaultTemplate.heading(1))
      .flatMap(style => ParagraphNumbering.ofStyle(style.styleId, sheet))
      .exists(_.isInstanceOf[Numbering.Numbered])

  /** Bullets, numbering, a multilevel list: the selection's paragraphs into a list of the
    * definition, or out of it where they are in one already; pressed where every one is.
    */
  private def listAction(id: String, definition: NumberingId, icon: String) =
    ToolbarAction(
      id,
      text(id),
      () =>
        val values  = definitions
        val count   = values.count(_.contains(definition))
        val pressed =
          if count == 0 then "false" else if count == values.size then "true" else "mixed"
        CommandState(enabled && values.nonEmpty, Some(pressed))
      ,
      () => command(id, NumberingCommands.ApplyList, definition),
      icon = Some(icon)
    )

  // Each paragraph by half an inch, to the next multiple of it, as Word's buttons do; never
  // before the margin.
  private def indent(direction: Int): Either[EditorError, Unit] =
    val step  = TabLayout.DefaultInterval.toEmu
    val start = blocks.headOption.map(_.indentStart.toEmu).getOrElse(0)
    val next  =
      if direction > 0 then (start / step + 1) * step
      else math.max(0, ((start + step - 1) / step - 1) * step)
    command("indent", FormatCommands.SetBlockFormat, IndentStart(Length.emu(next)))

object DocumentActions:

  /** The fonts the font box offers, beside the ones the document uses. */
  val fonts: Vector[String] = Vector(
    "Arial",
    "Calibri",
    "Calibri Light",
    "Cambria",
    "Candara",
    "Consolas",
    "Courier New",
    "Georgia",
    "Segoe UI",
    "Tahoma",
    "Times New Roman",
    "Trebuchet MS",
    "Verdana"
  )

  /** The sizes the size box offers, in points. */
  val sizes: Vector[Double] =
    Vector(8, 9, 10, 10.5, 11, 12, 14, 16, 18, 20, 22, 24, 26, 28, 36, 48, 72)

  /** Line spacing as Word's button offers it, in 240ths of a line. */
  val spacings: Vector[Int] = Vector(240, 276, 360, 480, 600, 720)

  /** The colours of the colour box: Word's standard colours. */
  val colors: Vector[Int] =
    Vector(0xc00000, 0xff0000, 0xffc000, 0xffff00, 0x92d050, 0x00b050, 0x00b0f0, 0x0070c0, 0x002060,
      0x7030a0, 0x000000, 0x595959, 0xffffff)

  /** The colours of the highlight box: Word's highlight colours. */
  val highlights: Vector[Int] =
    Vector(0xffff00, 0x00ff00, 0x00ffff, 0xff00ff, 0x0000ff, 0xff0000, 0x000080, 0x008080, 0x008000,
      0x800080, 0x800000, 0x808000, 0x808080, 0xc0c0c0, 0x000000)

  private[actions] def points(size: Double): Option[Length] =
    Option
      .when(size >= 1 && size <= 1638)(())
      .flatMap(_ => Length.ofUnits(math.round(size * 2) / 2.0, Length.PerPoint))

  private[actions] def pixels(length: Length): Double =
    length.toEmu.toDouble / Length.PerPixel

  def showPoints(size: Double): String =
    if size == size.floor then size.toLong.toString else size.toString

  def parsePoints(text: String): Option[Double] =
    text.trim
      .replace(',', '.')
      .stripSuffix("pt")
      .trim
      .toDoubleOption
      .filter(size => size >= 1 && size <= 1638)

  /** Line spacing as the button shows it: `1.0`, `1.15`, `1.5`, `2.0`, the same in every locale. */
  def showSpacing(per240: Int): String =
    val hundredths = math.round(per240 * 100 / 240.0)
    val whole      = hundredths / 100
    val fraction   = hundredths % 100
    if fraction % 10 == 0 then s"$whole.${fraction / 10}"
    else s"$whole.${if fraction < 10 then "0" else ""}$fraction"

  def showColor(none: String)(color: Option[Int]): String =
    color.fold(none)(rgb => f"#$rgb%06x")

  def parseColor(none: String)(text: String): Option[Option[Int]] =
    val value = text.trim
    if value.isEmpty || value.equalsIgnoreCase(none) then Some(None)
    else
      val hex = value.stripPrefix("#")
      Option.when(hex.length == 6 && hex.forall(Character.digit(_, 16) >= 0))(
        Some(Integer.parseInt(hex, 16))
      )
