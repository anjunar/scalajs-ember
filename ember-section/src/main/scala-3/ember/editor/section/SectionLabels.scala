package ember.editor.section

/** The names of section breaks: the wire name a format writes, and the label the flow view shows on
  * a marker's line, in German and English (docs/WORD-LEVEL-PLAN.md, 5.2.3 and 5.12). An application
  * with other languages maps [[key]] through its own i18n.
  */
object SectionLabels:

  /** The name of a start as JSON and HTML write it: `nextPage`, `continuous`, ... */
  def wire(start: SectionStart): String =
    val text = start.toString
    text.take(1).toLowerCase + text.drop(1)

  /** The i18n key of a marker's label: `section.break.nextPage`, ... */
  def key(start: SectionStart): String = s"section.break.${wire(start)}"

  /** The label of a marker, as Word shows it in its draft view. */
  def label(start: SectionStart, language: String): String =
    val german = language.toLowerCase.startsWith("de")
    start match
      case SectionStart.NextPage =>
        if german then "Abschnittsumbruch (Nächste Seite)" else "Section Break (Next Page)"
      case SectionStart.Continuous =>
        if german then "Abschnittsumbruch (Fortlaufend)" else "Section Break (Continuous)"
      case SectionStart.EvenPage =>
        if german then "Abschnittsumbruch (Gerade Seite)" else "Section Break (Even Page)"
      case SectionStart.OddPage =>
        if german then "Abschnittsumbruch (Ungerade Seite)" else "Section Break (Odd Page)"
      case SectionStart.NextColumn =>
        if german then "Abschnittsumbruch (Nächste Spalte)" else "Section Break (Next Column)"
