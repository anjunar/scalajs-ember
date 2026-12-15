package ember.editor.fxstandard

import ember.editor.fx.*

/** The JavaFX views of Ember's standard nodes, to pass to `FxDocumentView.create`.
  *
  * The counterpart of `ember-standard`'s view supports in the browser. Each group can be taken on
  * its own; [[support]] is all of them. An application adds views of its own nodes with `++`, and
  * puts a view ahead of a standard one to replace it: the first view registered for a node type
  * wins.
  */
object FxStandardViews:

  /** Paragraph, heading, quote, line break, thematic break, and the standard marks. */
  val richText: FxViewSupport = FxViewSupport(
    blocks = Seq(FxParagraphView, FxHeadingView, FxQuoteView, FxThematicBreakView),
    inlines = Seq(FxBreakView),
    marks = FxStandardMarks.styles
  )

  /** Ordered and unordered lists. */
  val lists: FxViewSupport = FxViewSupport(blocks = Seq(FxListView, FxListItemView))

  /** Links. */
  val links: FxViewSupport = FxViewSupport(inlines = Seq(FxLinkView))

  /** Inline images. */
  val images: FxViewSupport = FxViewSupport(inlines = Seq(FxImageView))

  /** Code blocks. */
  val code: FxViewSupport = FxViewSupport(blocks = Seq(FxCodeBlockView))

  /** Tables, and their cell selection. */
  val tables: FxViewSupport = FxViewSupport(
    blocks = Seq(FxTableView, FxTableRowView, FxTableCellView),
    selections = Seq(FxTableSelectionView)
  )

  /** Every standard view. */
  val support: FxViewSupport = richText ++ lists ++ links ++ images ++ code ++ tables
