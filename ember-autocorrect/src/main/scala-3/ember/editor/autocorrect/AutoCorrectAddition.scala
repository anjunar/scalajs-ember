package ember.editor.autocorrect

import ember.editor.actions.{ActionText, DocumentRibbon, EditorAddition, EditorParts, RibbonAddition}
import ember.editor.core.*
import ember.editor.ribbon.*
import ember.editor.toolbar.*

/** Word's AutoCorrect Options as an editor addition (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, D-WL241):
  * a Proofing group with the options dialog, whose two sections are Word's AutoCorrect and
  * AutoFormat As You Type tabs. What it sets holds for every editor of `autoCorrect`.
  */
final class AutoCorrectAddition(autoCorrect: AutoCorrect)
    extends EditorAddition
    with RibbonAddition:

  override def ribbonTexts(language: String): Map[String, String] =
    AutoCorrectLabels.ribbon(language)

  /** Where the options go in a ribbon: the File tab, as Word has them under File, Options
    * (docs/RIBBON-PLAN.md, 6.3), last among its groups.
    */
  def ribbon(parts: EditorParts): RibbonFragment =
    DocumentRibbon
      .onFileTab(
        parts,
        new RibbonGroup(
          "options",
          parts.text("ribbon-group-options"),
          Vector(
            GroupLayout.of(
              Column.Tall(new Control.Button("autocorrect-options", ControlSize.Large))
            )
          ),
          icon = Some("tune")
        ),
        Place.Last
      )
      .withIcons(Map("autocorrect-options" -> "tune"))

  override def groups(
      session: EditorSession,
      text: ActionText,
      available: () => Boolean
  ): Vector[ToolbarGroup] =
    Vector(new AutoCorrectActions(autoCorrect, text).group)

/** The Proofing group with the AutoCorrect Options dialog. */
final class AutoCorrectActions(autoCorrect: AutoCorrect, base: ActionText):

  private val text = AutoCorrectLabels.over(base)

  private def check(key: String, value: Boolean): FormField =
    FormField.Check(key, text(key), value.toString)

  /** The options dialog over the options as they are now. */
  def optionsForm: DialogForm =
    val settings = autoCorrect.settings
    DialogForm(
      text("autocorrect-options"),
      Vector(
        FormSection(
          text("autocorrect"),
          Vector(
            check("two-initial-capitals", settings.twoInitialCapitals),
            check("sentence-capitals", settings.sentenceCapitals),
            check("cell-capitals", settings.cellCapitals),
            check("replace-as-you-type", settings.replace),
            FormField.Lines(
              "entries",
              text("entries"),
              AutoCorrectSettings.render(settings.entries),
              rows = 8,
              columns = 36
            ),
            FormField.Lines(
              "exceptions",
              text("exceptions"),
              settings.exceptions.mkString("\n"),
              rows = 4,
              columns = 36
            )
          )
        ),
        FormSection(
          text("autoformat"),
          Vector(
            check("smart-quotes", settings.quotes),
            check("dashes", settings.dashes),
            check("fractions", settings.fractions),
            check("ordinals", settings.ordinals),
            check("automatic-lists", settings.lists),
            check("automatic-links", settings.links)
          )
        )
      ),
      values => set(values),
      apply = text("ok"),
      cancel = text("cancel")
    )

  /** Sets the options from the dialog's values; a field the values leave out stays as it is. */
  def set(values: Map[String, String]): Either[EditorError, Unit] =
    val settings                      = autoCorrect.settings
    def on(key: String, was: Boolean) = values.get(key).filter(_.nonEmpty).fold(was)(_ == "true")
    autoCorrect.settings = settings.copy(
      twoInitialCapitals = on("two-initial-capitals", settings.twoInitialCapitals),
      sentenceCapitals = on("sentence-capitals", settings.sentenceCapitals),
      cellCapitals = on("cell-capitals", settings.cellCapitals),
      replace = on("replace-as-you-type", settings.replace),
      entries = values.get("entries").fold(settings.entries)(AutoCorrectSettings.parse),
      exceptions = values
        .get("exceptions")
        .fold(settings.exceptions)(_.split("\r?\n").toVector.map(_.trim).filter(_.nonEmpty)),
      quotes = on("smart-quotes", settings.quotes),
      dashes = on("dashes", settings.dashes),
      fractions = on("fractions", settings.fractions),
      ordinals = on("ordinals", settings.ordinals),
      lists = on("automatic-lists", settings.lists),
      links = on("automatic-links", settings.links)
    )
    Right(())

  /** The group: the options dialog, which is open in a read-only editor too. */
  def group: ToolbarGroup =
    ToolbarGroup(
      text("proofing"),
      Vector(
        ToolbarDialog(
          "autocorrect-options",
          text("autocorrect-options"),
          () => CommandState(true),
          () => Right(optionsForm)
        )
      )
    )

