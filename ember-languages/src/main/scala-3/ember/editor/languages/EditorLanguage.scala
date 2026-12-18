package ember.editor.languages

import com.anjunar.scalaee.ui.i18n.RuntimeMessage
import ember.editor.actions.ActionText

/** Ember's words in one language: the labels of the document editor, its ribbon and its additions,
  * and the messages of the Markdown control.
  */
trait EditorLanguage:

  /** The language's tag: `fr`, `zh`. */
  def tag: String

  /** The labels of the document actions, the ribbon, the dialogs and the additions, by key. A key
    * that is missing shows in English.
    */
  def labels: Map[String, String]

  /** The messages of the Markdown control, for the application's i18n catalog. */
  def messages: Vector[(RuntimeMessage, String)]

  /** The text a document editor takes in its options. */
  def text: ActionText = new ActionText(labels, tag)

object EditorLanguage:

  /** Every language beside English, which is what the labels and the messages are written in. */
  val all: Vector[EditorLanguage] = Vector(
    German,
    Spanish,
    French,
    Italian,
    Dutch,
    Polish,
    Portuguese,
    Swedish,
    Turkish,
    Czech,
    Russian,
    Ukrainian,
    Japanese,
    Korean,
    ChineseSimplified
  )

  /** The language of a tag such as `fr` or `fr-CA`, if it is one of [[all]]. Chinese is there in
    * simplified characters only: `zh-TW`, `zh-HK` and `zh-Hant` have none.
    */
  def of(tag: String): Option[EditorLanguage] =
    val parts = tag.toLowerCase.split("[-_]").toVector
    if parts.head == "zh" && parts.tail.exists(Set("tw", "hk", "mo", "hant")) then None
    else all.find(_.tag == parts.head)

  /** The labels for a tag, in English where there is no such language. */
  def text(tag: String): ActionText = of(tag).fold(ActionText.English)(_.text)
