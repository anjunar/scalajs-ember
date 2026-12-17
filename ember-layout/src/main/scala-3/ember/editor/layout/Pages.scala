package ember.editor.layout

import ember.editor.document.{DocumentProfile, ProfileAddition}
import ember.editor.field.{FieldExtension, FieldHtml, FieldJsonCodecs}
import ember.editor.note.{NoteExtension, NoteHtml, NoteJsonCodecs}
import ember.editor.section.{SectionExtension, SectionHtml, SectionJsonCodecs}

/** The pages as an addition to the Word profile (docs/WORD-LEVEL-PLAN.md, 5.12; D-WL77): the
  * extensions of sections, notes and fields (WL6), the JSON of their nodes and page properties, and
  * their HTML. The page views of both platforms hand it to the profile; a profile without it, the
  * mail profile, has no sections, notes or fields and pays nothing for them.
  */
object Pages:

  /** What the pages add to a profile. */
  val addition: ProfileAddition =
    ProfileAddition(
      "pages",
      generator =>
        Vector(SectionExtension(generator), NoteExtension(generator), FieldExtension(generator)),
      SectionJsonCodecs.json ++ NoteJsonCodecs.json ++ FieldJsonCodecs.json,
      SectionHtml.html ++ NoteHtml.html ++ FieldHtml.html
    )

  /** A profile like `base` with the pages added, unless it has them. */
  def profile(base: DocumentProfile = new DocumentProfile()): DocumentProfile =
    if base.additions.exists(_.name == addition.name) then base
    else new DocumentProfile(base.links, base.media, base.additions :+ addition)
