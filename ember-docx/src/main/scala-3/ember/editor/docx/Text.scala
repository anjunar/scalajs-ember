package ember.editor.docx

import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}

/** Strict UTF-8: a malformed sequence is an error and not a replacement character. */
private[editor] object Utf8:

  def decode(bytes: Array[Byte]): Either[DocxError, String] =
    val decoder = StandardCharsets.UTF_8
      .newDecoder()
      .onMalformedInput(CodingErrorAction.REPORT)
      .onUnmappableCharacter(CodingErrorAction.REPORT)
    try Right(decoder.decode(ByteBuffer.wrap(bytes)).toString)
    catch case _: CharacterCodingException => Left(DocxError.NotUtf8)

  def encode(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

/** Case mapping of the letters A to Z and nothing else.
  *
  * Part names, extensions and field names are compared without regard to case, and the case that is
  * meant is ASCII's: a mapping by a locale would make an `I` something else on a Turkish machine,
  * and Scala.js has no locales at all (F-WL4-4).
  */
private[editor] object Ascii:

  def lower(text: String): String =
    var index = 0
    while index < text.length && !(text.charAt(index) >= 'A' && text.charAt(index) <= 'Z') do
      index += 1
    if index == text.length then text
    else
      val out = new java.lang.StringBuilder(text.length)
      index = 0
      while index < text.length do
        val character = text.charAt(index)
        out.append(if character >= 'A' && character <= 'Z' then (character + 32).toChar
        else character)
        index += 1
      out.toString

/** CRC-32 as ZIP uses it (polynomial 0xEDB88320, reflected). */
private[editor] object Crc32:

  private val table: Array[Int] =
    Array.tabulate(256) { index =>
      var value = index
      var bit   = 0
      while bit < 8 do
        value = if (value & 1) != 0 then (value >>> 1) ^ 0xedb88320 else value >>> 1
        bit += 1
      value
    }

  def of(bytes: Array[Byte]): Int =
    var crc   = 0xffffffff
    var index = 0
    while index < bytes.length do
      crc = table((crc ^ bytes(index)) & 0xff) ^ (crc >>> 8)
      index += 1
    ~crc
