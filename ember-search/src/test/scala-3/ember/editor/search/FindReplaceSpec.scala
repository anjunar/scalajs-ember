package ember.editor.search

import ember.editor.core.*
import ember.editor.decoration.*
import ember.editor.richtext.*
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** Find and replace over every story: what a query finds, how the matches follow edits, moving,
  * replacing one and all, and the matches as decorations.
  */
final class FindReplaceSpec extends AnyFlatSpec with Matchers:
  import SearchFixture.*

  private val ember = SearchQuery("ember")

  "A query" should "follow Word's options" in {
    ember.matchesIn("Ember, ember, EMBER, Embers").toOption.get.map(_.start) shouldBe Vector(
      0,
      7,
      14,
      21
    )
    ember
      .copy(matchCase = true)
      .matchesIn("Ember, ember")
      .toOption
      .get
      .map(_.start) shouldBe Vector(7)
    ember
      .copy(wholeWord = true)
      .matchesIn("Embers Ember-Suche ember_x")
      .toOption
      .get
      .map(_.start) shouldBe
      Vector(7)
    SearchQuery("a.c").matchesIn("abc a.c").toOption.get.map(_.start) shouldBe Vector(4)
    SearchQuery("a.c", regex = true).matchesIn("abc a.c").toOption.get.map(_.start) shouldBe Vector(
      0,
      4
    )
    SearchQuery("").matchesIn("x") shouldBe Left(SearchProblem.Empty)
    SearchQuery("(", regex = true)
      .matchesIn("x")
      .left
      .toOption
      .get shouldBe a[SearchProblem.InvalidPattern]
    // An empty match finds nothing and does not stop the search.
    SearchQuery("x*", regex = true)
      .matchesIn("axxb")
      .toOption
      .get
      .map(m => (m.start, m.end)) shouldBe
      Vector((1, 3))
  }

  "A search" should "find in every story: the body, then the stories in it, then the head's" in {
    val fixture = open()
    val found   = Search.find(fixture.document, ember).toOption.get
    found.map(_.story) shouldBe Vector(
      id("root"),
      id("root"),
      id("root"),
      id("root"),
      id("root"),
      id("n1"),
      id("header")
    )
    found.map(_.block) shouldBe Vector(
      id("p0"),
      id("p0"),
      id("p1"),
      id("p2"),
      id("p2"),
      id("n1p"),
      id("hp")
    )
    found.map(_.text) shouldBe Vector("Ember", "ember", "Ember", "Ember", "EMBER", "Ember", "Ember")
  }

  it should "find a match across runs, with points in the runs it starts and ends in" in {
    val fixture = open()
    val found   = Search.find(fixture.document, SearchQuery("e Ember-S")).toOption.get
    found should have size 1
    found.head.from shouldBe Point.Text(id("t1a"), 2, Affinity.After)
    found.head.to shouldBe Point.Text(id("t1c"), 2, Affinity.Before)
  }

  it should "stop at its limit and say so" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session, limit = 3)
    find.search(ember) shouldBe Right(3)
    find.truncated shouldBe true
    find.matches.map(_.block) shouldBe Vector(id("p0"), id("p0"), id("p1"))
  }

  "Next and previous" should "select the match after or before the caret, round the end" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(ember) shouldBe Right(7)
    fixture.caret("t0", 3)
    find.next().map(_.text) shouldBe Some("ember")
    fixture.session.selection shouldBe Some(find.current.get.selection)
    find.currentIndexOf shouldBe Some(1)
    find.next().map(_.block) shouldBe Some(id("p1"))
    find.previous().map(_.start) shouldBe Some(13)
    find.previous().map(_.start) shouldBe Some(0)
    // Before the first: the last, in the header.
    find.previous().map(_.block) shouldBe Some(id("hp"))
    find.next().map(_.block) shouldBe Some(id("p0"))
    // Moved away, the next one is the one after the caret, not after the old current.
    fixture.caret("t2", 3)
    find.next().map(_.text) shouldBe Some("EMBER")
  }

  "The matches" should "follow the document through edits" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(ember)
    fixture.caret("t2", 0)
    find.next().map(_.text) shouldBe Some("Ember")
    val current = find.current.get
    // Text before the current match moves it; one more match appears in the first paragraph.
    fixture.edit(_.spliceText(id("t0"), 0, 0, "Ember! "))
    find.matches should have size 8
    find.current.map(_.block) shouldBe Some(id("p2"))
    find.current.map(_.start) shouldBe Some(current.start)
    // Typing inside the current match ends it.
    fixture.edit(_.spliceText(id("t2"), 2, 0, "x"))
    find.current shouldBe None
    find.matches should have size 7
    // A new paragraph is found too.
    fixture.edit { tx =>
      tx.insert(
        id("root"),
        3,
        ParagraphNode(id("p3"), Vector(id("t3"))),
        Vector(TextNode(id("t3"), "noch ein ember"))
      )
    }
    find.matches.map(_.block) should contain(id("p3"))
    Search.find(fixture.document, ember).toOption.get shouldBe find.matches
  }

  "Replace" should "replace the selected match and go on to the next" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(ember)
    fixture.caret("t0", 0)
    // Not on a match yet: replace only finds.
    find.replace("Glut").map(_.map(_.start)) shouldBe Right(Some(0))
    fixture.text("t0") shouldBe "Ember sucht. ember findet."
    find.replace("Glut").map(_.map(_.text)) shouldBe Right(Some("ember"))
    fixture.text("t0") shouldBe "Glut sucht. ember findet."
    find.replace("Glut").map(_.map(_.block)) shouldBe Right(Some(id("p1")))
    fixture.text("t0") shouldBe "Glut sucht. Glut findet."
    find.matches should have size 5
  }

  it should "take the marks of the match's first character" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(SearchQuery("Ember-", matchCase = true))
    fixture.caret("t1a", 0)
    find.next()
    find.replace("Glut ")
    val runs = fixture.document.childrenOf(id("p1")).flatMap(fixture.document.node).collect {
      case text: TextNode => (text.text, text.marks.contains(StandardMarks.Strong.markId))
    }
    runs shouldBe Vector(("Die ", false), ("Glut ", true), ("Suche", false))
  }

  "Replace all" should "replace in every story in one undo step and keep the selection" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(ember)
    fixture.caret("t0", 6)
    val before = fixture.blocks
    find.replaceAll("Glut") shouldBe Right(7)
    fixture.blocks shouldBe Vector(
      "Glut sucht. Glut findet.",
      "Die Glut-Suche\uFFFC",
      "Gluts Ende, Glut.",
      "Eine Glut-Fussnote.",
      "Glut im Kopf"
    )
    fixture.session.selection shouldBe Some(RangeSelection.caret(Point.textAfter(id("t0"), 5)))
    find.matches shouldBe empty
    fixture.undo()
    fixture.blocks shouldBe before
    find.matches should have size 7
  }

  it should "put a regular expression's groups into the replacement" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(SearchQuery("(E)mber(s?)", matchCase = true, regex = true))
    find.replaceAll("[$1$2$$]") shouldBe Right(5)
    fixture.text("t0") shouldBe "[E$] sucht. ember findet."
    fixture.text("t2") shouldBe "[Es$] Ende, EMBER."
  }

  it should "delete with an empty replacement" in {
    val fixture = open()
    val find    = new FindReplace(fixture.session)
    find.search(SearchQuery(" ember", matchCase = true))
    find.replaceAll("") shouldBe Right(1)
    fixture.text("t0") shouldBe "Ember sucht. findet."
  }

  "The matches as decorations" should "mark every match, and the current one apart" in {
    val fixture = open()
    val layer   = DecorationLayer.attach(fixture.session)
    val find    = new FindReplace(fixture.session)
    layer.add(find)
    find.search(ember)
    def styles = layer.current.inline.map(_.style.name).sorted
    styles shouldBe Vector.fill(7)(DecorationStyle.SearchMatch.name)
    fixture.caret("t0", 0)
    find.next()
    styles shouldBe (DecorationStyle.SearchCurrent.name +: Vector.fill(6)(
      DecorationStyle.SearchMatch.name
    )).sorted
    // Through an edit, from the matches the search finds again.
    fixture.edit(_.spliceText(id("t2"), 0, 0, "ember "))
    layer.current.inline should have size 8
    find.clear()
    layer.current.isEmpty shouldBe true
    layer.dispose()
  }
