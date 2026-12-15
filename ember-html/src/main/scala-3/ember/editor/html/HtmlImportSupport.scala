package ember.editor.html

import ember.editor.core.*

import scala.collection.mutable

/** The rules an import runs with, in order. */
final class HtmlImportSupport private (
    val profile: HtmlImportProfile,
    val rules: Vector[HtmlImportRule],
    val presentation: HtmlPresentationImport = HtmlPresentationImport.none
):

  /** The rule with the highest priority that recognises this element. */
  def ruleFor(element: HtmlFragment.Element): Option[HtmlImportRule] =
    rules.filter(_.handles(element)).sortBy(-_.priority).headOption

  def withRules(more: HtmlImportRule*): HtmlImportSupport =
    new HtmlImportSupport(profile, rules ++ more, presentation)

  /** The same rules, reading presentation as `reader` does (docs/WORD-LEVEL-PLAN.md, 5.3.6). */
  def withPresentation(reader: HtmlPresentationImport): HtmlImportSupport =
    new HtmlImportSupport(profile, rules, reader)

  /** The rules of both; the profile and the presentation reader of this one. */
  def ++(other: HtmlImportSupport): HtmlImportSupport =
    new HtmlImportSupport(profile, rules ++ other.rules, presentation)

object HtmlImportSupport:

  def of(profile: HtmlImportProfile, rules: HtmlImportRule*): HtmlImportSupport =
    new HtmlImportSupport(profile, rules.toVector)