/** The labels of the options dialog, in English and German. They go under an editor's
  * [[ActionText]], whose own entries win.
  */
object AutoCorrectLabels:

  private val entries: Vector[(String, String, String)] = Vector(
    ("proofing", "Proofing", "Dokumentprüfung"),
    ("autocorrect-options", "AutoCorrect Options", "AutoKorrektur-Optionen"),
    ("autocorrect", "AutoCorrect", "AutoKorrektur"),
    ("autoformat", "AutoFormat As You Type", "AutoFormat während der Eingabe"),
    (
      "two-initial-capitals",
      "Correct TWo INitial CApitals",
      "ZWei GRoßbuchstaben am WOrtanfang korrigieren"
    ),
    (
      "sentence-capitals",
      "Capitalize first letter of sentences",
      "Jeden Satz mit einem Großbuchstaben beginnen"
    ),
    (
      "cell-capitals",
      "Capitalize first letter of table cells",
      "Jede Tabellenzelle mit einem Großbuchstaben beginnen"
    ),
    ("replace-as-you-type", "Replace text as you type", "Während der Eingabe ersetzen"),
    (
      "entries",
      "Replace (one a line: what you type, a space, what it becomes)",
      "Ersetzen (je Zeile: was Sie tippen, ein Leerzeichen, was daraus wird)"
    ),
    (
      "exceptions",
      "No capital after (one abbreviation a line)",
      "Kein Großbuchstabe nach (je Zeile eine Abkürzung)"
    ),
    (
      "smart-quotes",
      "\"Straight quotes\" with “smart quotes”",
      "\"Gerade\" Anführungszeichen durch „typografische“ ersetzen"
    ),
    ("dashes", "Hyphens (--) with dash (—)", "Bindestriche (--) durch Striche (—) ersetzen"),
    (
      "fractions",
      "Fractions (1/2) with fraction character (½)",
      "Brüche (1/2) durch Zeichen (½) ersetzen"
    ),
    ("ordinals", "Ordinals (1st) with superscript", "Englische Ordnungszahlen (1st) hochstellen"),
    (
      "automatic-lists",
      "Automatic bulleted and numbered lists",
      "Automatische Aufzählung und Nummerierung"
    ),
    (
      "automatic-links",
      "Internet and e-mail addresses with hyperlinks",
      "Internet- und E-Mail-Adressen durch Hyperlinks ersetzen"
    )
  )

  /** The labels in English. */
  val English: Map[String, String] = entries.map((key, english, _) => key -> english).toMap

  /** The labels in German. */
  val German: Map[String, String] = entries.map((key, _, german) => key -> german).toMap

  // The ribbon's words for the options: their group, their line of help, and where the German label
  // of the large button breaks.
  private val ribbonEntries: Vector[(String, String, String)] = Vector(
    ("ribbon-group-options", "Options", "Optionen"),
    (
      "tip.autocorrect-options",
      "What is corrected and formatted while you type.",
      "Was während der Eingabe korrigiert und formatiert wird."
    )
  )

  /** The words a ribbon needs for the options, with the labels. */
  def ribbon(language: String): Map[String, String] =
    val german = language == "de"
    (if german then German else English) ++
      ribbonEntries.map((key, english, other) => key -> (if german then other else english)) ++
      Option.when(german)("hyphen.AutoKorrektur-Optionen" -> "AutoKorrektur-\u00adOptionen")

  /** `text` with the labels of its language beneath it: German for `de`, else English. */
  def over(text: ActionText): ActionText =
    text.orElse(if text.language == "de" then German else English)
