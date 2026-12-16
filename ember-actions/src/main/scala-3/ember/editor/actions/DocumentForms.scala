package ember.editor.actions

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.search.{FindReplace, SearchQuery}
import ember.editor.toolbar.*

/** The font and the paragraph dialog of the Word profile as forms ([[DialogForm]]): their fields
  * filled from the selection, and Apply turning the fields back into [[FontSettings]] and
  * [[ParagraphSettings]] for [[DocumentActions.applyFont]] and [[DocumentActions.applyParagraph]].
  * A field left as it was changes nothing; a field of a mixed selection stays mixed unless the user
  * sets it.
  */
object DocumentForms:

  private val Mixed = ""

  // ---------------------------------------------------------------------------------------------
  // Font
  // ---------------------------------------------------------------------------------------------

  private val underlineKinds: Vector[(String, UnderlineKind)] = Vector(
    "underline-single" -> UnderlineKind.Single,
    "underline-words"  -> UnderlineKind.Words,
    "underline-double" -> UnderlineKind.Double,
    "underline-thick"  -> UnderlineKind.Thick,
    "underline-dotted" -> UnderlineKind.Dotted,
    "underline-dashed" -> UnderlineKind.Dash,
    "underline-wave"   -> UnderlineKind.Wave
  )

  private def colorOptions(text: ActionText, none: String): Vector[FormOption] =
    FormOption("auto", text(none)) +:
      DocumentActions.colors.map(rgb => FormOption(f"#$rgb%06x", f"#$rgb%06x", Some(rgb)))

  private def colorValue(color: Color): String = color match
    case Color.Rgb(rgb, _) => f"#$rgb%06x"
    case _                 => "auto"

  private def check(value: Option[Boolean]): String = value.fold(Mixed)(_.toString)

  /** The font dialog for the selection of `actions`. */
  def font(actions: DocumentActions, text: ActionText): DialogForm =
    val before = actions.font
    val style  = (before.bold, before.italic) match
      case (Some(false), Some(false)) => "regular"
      case (Some(false), Some(true))  => "italic"
      case (Some(true), Some(false))  => "bold"
      case (Some(true), Some(true))   => "bold-italic"
      case _                          => Mixed
    val colors = colorOptions(text, "automatic")
    // A colour of the selection that is not in the list is offered as well, so that it shows.
    def withValue(options: Vector[FormOption], value: String): Vector[FormOption] =
      if value == Mixed || options.exists(_.value == value) then options
      else options :+ FormOption(value, value, Color.parseHex(value).map(_.value))
    val color          = before.color.fold(Mixed)(colorValue)
    val underlineColor = before.underlineColor.fold(Mixed)(colorValue)
    DialogForm(
      text("font"),
      Vector(
        FormSection(
          text("font"),
          Vector(
            FormField.Text(
              "family",
              text("font-family"),
              before.family.getOrElse(""),
              DocumentActions.fonts,
              columns = 18
            ),
            FormField.Choice(
              "style",
              text("font-style"),
              Vector("regular", "italic", "bold", "bold-italic").map(key =>
                FormOption(key, text(s"font-style-$key"))
              ),
              style
            ),
            FormField.Text(
              "size",
              text("font-size"),
              before.size.fold("")(size => Measures(text).number(size)),
              DocumentActions.sizes.map(size => Measures(text).number(size)),
              columns = 5
            ),
            FormField.Choice("color", text("text-color"), withValue(colors, color), color),
            FormField.Choice(
              "underline",
              text("underline-style"),
              FormOption("none", text("none")) +: underlineKinds.map((key, kind) =>
                FormOption(kind.toString, text(key))
              ),
              before.underline.fold(Mixed)(_.fold("none")(_.toString))
            ),
            FormField.Choice(
              "underline-color",
              text("underline-color"),
              withValue(colors, underlineColor),
              underlineColor
            )
          )
        ),
        FormSection(
          text("effects"),
          Vector(
            FormField.Check("strike", text("strike"), check(before.strike)),
            FormField.Check(
              "superscript",
              text("superscript"),
              check(before.script.map(_.contains(Script.Superscript)))
            ),
            FormField.Check(
              "subscript",
              text("subscript"),
              check(before.script.map(_.contains(Script.Subscript)))
            ),
            FormField.Check("small-caps", text("small-caps"), check(before.smallCaps)),
            FormField.Check("all-caps", text("all-caps"), check(before.allCaps)),
            FormField.Check("hidden", text("hidden"), check(before.hidden))
          )
        )
      ),
      values => applyFont(actions, text, before, values),
      apply = text("ok"),
      cancel = text("cancel")
    )

  private def applyFont(
      actions: DocumentActions,
      text: ActionText,
      before: FontSettings,
      values: Map[String, String]
  ): Either[EditorError, Unit] =
    val measures                           = Measures(text)
    def value(key: String)                 = values.getOrElse(key, Mixed).trim
    def flag(key: String): Option[Boolean] = value(key) match
      case "true"  => Some(true)
      case "false" => Some(false)
      case _       => None
    def color(key: String): Option[Color] = value(key) match
      case Mixed  => None
      case "auto" => Some(Color.Auto)
      case other  => Color.parseHex(other)
    val family = value("family")
    val size   = value("size")
    for
      family <-
        if family.isEmpty then Right(None)
        else if FontName.isValid(family) then Right(Some(family))
        else Left(ToolbarFailure(text("not-a-font", family)))
      size <-
        if size.isEmpty then Right(None)
        else
          DocumentActions
            .parsePoints(size)
            .map(Some(_))
            .toRight(ToolbarFailure(text("not-a-size", size)))
      result <-
        val (bold, italic) = value("style") match
          case "regular"     => (Some(false), Some(false))
          case "italic"      => (Some(false), Some(true))
          case "bold"        => (Some(true), Some(false))
          case "bold-italic" => (Some(true), Some(true))
          case _             => (before.bold, before.italic)
        val underline = value("underline") match
          case Mixed  => before.underline
          case "none" => Some(None)
          case kind   =>
            UnderlineKind.values.find(_.toString == kind).map(Some(_)).orElse(before.underline)
        val script = (flag("superscript"), flag("subscript")) match
          case (Some(true), _)            => Some(Some(Script.Superscript))
          case (_, Some(true))            => Some(Some(Script.Subscript))
          case (Some(false), Some(false)) => Some(None)
          case _                          => before.script
        val after = FontSettings(
          family = family.orElse(before.family),
          size = size.orElse(before.size),
          bold = bold,
          italic = italic,
          underline = underline,
          underlineColor = color("underline-color").orElse(before.underlineColor),
          color = color("color").orElse(before.color),
          strike = flag("strike").orElse(before.strike),
          script = script,
          smallCaps = flag("small-caps").orElse(before.smallCaps),
          allCaps = flag("all-caps").orElse(before.allCaps),
          hidden = flag("hidden").orElse(before.hidden)
        )
        actions.applyFont(before, after)
    yield result

  // ---------------------------------------------------------------------------------------------
  // Paragraph
  // ---------------------------------------------------------------------------------------------

  private val alignments: Vector[(String, Align)] = Vector(
    "align-start"   -> Align.Start,
    "align-center"  -> Align.Center,
    "align-end"     -> Align.End,
    "align-justify" -> Align.Justify
  )

  /** The paragraph dialog for the selection of `actions`. */
  def paragraph(actions: DocumentActions, text: ActionText): DialogForm =
    val before                                    = actions.paragraph
    val measures                                  = Measures(text)
    val unit                                      = measures.unit
    def length(value: Option[Length], in: String) = value.fold("")(measures.show(_, in))
    val special                                   = before.firstLine.map(first =>
      if first == Length.zero then "none" else if first.isNegative then "hanging" else "first-line"
    )
    val by = before.firstLine
      .filter(_ != Length.zero)
      .map(first => if first.isNegative then -first else first)
    val (rule, at) = before.lineSpacing match
      case None                                  => (Mixed, "")
      case Some(None)                            => ("single", "")
      case Some(Some(LineRule.Multiple(240)))    => ("single", "")
      case Some(Some(LineRule.Multiple(360)))    => ("one-and-half", "")
      case Some(Some(LineRule.Multiple(480)))    => ("double", "")
      case Some(Some(LineRule.Multiple(per240))) => ("multiple", measures.number(per240 / 240.0))
      case Some(Some(LineRule.AtLeast(height)))  => ("at-least", measures.show(height, "pt"))
      case Some(Some(LineRule.Exactly(height)))  => ("exactly", measures.show(height, "pt"))
    DialogForm(
      text("paragraph"),
      Vector(
        FormSection(
          text("general"),
          Vector(
            FormField.Choice(
              "alignment",
              text("alignment"),
              alignments.map((key, align) => FormOption(align.toString, text(key))),
              before.alignment.fold(Mixed)(_.toString)
            )
          )
        ),
        FormSection(
          text("indentation"),
          Vector(
            FormField.Text("indent-start", text("indent-start"), length(before.indentStart, unit)),
            FormField.Text("indent-end", text("indent-end"), length(before.indentEnd, unit)),
            FormField.Choice(
              "special",
              text("special"),
              Vector("none", "first-line", "hanging").map(key =>
                FormOption(key, text(s"special-$key"))
              ),
              special.getOrElse(Mixed)
            ),
            FormField.Text("by", text("by"), length(by, unit))
          )
        ),
        FormSection(
          text("spacing"),
          Vector(
            FormField.Text("space-before", text("space-before"), length(before.spaceBefore, "pt")),
            FormField.Text("space-after", text("space-after"), length(before.spaceAfter, "pt")),
            FormField.Choice(
              "line-rule",
              text("line-rule"),
              Vector("single", "one-and-half", "double", "at-least", "exactly", "multiple").map(
                key =>
                  FormOption(
                    key,
                    text(if key == "one-and-half" then "line-one-and-half" else s"line-$key")
                  )
              ),
              rule
            ),
            FormField.Text("line-at", text("at"), at),
            FormField.Check(
              "contextual",
              text("contextual-spacing"),
              check(before.contextualSpacing)
            )
          )
        )
      ),
      values => applyParagraph(actions, text, before, values),
      apply = text("ok"),
      cancel = text("cancel")
    )

  private def applyParagraph(
      actions: DocumentActions,
      text: ActionText,
      before: ParagraphSettings,
      values: Map[String, String]
  ): Either[EditorError, Unit] =
    val measures           = Measures(text)
    def value(key: String) = values.getOrElse(key, Mixed).trim
    def length(key: String, in: String, label: String): Either[EditorError, Option[Length]] =
      value(key) match
        case Mixed => Right(None)
        case typed =>
          measures
            .parse(typed, in)
            .map(Some(_))
            .toRight(ToolbarFailure(text("not-a-length", label)))
    val unit = measures.unit
    for
      start  <- length("indent-start", unit, text("indent-start"))
      end    <- length("indent-end", unit, text("indent-end"))
      by     <- length("by", unit, text("by"))
      spaceB <- length("space-before", "pt", text("space-before"))
      spaceA <- length("space-after", "pt", text("space-after"))
      rule   <- value("line-rule") match
        case Mixed          => Right(before.lineSpacing)
        case "single"       => Right(Some(Some(LineRule.Multiple(240))))
        case "one-and-half" => Right(Some(Some(LineRule.Multiple(360))))
        case "double"       => Right(Some(Some(LineRule.Multiple(480))))
        case "multiple"     =>
          measures
            .parseNumber(value("line-at"))
            .filter(lines => lines > 0 && lines <= 132)
            .map(lines => Some(Some(LineRule.Multiple(math.round(lines * 240).toInt))))
            .toRight(ToolbarFailure(text("not-a-number", text("at"))))
        case "at-least" | "exactly" =>
          measures
            .parse(value("line-at"), "pt")
            .filter(height => !height.isNegative && height != Length.zero)
            .map(height =>
              Some(
                Some(
                  if value("line-rule") == "exactly" then LineRule.Exactly(height)
                  else LineRule.AtLeast(height)
                )
              )
            )
            .toRight(ToolbarFailure(text("not-a-length", text("at"))))
        case _ => Right(before.lineSpacing)
      result <-
        def magnitude(length: Length) = if length.isNegative then -length else length
        val amount                    = by.orElse(before.firstLine.map(magnitude)).map(magnitude)
        val firstLine                 = value("special") match
          case "none"       => Some(Length.zero)
          case "first-line" => amount
          case "hanging"    => amount.map(length => -length)
          case _            => before.firstLine
        val contextual = value("contextual") match
          case "true"  => Some(true)
          case "false" => Some(false)
          case _       => before.contextualSpacing
        val after = ParagraphSettings(
          alignment = Align.values.find(_.toString == value("alignment")).orElse(before.alignment),
          indentStart = start.orElse(before.indentStart),
          indentEnd = end.orElse(before.indentEnd),
          firstLine = firstLine,
          spaceBefore = spaceB.orElse(before.spaceBefore),
          spaceAfter = spaceA.orElse(before.spaceAfter),
          lineSpacing = rule,
          contextualSpacing = contextual
        )
        actions.applyParagraph(before, after)
    yield result

  // ---------------------------------------------------------------------------------------------
  // Find and replace
  // ---------------------------------------------------------------------------------------------

  /** Word's Find and Replace dialog: what to find, what to replace it with, the search options, and
    * Find Next (Enter), Replace and Replace All. It stays open beside the document; its message
    * says which match is selected, or how many were replaced. Closing it hides the matches.
    */
  def find(actions: DocumentActions, search: FindReplace, text: ActionText): DialogForm =
    val query = search.query.getOrElse(SearchQuery(""))
    DialogForm(
      text("find-replace-title"),
      Vector(
        FormSection(
          text("find-replace-title"),
          Vector(
            FormField.Text("find", text("find-what"), actions.findText, columns = 30),
            FormField.Text("replace", text("replace-with"), actions.replacement, columns = 30)
          )
        ),
        FormSection(
          text("search-options"),
          Vector(
            FormField.Check("match-case", text("match-case"), query.matchCase.toString),
            FormField.Check("whole-words", text("whole-words"), query.wholeWord.toString),
            FormField.Check("regex", text("use-regex"), query.regex.toString)
          )
        )
      ),
      _ => Right(()),
      cancel = text("close"),
      actions = Vector(
        FormAction("replace", text("replace"), actions.replaceNext),
        FormAction("replace-all", text("replace-all"), actions.replaceAll),
        FormAction(
          "find-next",
          text("find-next"),
          values => actions.findNext(values),
          default = true
        )
      ),
      modal = false,
      closed = () => search.highlighted = false
    )
