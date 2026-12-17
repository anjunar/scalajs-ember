package ember.editor.page

import ember.editor.document.DocumentLabels
import org.scalajs.dom

/** The style sheet of the browser page view (docs/WORD-LEVEL-PLAN.md, 5.7.4).
  *
  * The sizes of pages, bodies and columns are the composer's and stand in each element's own style;
  * the rules here say what does not change from page to page.
  *
  * ==Pages==
  *
  * A page clips at its own edge, not at its body, so that a paragraph an input method composes in
  * may overflow its page box into the bottom margin until the composition ends. Off-screen pages
  * keep their DOM and skip their rendering (`content-visibility: auto`, F-WL2-9); the view changes
  * that property only around a composition, for the pages an input method's key finds the selection
  * on (D-WL128), and reads no rectangle in a page the engine skips. A column lays its blocks out as
  * a flex column, so that the space after one block and the space before the next add up as the
  * composer adds them, and do not collapse.
  *
  * ==Parts==
  *
  * The part of a block that a later page continues (`data-ember-continued`) has no space before, no
  * first-line indent and no label; the part that continues on the next page
  * (`data-ember-continues`) has no space after. A block that a natural page break put at the top of
  * a page leaves its space before out (`data-ember-page-top`), as Word does. Text in a page never
  * wraps other than in the flow view: `text-wrap-style: stable` keeps the lines before a page edge
  * independent of the text behind it.
  *
  * ==The last line before a page edge==
  *
  * A part of a justified paragraph that continues on the next page ends, more often than not, with
  * the space at which the paragraph's line broke. The other lines hang that space; the last line of
  * a block does not, so `text-align-last: justify` alone sets it one space short of the right edge
  * (F-WL2-7). So that line is made not the last one (`data-ember-justified`): a generated box of
  * full width and no height follows the text and takes a line of its own, and the part's bottom
  * margin of minus one line takes that line's height back. Nothing of it is in the DOM, and so
  * nothing of it can meet an input method or the selection.
  */
