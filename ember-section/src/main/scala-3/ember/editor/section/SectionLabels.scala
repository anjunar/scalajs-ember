package ember.editor.section

/** The names of section breaks: the wire name a format writes, and the label the flow view shows on
  * a marker's line, in the languages Ember speaks (docs/WORD-LEVEL-PLAN.md, 5.2.3 and 5.12), else
  * in English. An application with other languages maps [[key]] through its own i18n.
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
    val words = wordsOf(language)
    val own   = variant match
      case HeaderFooterVariant.Default => 0
      case HeaderFooterVariant.First   => 1
      case HeaderFooterVariant.Even    => 2
    val kind = words(if role == HeaderFooterRole.Header then own else own + 3)
    if sections <= 1 then kind else s"$kind -${words(6)} $section-"

  /** The i18n key of a marker's label: `section.break.nextPage`, ... */
  def key(start: SectionStart): String = s"section.break.${wire(start)}"

  /** The label of a marker, as Word shows it in its draft view. */
  def label(start: SectionStart, language: String): String =
    wordsOf(language)(start match
      case SectionStart.NextPage   => 7
      case SectionStart.Continuous => 8
      case SectionStart.EvenPage   => 9
      case SectionStart.OddPage    => 10
      case SectionStart.NextColumn => 11)

  private def wordsOf(language: String): Vector[String] =
    words.getOrElse(language.toLowerCase.takeWhile(_.isLetter), words("en"))

  // The header of any page, the first and an even one, the footers, the section, and the breaks to
  // the next page, none, an even page, an odd page and the next column.
  private val words: Map[String, Vector[String]] = Map(
    "en" -> Vector(
      "Header",
      "First Page Header",
      "Even Page Header",
      "Footer",
      "First Page Footer",
      "Even Page Footer",
      "Section",
      "Section Break (Next Page)",
      "Section Break (Continuous)",
      "Section Break (Even Page)",
      "Section Break (Odd Page)",
      "Section Break (Next Column)"
    ),
    "de" -> Vector(
      "Kopfzeile",
      "Erste Kopfzeile",
      "Gerade Kopfzeile",
      "Fußzeile",
      "Erste Fußzeile",
      "Gerade Fußzeile",
      "Abschnitt",
      "Abschnittsumbruch (Nächste Seite)",
      "Abschnittsumbruch (Fortlaufend)",
      "Abschnittsumbruch (Gerade Seite)",
      "Abschnittsumbruch (Ungerade Seite)",
      "Abschnittsumbruch (Nächste Spalte)"
    ),
    "es" -> Vector(
      "Encabezado",
      "Encabezado de primera página",
      "Encabezado de página par",
      "Pie de página",
      "Pie de primera página",
      "Pie de página par",
      "Sección",
      "Salto de sección (Página siguiente)",
      "Salto de sección (Continuo)",
      "Salto de sección (Página par)",
      "Salto de sección (Página impar)",
      "Salto de sección (Columna siguiente)"
    ),
    "fr" -> Vector(
      "En-tête",
      "En-tête de première page",
      "En-tête de page paire",
      "Pied de page",
      "Pied de première page",
      "Pied de page paire",
      "Section",
      "Saut de section (page suivante)",
      "Saut de section (continu)",
      "Saut de section (page paire)",
      "Saut de section (page impaire)",
      "Saut de section (colonne suivante)"
    ),
    "it" -> Vector(
      "Intestazione",
      "Intestazione prima pagina",
      "Intestazione pagina pari",
      "Piè di pagina",
      "Piè di pagina prima pagina",
      "Piè di pagina pagina pari",
      "Sezione",
      "Interruzione di sezione (pagina successiva)",
      "Interruzione di sezione (continua)",
      "Interruzione di sezione (pagina pari)",
      "Interruzione di sezione (pagina dispari)",
      "Interruzione di sezione (colonna successiva)"
    ),
    "nl" -> Vector(
      "Koptekst",
      "Koptekst eerste pagina",
      "Koptekst even pagina",
      "Voettekst",
      "Voettekst eerste pagina",
      "Voettekst even pagina",
      "Sectie",
      "Sectie-einde (volgende pagina)",
      "Sectie-einde (doorlopend)",
      "Sectie-einde (even pagina)",
      "Sectie-einde (oneven pagina)",
      "Sectie-einde (volgende kolom)"
    ),
    "pl" -> Vector(
      "Nagłówek",
      "Nagłówek pierwszej strony",
      "Nagłówek strony parzystej",
      "Stopka",
      "Stopka pierwszej strony",
      "Stopka strony parzystej",
      "Sekcja",
      "Podział sekcji (następna strona)",
      "Podział sekcji (ciągły)",
      "Podział sekcji (strona parzysta)",
      "Podział sekcji (strona nieparzysta)",
      "Podział sekcji (następna kolumna)"
    ),
    "pt" -> Vector(
      "Cabeçalho",
      "Cabeçalho da primeira página",
      "Cabeçalho de página par",
      "Rodapé",
      "Rodapé da primeira página",
      "Rodapé de página par",
      "Seção",
      "Quebra de seção (próxima página)",
      "Quebra de seção (contínua)",
      "Quebra de seção (página par)",
      "Quebra de seção (página ímpar)",
      "Quebra de seção (próxima coluna)"
    ),
    "sv" -> Vector(
      "Sidhuvud",
      "Sidhuvud på första sidan",
      "Sidhuvud på jämna sidor",
      "Sidfot",
      "Sidfot på första sidan",
      "Sidfot på jämna sidor",
      "Avsnitt",
      "Avsnittsbrytning (nästa sida)",
      "Avsnittsbrytning (löpande)",
      "Avsnittsbrytning (jämn sida)",
      "Avsnittsbrytning (udda sida)",
      "Avsnittsbrytning (nästa kolumn)"
    ),
    "tr" -> Vector(
      "Üst bilgi",
      "İlk sayfa üst bilgisi",
      "Çift sayfa üst bilgisi",
      "Alt bilgi",
      "İlk sayfa alt bilgisi",
      "Çift sayfa alt bilgisi",
      "Bölüm",
      "Bölüm sonu (sonraki sayfa)",
      "Bölüm sonu (sürekli)",
      "Bölüm sonu (çift sayfa)",
      "Bölüm sonu (tek sayfa)",
      "Bölüm sonu (sonraki sütun)"
    ),
    "cs" -> Vector(
      "Záhlaví",
      "Záhlaví první stránky",
      "Záhlaví sudé stránky",
      "Zápatí",
      "Zápatí první stránky",
      "Zápatí sudé stránky",
      "Oddíl",
      "Konec oddílu (další stránka)",
      "Konec oddílu (průběžný)",
      "Konec oddílu (sudá stránka)",
      "Konec oddílu (lichá stránka)",
      "Konec oddílu (další sloupec)"
    ),
    "ru" -> Vector(
      "Верхний колонтитул",
      "Верхний колонтитул первой страницы",
      "Верхний колонтитул чётной страницы",
      "Нижний колонтитул",
      "Нижний колонтитул первой страницы",
      "Нижний колонтитул чётной страницы",
      "Раздел",
      "Разрыв раздела (со следующей страницы)",
      "Разрыв раздела (на текущей странице)",
      "Разрыв раздела (с чётной страницы)",
      "Разрыв раздела (с нечётной страницы)",
      "Разрыв раздела (со следующей колонки)"
    ),
    "uk" -> Vector(
      "Верхній колонтитул",
      "Верхній колонтитул першої сторінки",
      "Верхній колонтитул парної сторінки",
      "Нижній колонтитул",
      "Нижній колонтитул першої сторінки",
      "Нижній колонтитул парної сторінки",
      "Розділ",
      "Розрив розділу (з наступної сторінки)",
      "Розрив розділу (неперервний)",
      "Розрив розділу (з парної сторінки)",
      "Розрив розділу (з непарної сторінки)",
      "Розрив розділу (з наступної колонки)"
    ),
    "ja" -> Vector(
      "ヘッダー",
      "先頭ページのヘッダー",
      "偶数ページのヘッダー",
      "フッター",
      "先頭ページのフッター",
      "偶数ページのフッター",
      "セクション",
      "セクション区切り (次のページから新しいセクション)",
      "セクション区切り (現在の位置から新しいセクション)",
      "セクション区切り (偶数ページから新しいセクション)",
      "セクション区切り (奇数ページから新しいセクション)",
      "セクション区切り (次の段から新しいセクション)"
    ),
    "ko" -> Vector(
      "머리글",
      "첫 페이지 머리글",
      "짝수 페이지 머리글",
      "바닥글",
      "첫 페이지 바닥글",
      "짝수 페이지 바닥글",
      "구역",
      "구역 나누기(다음 페이지부터)",
      "구역 나누기(이어서)",
      "구역 나누기(짝수 페이지부터)",
      "구역 나누기(홀수 페이지부터)",
      "구역 나누기(다음 단부터)"
    ),
    "zh" -> Vector(
      "页眉",
      "首页页眉",
      "偶数页页眉",
      "页脚",
      "首页页脚",
      "偶数页页脚",
      "节",
      "分节符(下一页)",
      "分节符(连续)",
      "分节符(偶数页)",
      "分节符(奇数页)",
      "分节符(下一栏)"
    )
  )
