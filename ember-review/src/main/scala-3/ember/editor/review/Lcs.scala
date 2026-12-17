package ember.editor.review

import scala.collection.mutable

/** A longest common subsequence of two sequences of keys, as the pairs of positions it matches
  * (docs/WORD-LEVEL-PLAN.md, 5.13; D-WL233). The common start and end are matched first; what is
  * left is matched by a table of lengths while it has at most [[Cells]] cells, and beyond that by
  * the keys that occur once on each side, in the order both share (patience), and again between
  * them. A stretch with no such key is left unmatched: a long document compared with a wholly other
  * one is all deleted and inserted rather than slow.
  */
private[review] object Lcs:

  /** The largest table of lengths, in cells: 16 MB of memory at most. */
  val Cells: Long = 4_000_000L

  /** The matched pairs, in increasing order on both sides. */
  def pairs(a: Array[Int], b: Array[Int]): Vector[(Int, Int)] =
    val out = Vector.newBuilder[(Int, Int)]
    run(a, 0, a.length, b, 0, b.length, out)
    out.result()

  private def run(
      a: Array[Int],
      aFrom: Int,
      aTo: Int,
      b: Array[Int],
      bFrom: Int,
      bTo: Int,
      out: mutable.Builder[(Int, Int), Vector[(Int, Int)]]
  ): Unit =
    var start = 0
    while aFrom + start < aTo && bFrom + start < bTo && a(aFrom + start) == b(bFrom + start) do
      start += 1
    var end = 0
    while aTo - end > aFrom + start && bTo - end > bFrom + start &&
      a(aTo - 1 - end) == b(bTo - 1 - end)
    do end += 1
    (0 until start).foreach(k => out += ((aFrom + k, bFrom + k)))
    middle(a, aFrom + start, aTo - end, b, bFrom + start, bTo - end, out)
    (end - 1 to 0 by -1).foreach(k => out += ((aTo - 1 - k, bTo - 1 - k)))

  private def middle(
      a: Array[Int],
      aFrom: Int,
      aTo: Int,
      b: Array[Int],
      bFrom: Int,
      bTo: Int,
      out: mutable.Builder[(Int, Int), Vector[(Int, Int)]]
  ): Unit =
    val n = aTo - aFrom
    val m = bTo - bFrom
    if n == 0 || m == 0 then ()
    else if n.toLong * m <= Cells then table(a, aFrom, n, b, bFrom, m, out)
    else patience(a, aFrom, aTo, b, bFrom, bTo, out)

  private def table(
      a: Array[Int],
      aFrom: Int,
      n: Int,
      b: Array[Int],
      bFrom: Int,
      m: Int,
      out: mutable.Builder[(Int, Int), Vector[(Int, Int)]]
  ): Unit =
    val width   = m + 1
    val lengths = new Array[Int]((n + 1) * width)
    var i       = n - 1
    while i >= 0 do
      var j = m - 1
      while j >= 0 do
        lengths(i * width + j) =
          if a(aFrom + i) == b(bFrom + j) then lengths((i + 1) * width + j + 1) + 1
          else math.max(lengths((i + 1) * width + j), lengths(i * width + j + 1))
        j -= 1
      i -= 1
    i = 0
    var j = 0
    while i < n && j < m do
      if a(aFrom + i) == b(bFrom + j) then
        out += ((aFrom + i, bFrom + j))
        i += 1
        j += 1
      else if lengths((i + 1) * width + j) >= lengths(i * width + j + 1) then i += 1
      else j += 1

  private def patience(
      a: Array[Int],
      aFrom: Int,
      aTo: Int,
      b: Array[Int],
      bFrom: Int,
      bTo: Int,
      out: mutable.Builder[(Int, Int), Vector[(Int, Int)]]
  ): Unit =
    // key -> (count in a, position in a, count in b, position in b)
    val seen = mutable.HashMap.empty[Int, Array[Int]]
    (aFrom until aTo).foreach { i =>
      val entry = seen.getOrElseUpdate(a(i), Array(0, -1, 0, -1))
      entry(0) += 1
      entry(1) = i
    }
    (bFrom until bTo).foreach { j =>
      seen.get(b(j)).foreach { entry =>
        entry(2) += 1
        entry(3) = j
      }
    }
    val unique = seen.valuesIterator
      .filter(entry => entry(0) == 1 && entry(2) == 1)
      .map(entry => (entry(1), entry(3)))
      .toVector
      .sortBy(_._1)
    val anchors = increasing(unique)
    var lastA   = aFrom
    var lastB   = bFrom
    anchors.foreach { (i, j) =>
      run(a, lastA, i, b, lastB, j, out)
      out += ((i, j))
      lastA = i + 1
      lastB = j + 1
    }
    if anchors.nonEmpty then run(a, lastA, aTo, b, lastB, bTo, out)

  /** The longest run of pairs whose second positions increase, of pairs sorted by the first. */
  private def increasing(pairs: Vector[(Int, Int)]): Vector[(Int, Int)] =
    if pairs.isEmpty then Vector.empty
    else
      val tails    = mutable.ArrayBuffer.empty[Int] // index into pairs of the smallest tail
      val previous = Array.fill(pairs.length)(-1)
      pairs.indices.foreach { k =>
        val value = pairs(k)._2
        var low   = 0
        var high  = tails.length
        while low < high do
          val mid = (low + high) >>> 1
          if pairs(tails(mid))._2 < value then low = mid + 1 else high = mid
        if low > 0 then previous(k) = tails(low - 1)
        if low == tails.length then tails += k else tails(low) = k
      }
      var k      = tails.last
      val result = mutable.ArrayBuffer.empty[(Int, Int)]
      while k >= 0 do
        result += pairs(k)
        k = previous(k)
      result.reverseIterator.toVector