object PageStyle:

  /** The attribute of a part that a page before shows the beginning of. */
  val Continued: String = "data-ember-continued"

  /** The attribute of a part that the next page goes on with. */
  val Continues: String = "data-ember-continues"

  /** The attribute of a part of a justified paragraph that the next page goes on with: its last
    * line is set like the lines above it.
    */
  val Justified: String = "data-ember-justified"

  /** On the root of the pages and of the measuring box where the document hyphenates (WL9): the
    * columns hyphenate in the root's language (`lang`).
    */
  val Hyphenate: String = "data-ember-hyphenate"

  /** On a paragraph that leaves itself out of the document's hyphenation (WL9). */
  val NoHyphens: String = "data-ember-no-hyphens"

  /** On the last piece of a run where a part ends inside a word (WL9): it shows the hyphen the line
    * had in the whole block, which an engine does not draw at the end of a part's text.
    */
  val Hyphen: String = "data-ember-hyphen"

  /** On a floating picture (WL9): it leaves its line and stands where [[PageView]] places it. */
  val Float: String = "data-ember-float"

  /** On a floating picture the text stands over (WL9). */
  val FloatBehind: String = "data-ember-float-behind"

  /** On the one column of a page that has one: it stands in the body's flow rather than at a place.
    * A caret moved by the keys goes from line to line through the flow, and Firefox misses a line
    * in a positioned box at a page edge.
    */
  val InFlow: String = "data-ember-in-flow"

  /** The attribute of a block whose space before a natural page break left out. */
  val PageTop: String = "data-ember-page-top"

  /** The attribute of a page box: its number, from 1. */
  val PageAttribute: String = "data-ember-page"

  /** The attribute of a copy of a table's header row on a later page: never edited, never a node.
    */
  val HeaderCopy: String = "data-ember-header-copy"

  /** The attribute of a column with a line in the gap before it (`SectionColumns.separator`, WL6):
    * the line's place and length are the custom properties `--ember-column-line-left`, `-top` and
    * `-height`.
    */
  val ColumnLine: String = "data-ember-column-line"

  private val Owner = "data-ember-page-style"

  /** The rules, without the sizes of pages. */
  def rules(gap: Double, desk: String): String =
    s""".ember-pages{background:$desk;padding:${gap}px 0 0.02px 0;min-height:100%}
       |.ember-page{position:relative;box-sizing:border-box;margin:0 auto ${gap}px auto;
       |background:#fff;color:#000;color-scheme:light;box-shadow:0 1px 4px rgba(0,0,0,.3);overflow:hidden;
       |content-visibility:auto}
       |.ember-page-body{position:relative}
       |.ember-page-column{position:absolute;display:flex;flex-direction:column;align-items:stretch}
       |.ember-page-column[$InFlow]{position:static}
       |.ember-page-column>*{flex:none}
       |.ember-page-column *{text-wrap-style:stable}
       |.ember-page-column[$ColumnLine]::before{content:"";position:absolute;
       |left:var(--ember-column-line-left);top:var(--ember-column-line-top);
       |height:var(--ember-column-line-height);border-left:1px solid currentColor;pointer-events:none}
       |[$Continued]{margin-top:0!important;padding-top:0!important;text-indent:0!important}
       |[$Continues]{margin-bottom:0!important;padding-bottom:0!important}
       |[$PageTop]{margin-top:0!important}
       |[$Continues][$Justified]{margin-bottom:-1lh!important}
       |[$Continues][$Justified]::after{content:"";display:inline-block;width:100%;height:0;vertical-align:top}
       |[$Continued]::before{content:none!important}
       |li[$Continued]{list-style:none}
       |[$HeaderCopy]{user-select:none;-webkit-user-select:none}
       |[$Hyphenate] .ember-page-column{hyphens:auto;-webkit-hyphens:auto}
       |[$Hyphenate] [$NoHyphens]{hyphens:manual;-webkit-hyphens:manual}
       |[$Hyphen]::after{content:"-"}
       |.ember-page [$Float]{position:absolute;margin:0;max-width:none}
       |.ember-page [$FloatBehind]{z-index:-1}
       |.ember-text-box{position:absolute;box-sizing:border-box;overflow:hidden;background:#fff;
       |border:1px solid #000;padding:4.8px 9.6px}
       |.ember-float-gap{flex:none;user-select:none;-webkit-user-select:none}
       |.ember-page-line-numbers{position:absolute;width:0;height:0;pointer-events:none;
       |user-select:none;-webkit-user-select:none}
       |.ember-page-line-numbers>span{position:absolute;white-space:nowrap;text-align:right}
       |.ember-page-measure{position:absolute!important;left:-100000px;top:0;visibility:hidden;
       |pointer-events:none;contain:layout style;padding:0!important;margin:0!important;border:0!important}
       |.ember-page-measure .ember-pages{background:none;padding:0;min-height:0}
       |.ember-page-measure .ember-page{content-visibility:visible;box-shadow:none;margin:0;
       |overflow:visible;width:auto;height:auto}
       |.ember-page-measure .ember-page-body,.ember-page-measure .ember-page-column{position:static}
       |${DocumentLabels.rules}
       |@media print{.ember-pages{background:none;padding:0}
       |.ember-page{margin:0;box-shadow:none;content-visibility:visible;break-after:page}
       |.ember-page:last-child{break-after:auto}}
       |""".stripMargin.replace("\n", "")

  /** The name of the printed page of a size, for the `page` property of a page box: a sheet of its
    * size without margins, so that one page box fills one sheet (plan 5.7.7).
    */
  def sheetName(width: Double, height: Double): String =
    s"ember-${math.round(width * 100)}-${math.round(height * 100)}"

  /** The `@page` rules of the sizes of a view's pages; the first size is also the unnamed sheet's,
    * for an engine that does not know named pages.
    */
  def sheets(sizes: Iterable[(Double, Double)]): String =
    val named = sizes.map((width, height) =>
      s"@page ${sheetName(width, height)}{size:${width}px ${height}px;margin:0}"
    )
    val first = sizes.headOption.fold("@page{margin:0}")((width, height) =>
      s"@page{size:${width}px ${height}px;margin:0}"
    )
    (first +: named.toVector).mkString("\n")

  /** Puts the rules into the page's head once: the first page view writes them, the others find
    * them. A second view with another gap or desk colour sets its own on its root element.
    */
  def install(host: dom.Element, gap: Double, desk: String): Unit =
    Option(host.ownerDocument).foreach { page =>
      if page.querySelector(s"style[$Owner]") == null then
        Option(page.asInstanceOf[dom.HTMLDocument].head).foreach { head =>
          val created = page.createElement("style")
          created.setAttribute(Owner, "")
          created.textContent = rules(gap, desk)
          head.appendChild(created): Unit
        }
    }
