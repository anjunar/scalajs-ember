# Moving from scala-ee-ui-ember 3.2 to 3.3

3.3 is phase WL9 of [WORD-LEVEL-PLAN.md](WORD-LEVEL-PLAN.md): line numbers, hyphenation, floating pictures, text
boxes and table rows that break across pages, on the pages of both platforms, in Word's Layout group and in DOCX
files (section 5.7.10 of the plan). It adds to 3.2 and breaks nothing an application calls (section 4): code that
compiles against 3.2 compiles against 3.3 unchanged.

To move, change the version of every Ember artifact to 3.3.0 at once. Nothing else is needed: an application that
builds its Word profile with `Pages.profile()` and adds `PageActions` gets all of it.

## 1. What an application gets

**The model.** `ember-section` has the new vocabulary, registered by `SectionExtension` as before:

| Type | What it is |
| --- | --- |
| `LineNumbering`, `LineNumberRestart`, `SuppressLineNumbers` | Line numbers of a section, inherited by the sections after it as other page properties are; a paragraph that leaves itself out |
| `Hyphenation` | Automatic hyphenation of the document, on the first section's setup; `SuppressHyphenation` of `ember-format` leaves a paragraph out |
| `Floating`, `FloatAxis`, `FloatFrom`, `FloatAlign`, `FloatWrap`, `FloatDistances` | Where a picture or a text box floats and how the text goes around it, in its format |
| `TextBoxNode`, `TextBoxInsert`, `SectionCommands.InsertTextBox` | A text box: a box of a fixed size whose blocks are a story of its own |
| `SectionCommands.SetHyphenation` | Switches the document's hyphenation as one step |

A row breaks across pages unless its format says it keeps together (`RowKeepTogether` of `ember-format`), it is a
repeated header row, or its height is exact: Word's default, which 3.2's pages did not follow.

**The layout.** `ember-layout` computes beside the composer what the views draw (D-WL215 of the plan):
`LineNumbers.of` gives each page's numbered lines (`LineLabel`), `Floats.boxes` where each floating object stands
(`FloatBox`), `RowBands` the bands a row may break between. A measurer that is also a `FloatMeasurer` tells the
composer which bands of a block its floating objects keep free; a measurer without it composes as in 3.2. Both page
views are such measurers.

**The views.** The page views of `ember-page` and `ember-fx-page` draw line numbers, floating pictures, text boxes
and rows across pages without a change; the browser's hyphenates in the document's language. The flow views show
floating pictures in their line and a text box as a framed box of its text.

**The toolbar.** `PageActions`' Layout group gains Word's Line Numbers list with "Suppress for Current Paragraph",
the Hyphenation list, the Text Box button and Word's Wrap Text and Position lists for the selected picture. Their
labels are English and German (`PageText`), under the editor's `ActionText`.

**DOCX.** `ember-docx` reads and writes all of it where the profile has pages: `w:lnNumType` and
`w:suppressLineNumbers`, the hyphenation of `settings.xml` and `w:suppressAutoHyphens`, floating pictures
(`wp:anchor`) and Word's text boxes (`wps:txbx`). A profile without the nodes of `ember-section` keeps them in the
file's own form, as 3.2 did.

## 2. Modules and dependencies

No module is new. `ember-page-actions` and `ember-fx-page` depend on `ember-image` now. The controls,
`ember-document-formats` and the content profiles do not depend on a page module: the mail and text profiles pay
nothing for WL9.

## 3. Documents

A document of 3.3 can hold a node type 3.2 does not know, `TextBoxNode` (`ember.section.text-box/1`), and the
properties `ember.section.floating/1`, `ember.section.line-numbering/1`, `ember.section.suppress-line-numbers/1` and
`ember.section.hyphenation/1`. 3.2 refuses such a document under `UnknownNodePolicy.Strict`
(`DecodeError.UnknownNodeType`, `DecodeError.UnknownProperty`) and keeps those parts as unsupported ones under
`UnknownNodePolicy.Preserve`. A document without them is read by both, as before.

The HTML export writes a text box as an empty `span` without its text, as it writes a note's reference without the
note, and a floating picture in its line.

Applications that style the pages themselves meet new attributes and classes: `data-ember-hyphenate` on the root of
the pages where the document hyphenates, `data-ember-no-hyphens` on a paragraph that leaves itself out,
`data-ember-hyphen` on a run that ends a part inside a word, `data-ember-float` and `data-ember-float-behind` on a
floating picture, `.ember-text-box` for a text box on its page, `.ember-float-gap` for the room a float takes
between two fragments, and `.ember-page-line-numbers` for a page's numbers. On JavaFX the style classes are
`ember-fx-line-number`, `ember-fx-floating-picture`, `ember-fx-text-box` and `ember-fx-text-box-label`.

## 4. API

TASTy-MiMa compared every artifact of 3.2.0 with its 3.3.0 counterpart (plan, appendix V.6). It finds no problem in
anything an application can call: the two rows of `ember-docx` have six changed members each, all of types that are
`private[docx]` (`PictureRead`, `PictureWriter`, `ReadContext`), which no application can name. The constructor
`StoryViews(fields, labels)` of `ember-page`, which WL9 had replaced by one with a third parameter `pages`, is there
again beside it (F-WL9-3).

Everything else is new and additive:

* `ember-section`: the types of section 1, `SectionCommands.SetHyphenation` and `SectionCommands.InsertTextBox`,
  `PageProperties.paragraphTypes` and `PageProperties.pictureTypes`, the codecs of `SectionJsonCodecs` and
  `SectionHtml.textBox`.
* `ember-layout`: `LineNumbers`, `LineLabel`, `Floats`, `FloatBand`, `FloatBox`, `FloatingObject`, the trait
  `FloatMeasurer` and `RowBands`.
* `ember-page`: the text box view of `StoryViews` with its parameter `pages`, `PageView.textBoxPages` and the new
  names of `PageStyle`.
* `ember-fx-page`: `FxFloatingPicture`, `FxTextBoxAnchor`, `FxTextBoxLabel`, `FxTextBoxStory` and
  `FxPageColumn.textBoxes`.
* `ember-page-actions`: the Layout group's new entries of `PageActions`.

No open type has a new abstract member, and no case class of 3.2 a new field: a measurer written for 3.2 composes as
before, without floats.
