package ember.editor.field

/** The names of months and weekdays in a language, for a date pattern.
  *
  * @param months
  *   January first, in the form a date with a day has them: "18 grudnia 2026"
  * @param days
  *   Monday first
  * @param alone
  *   the months without a day: "grudzień 2026"; the same as [[months]] in most languages
  */
private[field] final case class DateNames(
    months: Vector[String],
    days: Vector[String],
    alone: Vector[String]
):

  /** The first three letters, except where a name is a number or a sign with its counter. */
  def short(name: String): String =
    if name.exists(letter => letter >= 0x3000) then name else name.take(3)

private[field] object DateNames:

  private def words(text: String): Vector[String] = text.split(' ').toVector

  private def names(months: String, days: String, alone: String = ""): DateNames =
    DateNames(words(months), words(days), words(if alone.isEmpty then months else alone))

  /** The names in the language of a tag such as `de` or `de-AT`; in English for any other. */
  def of(language: String): DateNames =
    byLanguage.getOrElse(language.toLowerCase.takeWhile(_.isLetter), english)

  private val english = names(
    "January February March April May June July August September October November December",
    "Monday Tuesday Wednesday Thursday Friday Saturday Sunday"
  )

  private val byLanguage: Map[String, DateNames] = Map(
    "de" -> names(
      "Januar Februar März April Mai Juni Juli August September Oktober November Dezember",
      "Montag Dienstag Mittwoch Donnerstag Freitag Samstag Sonntag"
    ),
    "es" -> names(
      "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre",
      "lunes martes miércoles jueves viernes sábado domingo"
    ),
    "fr" -> names(
      "janvier février mars avril mai juin juillet août septembre octobre novembre décembre",
      "lundi mardi mercredi jeudi vendredi samedi dimanche"
    ),
    "it" -> names(
      "gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre novembre dicembre",
      "lunedì martedì mercoledì giovedì venerdì sabato domenica"
    ),
    "nl" -> names(
      "januari februari maart april mei juni juli augustus september oktober november december",
      "maandag dinsdag woensdag donderdag vrijdag zaterdag zondag"
    ),
    "pl" -> names(
      "stycznia lutego marca kwietnia maja czerwca lipca sierpnia września października listopada grudnia",
      "poniedziałek wtorek środa czwartek piątek sobota niedziela",
      "styczeń luty marzec kwiecień maj czerwiec lipiec sierpień wrzesień październik listopad grudzień"
    ),
    "pt" -> names(
      "janeiro fevereiro março abril maio junho julho agosto setembro outubro novembro dezembro",
      "segunda-feira terça-feira quarta-feira quinta-feira sexta-feira sábado domingo"
    ),
    "sv" -> names(
      "januari februari mars april maj juni juli augusti september oktober november december",
      "måndag tisdag onsdag torsdag fredag lördag söndag"
    ),
    "tr" -> names(
      "Ocak Şubat Mart Nisan Mayıs Haziran Temmuz Ağustos Eylül Ekim Kasım Aralık",
      "Pazartesi Salı Çarşamba Perşembe Cuma Cumartesi Pazar"
    ),
    "cs" -> names(
      "ledna února března dubna května června července srpna září října listopadu prosince",
      "pondělí úterý středa čtvrtek pátek sobota neděle",
      "leden únor březen duben květen červen červenec srpen září říjen listopad prosinec"
    ),
    "ru" -> names(
      "января февраля марта апреля мая июня июля августа сентября октября ноября декабря",
      "понедельник вторник среда четверг пятница суббота воскресенье",
      "январь февраль март апрель май июнь июль август сентябрь октябрь ноябрь декабрь"
    ),
    "uk" -> names(
      "січня лютого березня квітня травня червня липня серпня вересня жовтня листопада грудня",
      "понеділок вівторок середа четвер п’ятниця субота неділя",
      "січень лютий березень квітень травень червень липень серпень вересень жовтень листопад грудень"
    ),
    "ja" -> names(
      "1月 2月 3月 4月 5月 6月 7月 8月 9月 10月 11月 12月",
      "月曜日 火曜日 水曜日 木曜日 金曜日 土曜日 日曜日"
    ),
    "ko" -> names(
      "1월 2월 3월 4월 5월 6월 7월 8월 9월 10월 11월 12월",
      "월요일 화요일 수요일 목요일 금요일 토요일 일요일"
    ),
    "zh" -> names(
      "一月 二月 三月 四月 五月 六月 七月 八月 九月 十月 十一月 十二月",
      "星期一 星期二 星期三 星期四 星期五 星期六 星期日"
    )
  )
