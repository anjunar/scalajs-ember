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

  /** The name of a role as JSON and HTML write it: `header`, `footer`. */
  def wire(role: HeaderFooterRole): String =
    val text = role.toString
    text.take(1).toLowerCase + text.drop(1)

  /** The name of a variant as JSON and HTML write it: `default`, `first`, `even`. */
  def wire(variant: HeaderFooterVariant): String =
    val text = variant.toString
    text.take(1).toLowerCase + text.drop(1)

  /** The label of a header or footer area in a page view, as Word shows it while it is edited:
    * "Header", "First Page Header -Section 2-", ...
    */
  def label(
      role: HeaderFooterRole,
      variant: HeaderFooterVariant,
      section: Int,
      sections: Int,
      language: String
  ): String =
    val german = language.toLowerCase.startsWith("de")
    val kind   = (role, variant, german) match
      case (HeaderFooterRole.Header, HeaderFooterVariant.Default, false) => "Header"
      case (HeaderFooterRole.Header, HeaderFooterVariant.First, false)   => "First Page Header"
      case (HeaderFooterRole.Header, HeaderFooterVariant.Even, false)    => "Even Page Header"
      case (HeaderFooterRole.Footer, HeaderFooterVariant.Default, false) => "Footer"
      case (HeaderFooterRole.Footer, HeaderFooterVariant.First, false)   => "First Page Footer"
      case (HeaderFooterRole.Footer, HeaderFooterVariant.Even, false)    => "Even Page Footer"
      case (HeaderFooterRole.Header, HeaderFooterVariant.Default, true)  => "Kopfzeile"
      case (HeaderFooterRole.Header, HeaderFooterVariant.First, true)    => "Erste Kopfzeile"
      case (HeaderFooterRole.Header, HeaderFooterVariant.Even, true)     => "Gerade Kopfzeile"
      case (HeaderFooterRole.Footer, HeaderFooterVariant.Default, true)  => "Fußzeile"
      case (HeaderFooterRole.Footer, HeaderFooterVariant.First, true)    => "Erste Fußzeile"
      case (HeaderFooterRole.Footer, HeaderFooterVariant.Even, true)     => "Gerade Fußzeile"
    if sections <= 1 then kind
    else if german then s" -Abschnitt   /** The i18n key of a marker's label-"
    else s" -Section   /** The i18n key of a marker's label-"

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
