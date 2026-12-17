package ember.editor.review

/** The digests Word names for a protection password (docs/WORD-LEVEL-PLAN.md, 5.13; D-WL243):
  * SHA-1, SHA-256, SHA-384 and SHA-512, written out because Scala.js has no `MessageDigest`. The
  * constants are computed from the primes as the standard defines them, not copied.
  */
private[review] object Sha:

  /** The digest of `data` with the algorithm Word names, if it is one of the four. */
  def digest(algorithm: String, data: Array[Byte]): Option[Array[Byte]] =
    algorithm.toUpperCase.replace("_", "-") match
      case "SHA-1" | "SHA1"     => Some(sha1(data))
      case "SHA-256" | "SHA256" => Some(sha256(data))
      case "SHA-384" | "SHA384" => Some(sha512(data, Sha384Initial).take(48))
      case "SHA-512" | "SHA512" => Some(sha512(data, Sha512Initial))
      case _                    => None

  // ---------------------------------------------------------------------------------------
  // The constants: fractional parts of square and cube roots of the first primes
  // ---------------------------------------------------------------------------------------

  private def primes(count: Int): Vector[Int] =
    LazyList
      .from(2)
      .filter(n => (2 to math.sqrt(n.toDouble).toInt).forall(n % _ != 0))
      .take(count)
      .toVector

  private def root(value: BigInt, degree: Int): BigInt =
    // Newton's method on integers, from above.
    var x    = BigInt(1) << ((value.bitLength + degree - 1) / degree + 1)
    var done = false
    while !done do
      val next = ((degree - 1) * x + value / x.pow(degree - 1)) / degree
      if next >= x then done = true else x = next
    x

  /** The first `bits` bits of the fractional part of the `degree`th root of each prime. */
  private def fractions(of: Vector[Int], degree: Int, bits: Int): Vector[BigInt] =
    val mask = (BigInt(1) << bits) - 1
    of.map(prime => root(BigInt(prime) << (bits * degree), degree) & mask)

  private val Sha256K: Array[Int] = fractions(primes(64), 3, 32).map(_.toInt).toArray

  private val Sha256Initial: Array[Int] = fractions(primes(8), 2, 32).map(_.toInt).toArray

  private val Sha512K: Array[Long] = fractions(primes(80), 3, 64).map(_.toLong).toArray

  private val Sha512Initial: Array[Long] = fractions(primes(8), 2, 64).map(_.toLong).toArray

  private val Sha384Initial: Array[Long] =
    fractions(primes(16).drop(8), 2, 64).map(_.toLong).toArray

  // ---------------------------------------------------------------------------------------
  // Padding
  // ---------------------------------------------------------------------------------------

  /** `data` padded to whole blocks of `block` bytes, its length in bits at the end. */
  private def padded(data: Array[Byte], block: Int, lengthBytes: Int): Array[Byte] =
    val total = ((data.length + 1 + lengthBytes + block - 1) / block) * block
    val out   = new Array[Byte](total)
    System.arraycopy(data, 0, out, 0, data.length)
    out(data.length) = 0x80.toByte
    val bits = data.length.toLong * 8
    var i    = 0
    while i < 8 do
      out(total - 1 - i) = (bits >>> (8 * i)).toByte
      i += 1
    out

  private def int(bytes: Array[Byte], at: Int): Int =
    ((bytes(at) & 0xff) << 24) | ((bytes(at + 1) & 0xff) << 16) | ((bytes(at + 2) & 0xff) << 8) |
      (bytes(at + 3) & 0xff)

  private def long(bytes: Array[Byte], at: Int): Long =
    (int(bytes, at).toLong << 32) | (int(bytes, at + 4).toLong & 0xffffffffL)

  // ---------------------------------------------------------------------------------------
  // SHA-1
  // ---------------------------------------------------------------------------------------

  private def sha1(data: Array[Byte]): Array[Byte] =
    val message = padded(data, 64, 8)
    val h       = Array(0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476, 0xc3d2e1f0)
    val w       = new Array[Int](80)
    var block   = 0
    while block < message.length do
      var t = 0
      while t < 16 do
        w(t) = int(message, block + 4 * t)
        t += 1
      while t < 80 do
        w(t) = Integer.rotateLeft(w(t - 3) ^ w(t - 8) ^ w(t - 14) ^ w(t - 16), 1)
        t += 1
      var a = h(0)
      var b = h(1)
      var c = h(2)
      var d = h(3)
      var e = h(4)
      t = 0
      while t < 80 do
        val f =
          if t < 20 then (b & c) | (~b & d)
          else if t < 40 || t >= 60 then b ^ c ^ d
          else (b & c) | (b & d) | (c & d)
        val k =
          if t < 20 then 0x5a827999
          else if t < 40 then 0x6ed9eba1
          else if t < 60 then 0x8f1bbcdc
          else 0xca62c1d6
        val next = Integer.rotateLeft(a, 5) + f + e + k + w(t)
        e = d
        d = c
        c = Integer.rotateLeft(b, 30)
        b = a
        a = next
        t += 1
      h(0) += a
      h(1) += b
      h(2) += c
      h(3) += d
      h(4) += e
      block += 64
    h.flatMap(word =>
      Array((word >>> 24).toByte, (word >>> 16).toByte, (word >>> 8).toByte, word.toByte)
    )

  // ---------------------------------------------------------------------------------------
  // SHA-256
  // ---------------------------------------------------------------------------------------

  private def sha256(data: Array[Byte]): Array[Byte] =
    val message = padded(data, 64, 8)
    val h       = Sha256Initial.clone()
    val w       = new Array[Int](64)
    var block   = 0
    while block < message.length do
      var t = 0
      while t < 16 do
        w(t) = int(message, block + 4 * t)
        t += 1
      while t < 64 do
        val s0 = Integer.rotateRight(w(t - 15), 7) ^ Integer.rotateRight(w(t - 15), 18) ^
          (w(t - 15) >>> 3)
        val s1 = Integer.rotateRight(w(t - 2), 17) ^ Integer.rotateRight(w(t - 2), 19) ^
          (w(t - 2) >>> 10)
        w(t) = w(t - 16) + s0 + w(t - 7) + s1
        t += 1
      var a  = h(0)
      var b  = h(1)
      var c  = h(2)
      var d  = h(3)
      var e  = h(4)
      var f  = h(5)
      var g  = h(6)
      var hh = h(7)
      t = 0
      while t < 64 do
        val s1 =
          Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25)
        val ch = (e & f) ^ (~e & g)
        val t1 = hh + s1 + ch + Sha256K(t) + w(t)
        val s0 =
          Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22)
        val maj = (a & b) ^ (a & c) ^ (b & c)
        val t2  = s0 + maj
        hh = g
        g = f
        f = e
        e = d + t1
        d = c
        c = b
        b = a
        a = t1 + t2
        t += 1
      h(0) += a
      h(1) += b
      h(2) += c
      h(3) += d
      h(4) += e
      h(5) += f
      h(6) += g
      h(7) += hh
      block += 64
    h.flatMap(word =>
      Array((word >>> 24).toByte, (word >>> 16).toByte, (word >>> 8).toByte, word.toByte)
    )

  // ---------------------------------------------------------------------------------------
  // SHA-512 and SHA-384
  // ---------------------------------------------------------------------------------------

  private def sha512(data: Array[Byte], initial: Array[Long]): Array[Byte] =
    val message = padded(data, 128, 16)
    val h       = initial.clone()
    val w       = new Array[Long](80)
    var block   = 0
    while block < message.length do
      var t = 0
      while t < 16 do
        w(t) = long(message, block + 8 * t)
        t += 1
      while t < 80 do
        val s0 = java.lang.Long.rotateRight(w(t - 15), 1) ^
          java.lang.Long.rotateRight(w(t - 15), 8) ^ (w(t - 15) >>> 7)
        val s1 = java.lang.Long.rotateRight(w(t - 2), 19) ^
          java.lang.Long.rotateRight(w(t - 2), 61) ^ (w(t - 2) >>> 6)
        w(t) = w(t - 16) + s0 + w(t - 7) + s1
        t += 1
      var a  = h(0)
      var b  = h(1)
      var c  = h(2)
      var d  = h(3)
      var e  = h(4)
      var f  = h(5)
      var g  = h(6)
      var hh = h(7)
      t = 0
      while t < 80 do
        val s1 = java.lang.Long.rotateRight(e, 14) ^ java.lang.Long.rotateRight(e, 18) ^
          java.lang.Long.rotateRight(e, 41)
        val ch = (e & f) ^ (~e & g)
        val t1 = hh + s1 + ch + Sha512K(t) + w(t)
        val s0 = java.lang.Long.rotateRight(a, 28) ^ java.lang.Long.rotateRight(a, 34) ^
          java.lang.Long.rotateRight(a, 39)
        val maj = (a & b) ^ (a & c) ^ (b & c)
        val t2  = s0 + maj
        hh = g
        g = f
        f = e
        e = d + t1
        d = c
        c = b
        b = a
        a = t1 + t2
        t += 1
      h(0) += a
      h(1) += b
      h(2) += c
      h(3) += d
      h(4) += e
      h(5) += f
      h(6) += g
      h(7) += hh
      block += 128
    h.flatMap(word => (0 until 8).map(i => (word >>> (56 - 8 * i)).toByte))
