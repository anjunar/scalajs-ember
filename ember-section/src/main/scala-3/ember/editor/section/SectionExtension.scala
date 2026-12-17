package ember.editor.section

import ember.editor.core.*
import ember.editor.richtext.RichText

/** Sections and the page vocabulary as an extension (docs/WORD-LEVEL-PLAN.md, 5.2.3): the two
  * section nodes with their headers and footers, text boxes, the page properties, the commands of
  * [[SectionCommands]], Backspace and Delete next to a section break, which take the break away as
  * one unit, and the [[SectionIndex]] that keeps the sections from one keystroke to the next.
  *
  * It depends on the format extension, whose head holds the first section. The Word profile adds
  * it, with [[SectionJsonCodecs.json]] and [[SectionHtml.html]], through its additions; the mail
  * profile leaves all three out (D-WL77).
  */
final class SectionExtension private (generator: NodeIdGenerator) extends Extension:

  val id: ExtensionId = SectionExtension.id

  override val dependsOn: Vector[ExtensionId] =
    Vector(ExtensionId("ember.rich-text"), ExtensionId("ember.format"))

  override def contribute: ExtensionContributions =
    ExtensionContributions(
      nodeTypes = Vector(SectionNode, FirstSectionNode, HeaderFooterNode, TextBoxNode),
      transforms = Vector(
        RichText.StoryNeedsBlock(HeaderFooterNode, generator),
        RichText.StoryNeedsBlock(TextBoxNode, generator)
      ),
      fields = Vector(SectionIndex),
      properties =
        PageProperties.types ++ PageProperties.paragraphTypes ++ PageProperties.pictureTypes,
      commands = Vector(
        CommandRegistration(SectionCommands.InsertSectionBreak)((scope, start) =>
          SectionEditing.insertBreak(scope, generator, start)
        ),
        CommandRegistration(SectionCommands.ChangePageSetup)((scope, change) =>
          SectionEditing.changePageSetup(scope, change)
        ),
        CommandRegistration(SectionCommands.SetSectionStart)((scope, start) =>
          SectionEditing.setStart(scope, start)
        ),
        CommandRegistration(SectionCommands.RemoveSectionBreak)((scope, marker) =>
          SectionEditing.remove(scope, marker)
        ),
        CommandRegistration(SectionCommands.EditHeaderFooter)((scope, target) =>
          SectionEditing.editHeaderFooter(scope, generator, target)
        ),
        CommandRegistration(SectionCommands.LinkHeaderFooter)((scope, link) =>
          SectionEditing.linkHeaderFooter(scope, generator, link)
        ),
        CommandRegistration(SectionCommands.RemoveHeaderFooter)((scope, target) =>
          SectionEditing.removeHeaderFooter(scope, target)
        ),
        CommandRegistration(SectionCommands.SetHyphenation)((scope, value) =>
          SectionEditing.setHyphenation(scope, value)
        ),
        CommandRegistration(SectionCommands.SetOddEvenPages)((scope, on) =>
          SectionEditing.setOddEvenPages(scope, on)
        ),
        CommandRegistration(SectionCommands.InsertTextBox)((scope, spec) =>
          TextBoxEditing.insert(scope, generator, spec)
        ),
        CommandRegistration(
          RichText.DeleteBackward,
          CommandPriority.High,
          (scope, _) => SectionEditing.deleteAround(scope, backward = true)
        ),
        CommandRegistration(
          RichText.DeleteForward,
          CommandPriority.High,
          (scope, _) => SectionEditing.deleteAround(scope, backward = false)
        )
      )
    )

object SectionExtension:

  val id: ExtensionId = ExtensionId("ember.section")

  def apply(generator: NodeIdGenerator): SectionExtension = new SectionExtension(generator)
