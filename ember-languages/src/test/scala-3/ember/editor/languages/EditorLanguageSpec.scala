package ember.editor.languages

import com.anjunar.scalaee.ui.i18n.{I18nLocale, I18nResolver, MessageCatalog}
import ember.editor.actions.{ActionText, RibbonText}
import ember.editor.autocorrect.AutoCorrectLabels
import ember.editor.control.EditorMessages
import ember.editor.handles.HandleText
import ember.editor.pageactions.*
import ember.editor.reviewactions.{ReviewAddition, ReviewText}
import ember.editor.templates.{TemplateAddition, TemplateLabels}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

final class EditorLanguageSpec extends AnyFunSuite with Matchers:

  /** Every label there is, in German: the one language whose labels are in the modules. */
  private val german: Map[String, String] =
    Vector(
      RibbonText.German,
      PageText.German,
      StoryText.German,
      MailingsText.German,
      ReviewText.German,
      HandleText.forLanguage("de"),
      AutoCorrectLabels.German,
      TemplateLabels.German,
      PageActions.ribbonTexts("de"),
      HeaderFooterActions.ribbonTexts("de"),
      ReferenceActions.ribbonTexts("de"),
      MailingsActions.ribbonTexts("de"),
      new ReviewAddition().ribbonTexts("de"),
      new TemplateAddition().ribbonTexts("de"),
      AutoCorrectLabels.ribbon("de")
    ).reduce(_ ++ _) ++ ActionText.German.keys.map(key => key -> ActionText.German(key))

  // A key tip is a letter of an English or German label, and a hyphen is for a word of theirs. Both
  // are made from the label where a language has none.
  private def needed(key: String): Boolean =
    !key.startsWith("keytip.") && !key.startsWith("hyphen.")

  private def placeholders(text: String): Int = "%s".r.findAllIn(text).size

  private val translated = EditorLanguage.all.filterNot(_ == German)

  translated.foreach { language =>
    test(s"${language.tag}: every label is there, with the places for its values") {
      val labels = language.labels
      german.keySet.filter(needed).diff(labels.keySet) shouldBe empty
      labels.keySet.diff(german.keySet) shouldBe empty
      labels.filter((_, text) => text.trim.isEmpty) shouldBe empty
      labels.filter((key, text) => placeholders(text) != placeholders(german(key))) shouldBe empty
    }

    test(s"${language.tag}: its text has the labels, its tag, and English for what is missing") {
      language.text("bold") shouldBe language.labels("bold")
      language.text.language shouldBe language.tag
      language.text("length-unit") shouldBe "cm"
    }
  }

  EditorLanguage.all.foreach { language =>
    test(s"${language.tag}: every message of the Markdown control is there once") {
      language.messages.map(_._1.key) should contain theSameElementsAs German.messages.map(_._1.key)
      language.messages.map(_._1.key).distinct should have size language.messages.size
      language.messages.filter((_, text) => text.trim.isEmpty) shouldBe empty
    }

    test(s"${language.tag}: a catalog takes the messages and fills in their values") {
      val locale    = I18nLocale(language.tag)
      val resolver  = new I18nResolver(MessageCatalog.translations(locale -> language.messages))
      val uploading = resolver.resolve(EditorMessages.uploading(3), locale)
      uploading should include("3")
      uploading should not include "{"
      val fallback = resolver.resolve(EditorMessages.markdownFallback("why"), locale)
      fallback should include("why")
      fallback should not include "{"
    }
  }

  test("a tag finds its language, whatever its region") {
    EditorLanguage.of("fr-CA") shouldBe Some(French)
    EditorLanguage.of("pt_BR") shouldBe Some(Portuguese)
    EditorLanguage.of("DE") shouldBe Some(German)
    EditorLanguage.of("zh-CN") shouldBe Some(ChineseSimplified)
    EditorLanguage.of("zh-Hant") shouldBe None
    EditorLanguage.of("en") shouldBe None
    EditorLanguage.text("en")("bold") shouldBe "Bold"
    EditorLanguage.text("xx")("bold") shouldBe "Bold"
    EditorLanguage.text("de")("bold") shouldBe ActionText.German("bold")
  }
