# Moving from scala-ee-ui-ember 3.3 to 3.4

3.4 is phase WL10 of [WORD-LEVEL-PLAN.md](WORD-LEVEL-PLAN.md), the long tail: mail merge, compare documents,
AutoCorrect, document protection, ODT and a template gallery, headless and in the toolbars of both platforms
(section 5.13 of the plan). It adds to 3.3 and breaks nothing an application calls (section 4): code that compiles
against 3.3 compiles against 3.4, with one warning where an application matches the toolbar's dialog fields itself
(section 4).

To move, change the version of every Ember artifact to 3.4.0 at once. Each feature is an addition an application
puts into its editor's options; an editor without them works as in 3.3.

## 1. What an application gets

**Mail merge.** `ember-field` holds the recipients in the document's head (`MailMergeNode` with its `MergeData`) and
the record the merge fields show (`MergePreview`, derived); `FieldCommands.SetMergeData`, `PreviewMerge` and
`EndMailMerge` change them. The new module `ember-merge` makes the merged document (`MailMerge.merge`, every record
on pages of its own; `letters`, one document a record) and reads recipients from CSV or tab-separated text
(`MergeTable`). Word's Mailings group is `MailingsActions` of `ember-page-actions`:

```scala
DocumentEditorOptions(additions = Vector(PageActions, MailingsActions))
```

**Compare documents.** `Compare.documents(original, revised, author)` of `ember-review` gives the revised document
with the differences as tracked changes of one author. `CompareAddition` of `ember-review-actions` is Word's Compare
group; the versions come from the application (`DocumentVersions`; `DocumentVersions.asOpened()` compares with the
document as the editor opened it).

**AutoCorrect.** The new module `ember-autocorrect`: `AutoCorrect(settings, restructure)` holds an application's
options and says where it may make lists and links; `AutoCorrectAddition` corrects as the user types and has the
AutoCorrect Options dialog in the Proofing group. It works in any editor with rich text and formatting, the mail
editor too.

**Document protection.** `ProtectionNode` of `ember-review` is Word's Restrict Editing: read only, comments,
tracked changes or forms, enforced on the user's edits, undo and redo, with the password's hash as Word computes it.
`ProtectAddition` of `ember-review-actions` is the Protect group with its start and stop dialogs.

**ODT.** The new module `ember-odt` writes and reads OpenDocument text of the Word profile (`OdtExport.write`,
`OdtImport.read`), with the losses reported as DOCX reports them.

**Template gallery.** The new module `ember-templates`: `TemplateAddition` gives the Templates group, New from
Template and Styles from Template, over Ember's four templates in English and German and an application's own
(`TemplateGallery`); `Templates.applyStyles` gives a document a template's styles. `DocxTemplates` of `ember-docx`
reads and writes Word's `.dotx` files.

**DOCX.** `ember-docx` reads and writes `w:documentProtection` and the editable ranges a protection leaves; it
writes a template back as a template (`DocxTemplates`); a mail merge's recipients are a reported loss, its merge
fields are kept.

**Fixes everyone gets.** On the pages of a browser the caret keys go on in a table cell a page cuts, as in Word
(F-WL10-1); a date field in the body of the page views shows the date, a weekday field on Sundays Sunday, and a
paragraph beside a floating picture in the browser a number for each of its lines; accepting or rejecting a list or
a quote deleted or inserted whole takes it whole. The dialogs of Ember's additions name their buttons in the
editor's language.

## 2. Modules and dependencies

New: `ember-merge`, `ember-autocorrect`, `ember-odt` and `ember-templates`, each for Scala.js and the JVM, as
`com.anjunar:scala-ee-ui-ember-<module>`; 97 artifacts in all. `ember-page-actions` depends on `ember-merge`
now. The content profiles depend on none of the four: the mail and text profiles pay nothing for WL10 but what an
application adds (AutoCorrect).

## 3. Documents

A document of 3.4 can hold two head nodes 3.3 does not know: `MailMergeNode` (`ember.field.mail-merge/1`) and
`ProtectionNode` (`ember.review.protection/1`). 3.3 refuses such a document under `UnknownNodePolicy.Strict`
(`DecodeError.UnknownNodeType`) and keeps those parts as unsupported ones under `UnknownNodePolicy.Preserve`; it
does not enforce a protection it keeps so. A document without them is read by both, as before.

## 4. API

TASTy-MiMa compared every artifact of 3.3.0 with its 3.4.0 counterpart (plan, appendix W.11): no problem in any of
the 89. What it does not see, read from the diff:

* `FormField` of `ember-toolbar-core` has two new cases, `Lines` (a text of several lines) and `Secret` (a password
  that is not shown). Both toolbars draw them. An application that draws a `DialogForm` itself and matches its
  fields gets a warning that the match is not exhaustive, and should draw the two.
* The dialogs of Ember's additions (Mailings, Compare, Protect, AutoCorrect, Page Setup, References, Review) name
  their OK and Cancel buttons from the editor's `ActionText` (`ok`, `cancel`), so in German "OK" and
  "Abbrechen".
* The ZIP and XML layer of `ember-docx` (`Zip`, `Xml`, `XmlTree`, `Step`, `Text`, `DocxLoss`, `DocxDrawings`) is
  `private[editor]` instead of `private[docx]`, for `ember-odt`: still package-private, nothing for an application.

Everything else is new and additive:

* `ember-core`: `EditorSession.enqueueUpdate(meta)(body)`, an update after the one running with a label and history
  policy of its own (C-WL20).
* `ember-field`: `MailMergeNode`, `MergeData`, `MergePreview`, `MergePreviewValue`; `FieldCommands.SetMergeData`,
  `PreviewMerge` and `EndMailMerge`.
* `ember-merge`: `MailMerge`, `MergeError`, `MergeTable`, `MergeTableError`.
* `ember-page-actions`: `MailingsActions`, `MailingsText`, `RecordStep`.
* `ember-review`: `Compare`, `Comparison`, `CompareError`, `ComparedDocument`, `Untracked`; `ProtectionNode`,
  `EditingRestriction`, `ProtectionHash`, `ProtectionCommands`, `ProtectionRequest`, `ProtectionError`.
* `ember-review-actions`: `CompareAddition`, `CompareActions`, `DocumentVersion`, `DocumentVersions`,
  `ProtectAddition`, `ProtectActions`.
* `ember-autocorrect`, `ember-odt`, `ember-templates`: everything in them.
* `ember-docx`: `DocxTemplates`.

No open type has a new abstract member, and no case class of 3.3 a new field.
