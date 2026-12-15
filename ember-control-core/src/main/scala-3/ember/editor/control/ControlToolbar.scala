package ember.editor.control

import ember.editor.code.*
import ember.editor.core.*
import ember.editor.history.*
import ember.editor.list.*
import ember.editor.richtext.*
import ember.editor.table.*
import ember.editor.toolbar.{CommandState, ToolbarAction, ToolbarGroup, ToolbarState}

/** The control's command groups and their states: what the browser's ribbon and the JavaFX toolbar
  * (`ember-fx-control`) offer, with the same IDs, labels, enabled and pressed states.
  *
  * `plugins` are the names of the enabled plug-ins (`base`, `heading`, `list`, `link`, `image`,
  * `code`, `table`, `horizontalRule`). The labels are resolved when [[groups]] is called, so a
  * caller builds the groups again when the locale changes. Opening the link and image dialogs and
  * picking a file belong to the platform and are passed in.
  */
private[editor] final class ControlToolbar(
    session: EditorSession,
    history: History,
    plugins: Set[String],
    labels: EditorText,
    available: () => Boolean
) {

  def groups(
      openLink: () => Either[EditorError, Unit],
      openImage: () => Either[EditorError, Unit],
      uploadImage: Option[() => Either[EditorError, Unit]] = None
  ): Vector[ToolbarGroup] = {
    def enabled = CommandState(
      available() && session.selection.exists(_.isInstanceOf[RangeSelection])
    )
    def command[A](id: String, label: String, command: EditorCommand[A], payload: A) =
      ToolbarAction.command(id, label, session, command, payload, () => blockState(id, enabled))
    // Enabled only with the caret or a selection inside a table -- Tables.contextAt is the same
    // check ember-table's own demo ribbon uses, so a row/column command never fires outside one.
    def inTable[A](id: String, label: String, cmd: EditorCommand[A], payload: A) =
      ToolbarAction.command(
        id,
        label,
        session,
        cmd,
        payload,
        () =>
          CommandState(
            available() && Tables.contextAt(session.document, session.selection).isDefined
          )
      )
    def mark(id: String, label: String, value: TextMark) =
      ToolbarAction.command(
        id,
        label,
        session,
        RichText.ToggleMark,
        value,
        () => ToolbarState.mark(session.state, value, available())
      )
    Vector(
      ToolbarGroup(
        labels.now(EditorMessages.history),
        Vector(
          ToolbarAction.command(
            "undo",
            labels.now(EditorMessages.undo),
            session,
            HistoryCommands.Undo,
            (),
            () => CommandState(available() && history.canUndo)
          ),
          ToolbarAction.command(
            "redo",
            labels.now(EditorMessages.redo),
            session,
            HistoryCommands.Redo,
            (),
            () => CommandState(available() && history.canRedo)
          )
        )
      ),
      ToolbarGroup(
        labels.now(EditorMessages.text),
        if (plugins("base"))
          Vector(
            mark("bold", labels.now(EditorMessages.bold), StandardMarks.Strong),
            mark("italic", labels.now(EditorMessages.italic), StandardMarks.Emphasis),
            mark("inline-code", labels.now(EditorMessages.inlineCode), StandardMarks.InlineCode)
          )
        else Vector.empty
      ),
      ToolbarGroup(
        labels.now(EditorMessages.paragraph),
        if (plugins("heading"))
          Vector(
            command("paragraph", labels.now(EditorMessages.paragraph), RichText.SetHeading, None),
            command(
              "heading-1",
              labels.now(EditorMessages.heading1),
              RichText.SetHeading,
              HeadingLevel.fromInt(1)
            ),
            command(
              "heading-2",
              labels.now(EditorMessages.heading2),
              RichText.SetHeading,
              HeadingLevel.fromInt(2)
            ),
            command(
              "heading-3",
              labels.now(EditorMessages.heading3),
              RichText.SetHeading,
              HeadingLevel.fromInt(3)
            ),
            command("quote", labels.now(EditorMessages.quote), RichText.Quote, ()),
            command("unquote", labels.now(EditorMessages.unquote), RichText.Unquote, ())
          )
        else Vector.empty
      ),
      ToolbarGroup(
        labels.now(EditorMessages.lists),
        if (plugins("list"))
          Vector(
            command(
              "bullet-list",
              labels.now(EditorMessages.bulletList),
              ListCommands.ToggleList,
              ListKind.Unordered
            ),
            command(
              "ordered-list",
              labels.now(EditorMessages.orderedList),
              ListCommands.ToggleList,
              ListKind.Ordered
            ),
            command("indent", labels.now(EditorMessages.indent), ListCommands.Indent, ()),
            command("outdent", labels.now(EditorMessages.outdent), ListCommands.Outdent, ())
          )
        else Vector.empty
      ),
      ToolbarGroup(
        labels.now(EditorMessages.insert),
        Vector(
          Option.when(plugins("link"))(
            ToolbarAction("link", labels.now(EditorMessages.link), () => enabled, openLink)
          ),
          Option.when(plugins("image"))(
            ToolbarAction(
              "image",
              labels.now(EditorMessages.editImage),
              () => CommandState(available() && session.selection.nonEmpty),
              openImage
            )
          ),
          Option.when(plugins("code"))(
            command(
              "code-block",
              labels.now(EditorMessages.codeBlock),
              CodeCommands.ToggleCodeBlock,
              CodeInfo()
            )
          ),
          Option.when(plugins("table"))(
            command(
              "table-insert",
              labels.now(EditorMessages.insertTable),
              TableCommands.InsertTable,
              TableSize(rows = 3, columns = 3)
            )
          ),
          uploadImage
            .filter(_ => plugins("image"))
            .map(open =>
              ToolbarAction(
                "upload-image",
                labels.now(EditorMessages.uploadImage),
                () => enabled,
                open
              )
            ),
          Option.when(plugins("horizontalRule"))(
            command("rule", labels.now(EditorMessages.rule), RichText.InsertThematicBreak, ())
          )
        ).flatten
      ),
      ToolbarGroup(
        labels.now(EditorMessages.table),
        if (plugins("table"))
          Vector(
            inTable(
              "table-row-above",
              labels.now(EditorMessages.rowAbove),
              TableCommands.InsertRow,
              RowPosition.Above
            ),
            inTable(
              "table-row-below",
              labels.now(EditorMessages.rowBelow),
              TableCommands.InsertRow,
              RowPosition.Below
            ),
            inTable(
              "table-column-before",
              labels.now(EditorMessages.columnBefore),
              TableCommands.InsertColumn,
              ColumnPosition.Before
            ),
            inTable(
              "table-column-after",
              labels.now(EditorMessages.columnAfter),
              TableCommands.InsertColumn,
              ColumnPosition.After
            ),
            inTable(
              "table-delete-row",
              labels.now(EditorMessages.deleteRow),
              TableCommands.DeleteRow,
              ()
            ),
            inTable(
              "table-delete-column",
              labels.now(EditorMessages.deleteColumn),
              TableCommands.DeleteColumn,
              ()
            ),
            inTable(
              "table-delete",
              labels.now(EditorMessages.deleteTable),
              TableCommands.DeleteTable,
              ()
            )
          )
        else Vector.empty
      )
    ).filter(_.actions.nonEmpty)
  }

  def blockState(id: String, base: CommandState): CommandState = {
    def ancestors(start: NodeId): Vector[EditorNode] = {
      val result  = Vector.newBuilder[EditorNode]
      var current = Option(start)
      while (current.nonEmpty) {
        session.document.node(current.get).foreach(result += _)
        current = session.document.parentOf(current.get)
      }
      result.result()
    }
    val paths = session.selection.toVector.collect { case range: RangeSelection =>
      if (range.isCollapsed) Vector(ancestors(range.focus.owner))
      else RangeFormatting.runsIn(session.document, range).map(run => ancestors(run.id))
    }.flatten
    def pressed(test: Vector[EditorNode] => Boolean): CommandState = {
      val count = paths.count(test)
      base.copy(pressed =
        Some(if (count == 0) "false" else if (count == paths.size) "true" else "mixed")
      )
    }
    id match {
      case "paragraph" => pressed(_.exists(_.isInstanceOf[ParagraphNode]))
      case "heading-1" | "heading-2" | "heading-3" =>
        pressed(_.exists {
          case h: HeadingNode => h.level == HeadingLevel.fromInt(id.last.asDigit).get;
          case _              => false
        })
      case "quote"   => pressed(_.exists(_.isInstanceOf[QuoteNode]))
      case "unquote" =>
        base.copy(enabled = base.enabled && paths.exists(_.exists(_.isInstanceOf[QuoteNode])))
      case "indent" =>
        base.copy(enabled =
          base.enabled && paths.exists(
            _.collectFirst { case item: ListItemNode => item }
              .exists(item => session.document.indexOfChild(item.id).exists(_ > 0))
          )
        )
      case "outdent" =>
        base.copy(enabled = base.enabled && paths.exists(_.exists(_.isInstanceOf[ListItemNode])))
      case "code-block"  => pressed(_.exists(_.isInstanceOf[CodeBlockNode]))
      case "bullet-list" =>
        pressed(_.exists { case l: ListNode => l.kind == ListKind.Unordered; case _ => false })
      case "ordered-list" =>
        pressed(_.exists { case l: ListNode => l.kind == ListKind.Ordered; case _ => false })
      case _ => base
    }
  }
}

private[editor] object ControlToolbar {

  /** The plug-ins of a control that names none. */
  val defaultPlugins: Set[String] =
    Set("base", "heading", "list", "link", "image", "code", "horizontalRule")
}
