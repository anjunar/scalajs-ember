package ember.editor.list

import ember.editor.core.*
import ember.editor.format.*
import ember.editor.richtext.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

/** Numbering (docs/WORD-LEVEL-PLAN.md, 5.4): definitions, the labels the index derives, and the
  * commands; the property test of WL3, that [[NumberingIndex]] over random edits equals a
  * computation from scratch.
  */
final class NumberingSpec extends AnyFunSuite:

  import DefaultTemplate.{Bullets, Headings, Numbers, Outline}

  test("a label writes each level's counter in its format") {
    assert(NumberLabels.number(4, NumberFormat.LowerRoman) == "iv")
    assert(NumberLabels.number(1994, NumberFormat.UpperRoman) == "MCMXCIV")
    assert(NumberLabels.number(28, NumberFormat.LowerLetter) == "bb")
    assert(NumberLabels.number(3, NumberFormat.DecimalZero) == "03")
    val levels = Vector(
      NumberingLevel(NumberFormat.UpperRoman, "%1."),
      NumberingLevel(NumberFormat.Decimal, "%1.%2", legal = true),
      NumberingLevel(NumberFormat.LowerLetter, "(%3)")
    )
    assert(NumberLabels.label(levels, 0, Vector(4)) == "IV.")
    assert(NumberLabels.label(levels, 1, Vector(4, 2)) == "4.2")
    assert(NumberLabels.label(levels, 2, Vector(4, 2, 3)) == "(c)")
  }

  test("the toolbar's numbers number the selected paragraphs as one list") {
    val f = NumberingFixture("one", "two", "three")
    f.selectBlocks("one", "three")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    assert(f.labels == Vector("one" -> "1.", "two" -> "2.", "three" -> "3."))
    val list = f.document.childrenOf(f.root).flatMap(f.document.node).collectFirst {
      case list: ListNode => list
    }
    assert(list.exists(_.format.get(ListNumbering).contains(ListNumbering(Numbers))))
    assert(list.exists(_.kind == ListKind.Ordered))
  }

  test("a nested list takes the next level of the definition around it") {
    val f = NumberingFixture("one", "two", "three")
    f.selectBlocks("one", "three")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.caretIn("two")
    f.dispatch(ListCommands.Indent)
    assert(f.labels == Vector("one" -> "1.", "two" -> "a.", "three" -> "2."))
  }

  test("a multilevel list writes the levels above it") {
    val f = NumberingFixture("one", "two", "three", "four")
    f.selectBlocks("one", "four")
    f.dispatch(NumberingCommands.ApplyList, Outline)
    f.caretIn("two")
    f.dispatch(ListCommands.Indent)
    f.caretIn("three")
    f.dispatch(ListCommands.Indent)
    assert(f.labels == Vector("one" -> "1.", "two" -> "1.1.", "three" -> "1.2.", "four" -> "2."))
  }

  test("bullets show their character, and the same command takes the item out again") {
    val f = NumberingFixture("one", "two")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Bullets)
    assert(f.labels == Vector("one" -> "•", "two" -> "•"))
    f.caretIn("one")
    f.dispatch(NumberingCommands.ApplyList, Bullets)
    assert(f.labels == Vector("two" -> "•"))
  }

  test("another definition changes the list's look and its kind") {
    val f = NumberingFixture("one", "two")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Bullets)
    f.caretIn("one")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    assert(f.labels == Vector("one" -> "1.", "two" -> "2."))
  }

  test("numbered headings count through the document, and a deeper level starts again") {
    val f = NumberingFixture("A", "a1", "a2", "B", "b1")
    for (text, level) <- Vector("A" -> 1, "a1" -> 2, "a2" -> 2, "B" -> 1, "b1" -> 2) do
      f.caretIn(text)
      f.dispatch(RichText.SetHeading, HeadingLevel.fromInt(level))
    f.dispatch(NumberingCommands.NumberHeadings, Some(Headings))
    assert(f.labels == Vector("A" -> "1", "a1" -> "1.1", "a2" -> "1.2", "B" -> "2", "b1" -> "2.1"))
    f.dispatch(NumberingCommands.NumberHeadings, None)
    assert(f.labels.isEmpty)
  }

  test("a second-level heading before any first shows the unused level one below its start") {
    val f = NumberingFixture("x", "A")
    f.caretIn("x")
    f.dispatch(RichText.SetHeading, HeadingLevel.fromInt(2))
    f.caretIn("A")
    f.dispatch(RichText.SetHeading, HeadingLevel.fromInt(1))
    f.dispatch(NumberingCommands.NumberHeadings, Some(Headings))
    assert(f.labels == Vector("x" -> "0.1", "A" -> "1"))
  }

  test("a numbered paragraph restarts its counter, and continues once the restart is gone") {
    val f = NumberingFixture("a", "b", "c")
    f.selectBlocks("a", "c")
    f.dispatch(FormatCommands.SetBlockFormat, Numbering.Numbered(Numbers, 0))
    assert(f.labels.map(_._2) == Vector("1.", "2.", "3."))
    f.caretIn("c")
    f.dispatch(NumberingCommands.RestartNumbering, 1)
    assert(f.labels.map(_._2) == Vector("1.", "2.", "1."))
    f.dispatch(NumberingCommands.ContinueNumbering)
    assert(f.labels.map(_._2) == Vector("1.", "2.", "3."))
  }

  test("a second list starts again unless it continues") {
    val f = NumberingFixture("one", "two", "between", "three")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.caretIn("three")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    assert(f.labels == Vector("one" -> "1.", "two" -> "2.", "three" -> "1."))
    f.dispatch(NumberingCommands.ContinueNumbering)
    assert(f.labels == Vector("one" -> "1.", "two" -> "2.", "three" -> "3."))
    f.dispatch(NumberingCommands.RestartNumbering, 5)
    assert(f.labels == Vector("one" -> "1.", "two" -> "2.", "three" -> "5."))
  }

  test("a paragraph numbered after a list joins it, and a list that starts again stays apart") {
    // D-WL152: Word's restarted lists come in from a DOCX as lists side by side.
    val f = NumberingFixture("one", "two", "between", "three", "four", "five")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.caretIn("between")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    assert(lists(f).map(_.children.length) == Vector(3))
    f.caretIn("between")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.selectBlocks("three", "four")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.edit(_.remove(f.blockWith("between")): Unit)
    val second = lists(f).last
    f.edit(_.replace(second.id, second.copy(tight = false)): Unit)
    assert(lists(f).map(_.children.length) == Vector(2, 2))
    assert(f.labels.map(_._2) == Vector("1.", "2.", "1.", "2."))
    f.caretIn("three")
    f.dispatch(NumberingCommands.RestartNumbering, 3)
    assert(lists(f).map(_.children.length) == Vector(4))
    assert(f.labels.map(_._2) == Vector("1.", "2.", "3.", "4."))
  }

  private def lists(f: NumberingFixture): Vector[ListNode] =
    f.document.childrenOf(f.root).flatMap(f.document.node).collect { case list: ListNode => list }

  test("a block in a list item is numbered by its list only") {
    val f = NumberingFixture("one", "two")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.caretIn("one")
    f.dispatch(FormatCommands.SetBlockFormat, Numbering.Numbered(Outline, 2))
    val one = f.document.node(f.blockWith("one")).collect { case block: FormattedNode => block }
    assert(one.exists(!_.format.contains(Numbering.propertyId)))
    assert(f.labels == Vector("one" -> "1.", "two" -> "2."))
  }

  test("a list's blocks take the level's indents, and a later block of an item hangs nothing") {
    val f = NumberingFixture("one", "two")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    val context = f.resolver.contextOf(f.document)
    val first   = context.block(f.document, f.blockWith("two"))
    assert(first.indentStart == Length.twips(720))
    assert(first.firstLineIndent == Length.twips(-360))
    assert(first.numbering.contains(Numbering.Numbered(Numbers, 0)))
    // A second paragraph in the first item.
    val item = f.document.parentOf(f.blockWith("one")).get
    f.edit { tx =>
      val ids = generator(f)
      tx.insert(item, 1, ParagraphNode(ids._1, Vector.empty)): Unit
      tx.insert(ids._1, 0, TextNode(ids._2, "more")): Unit
    }
    val later = f.resolver.contextOf(f.document).block(f.document, f.blockWith("more"))
    assert(later.indentStart == Length.twips(720))
    assert(later.firstLineIndent == Length.zero)
    assert(later.numbering.isEmpty)
    assert(f.numbering.labelOf(f.blockWith("more")).isEmpty)
  }

  private def generator(f: NumberingFixture): (NodeId, NodeId) =
    val first  = f.generator.nextFor(f.document)
    val second = f.generator.next(id => f.document.contains(id) || id == first)
    (first, second)

  test("inserting an item names the items after it, whose labels changed") {
    val f = NumberingFixture("one", "two", "three")
    f.selectBlocks("one", "three")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    f.caretIn("one", 3)
    val commit = f.dispatch(RichText.InsertParagraph).commit
    assert(commit.invalidated.contains(f.blockWith("two")))
    assert(commit.invalidated.contains(f.blockWith("three")))
    assert(f.labels.map(_._2) == Vector("1.", "2.", "3.", "4."))
  }

  test("a keystroke in a numbered list keeps the index it had") {
    val f = NumberingFixture("one", "two")
    f.selectBlocks("one", "two")
    f.dispatch(NumberingCommands.ApplyList, Numbers)
    val before = f.numbering
    f.caretIn("two", 3)
    f.dispatch(RichText.InsertText, "!")
    assert(f.numbering eq before)
  }

  // -----------------------------------------------------------------------------------------
  // The property of WL3
  // -----------------------------------------------------------------------------------------

  private val definitions = Vector(Bullets, Numbers, Outline, Headings)

  private def caretSomewhere(f: NumberingFixture, random: Random): Unit =
    val runs = f.document.inDocumentOrder.collect { case run: TextNode => run }.toVector
    if runs.nonEmpty then
      val run = runs(random.nextInt(runs.size))
      f.edit(
        _.select(
          RangeSelection.caret(Point.textBefore(run.id, random.nextInt(run.text.length + 1)))
        ): Unit
      ): Unit

  private def rangeSomewhere(f: NumberingFixture, random: Random): Unit =
    val runs = f.document.inDocumentOrder.collect { case run: TextNode => run }.toVector
    if runs.nonEmpty then
      val a = runs(random.nextInt(runs.size))
      val b = runs(random.nextInt(runs.size))
      f.edit(
        _.select(
          RangeSelection(
            Point.textBefore(a.id, random.nextInt(a.text.length + 1)),
            Point.textBefore(b.id, random.nextInt(b.text.length + 1))
          )
        ): Unit
      ): Unit

  private def step(f: NumberingFixture, random: Random): Unit =
    if random.nextInt(3) == 0 then rangeSomewhere(f, random) else caretSomewhere(f, random)
    def definition = definitions(random.nextInt(definitions.size))
    random.nextInt(16) match
      case 0 | 1 => f.dispatch(NumberingCommands.ApplyList, definition): Unit
      case 2     => f.dispatch(ListCommands.Indent): Unit
      case 3     => f.dispatch(ListCommands.Outdent): Unit
      case 4     => f.dispatch(RichText.InsertParagraph): Unit
      case 5     => f.dispatch(RichText.DeleteBackward): Unit
      case 6     => f.dispatch(RichText.InsertText, "x"): Unit
      case 7     =>
        f.dispatch(
          FormatCommands.SetBlockFormat,
          Numbering.Numbered(definition, random.nextInt(4))
        ): Unit
      case 8 => f.dispatch(FormatCommands.SetBlockFormat, Numbering.Unnumbered): Unit
      case 9 =>
        f.dispatch(
          NumberingCommands.NumberHeadings,
          Option.when(random.nextBoolean())(Headings)
        ): Unit
      case 10 => f.dispatch(NumberingCommands.RestartNumbering, 1 + random.nextInt(3)): Unit
      case 11 => f.dispatch(NumberingCommands.ContinueNumbering): Unit
      case 12 => f.dispatch(RichText.SetHeading, HeadingLevel.fromInt(1 + random.nextInt(3))): Unit
      case 13 =>
        f.dispatch(NumberingCommands.ChangeLevel, if random.nextBoolean() then 1 else -1): Unit
      case 14 => f.dispatch(ListCommands.ToggleList, ListKind.Ordered): Unit
      case _  => f.dispatch(RichText.DeleteForward): Unit

  test("WL3: the numbering index over random edits equals a computation from scratch") {
    for seed <- 1 to 40 do
      val random = Random(seed)
      val f      = NumberingFixture(Vector.tabulate(8)(index => s"p$index")*)
      for round <- 1 to 40 do
        step(f, random)
        withClue(s"seed $seed, round $round: ") {
          val fresh = NumberingIndex.compute(f.document)
          assert(f.numbering.labels == fresh.labels)
          assert(f.numbering.members == fresh.members)
          assert(f.numbering == fresh)
        }
  }
