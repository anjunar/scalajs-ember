package ember.editor.merge

import ember.editor.core.EditorError
import ember.editor.field.MergeData

/** Why a list of recipients could not be read. */
final case class MergeTableError(line: Int, message: String) extends EditorError

/** Recipients from text (docs/WORD-LEVEL-PLAN.md, 5.13; D-WL229): the first line names the columns,
  * every other line is a record, as a spreadsheet saves CSV or copies cells as tab-separated text.
  *
  * The separator is the first of tab, semicolon and comma in the header line outside quotes, so a
  * list from a German spreadsheet (`;`) reads as one from an English one (`,`). Values follow RFC
  * 4180: a value in double quotes may hold the separator, line breaks and `""` for a quote. Blank
  * lines are skipped; spaces around a name in the header go.
  */
object MergeTable:

  /** The recipients in `text`. */
  def parse(text: String): Either[MergeTableError, MergeData] =
    val body = text.stripPrefix("﻿")
    rows(body, separatorOf(body)).flatMap { lines =>
      lines.filterNot((_, row) => row.forall(_.isEmpty)) match
        case found if found.isEmpty =>
          Left(MergeTableError(1, "The list has no header line with the columns."))
        case found =>
          val (header, records) = (found.head._2, found.tail)
          val columns           = header.map(_.trim)
          columns.zipWithIndex.find((name, _) => name.isEmpty) match
            case Some((_, at)) =>
              Left(MergeTableError(1, s"Column ${at + 1} of the header has no name."))
            case None =>
              columns.diff(columns.distinct).headOption match
                case Some(twice) =>
                  Left(MergeTableError(1, s"The header names the column `$twice` twice."))
                case None =>
                  records.find((_, row) => row.length > columns.length) match
                    case Some((line, row)) =>
                      Left(
                        MergeTableError(
                          line,
                          s"The line has ${row.length} values, the header ${columns.length} columns."
                        )
                      )
                    case None => Right(MergeData(columns, records.map(_._2)))
    }

  /** The recipients as text, with `separator` between values, quoted where a value needs it. */
  def render(data: MergeData, separator: Char = ','): String =
    def cell(value: String) =
      if value.exists(c => c == separator || c == '"' || c == '\n' || c == '\r') then
        "\"" + value.replace("\"", "\"\"") + "\""
      else value
    (data.columns +: data.records)
      .map(_.map(cell).mkString(separator.toString))
      .mkString("", "\r\n", "\r\n")

  private def separatorOf(text: String): Char =
    var quoted = false
    var at     = 0
    var found  = Option.empty[Char]
    while found.isEmpty && at < text.length && (quoted || (text(at) != '\n' && text(at) != '\r'))
    do
      text(at) match
        case '"'                               => quoted = !quoted
        case c @ ('\t' | ';' | ',') if !quoted => found = Some(c)
        case _                                 => ()
      at += 1
    found.getOrElse(',')

  // The rows with the number of the line each begins on.
  private def rows(
      text: String,
      separator: Char
  ): Either[MergeTableError, Vector[(Int, Vector[String])]] =
    val result         = Vector.newBuilder[(Int, Vector[String])]
    val row            = Vector.newBuilder[String]
    val value          = new StringBuilder
    var line           = 1
    var start          = 1
    var at             = 0
    var quoted         = false
    var error          = Option.empty[MergeTableError]
    def endRow(): Unit =
      row += value.result()
      value.clear()
      result += start -> row.result()
      row.clear()
    while error.isEmpty && at < text.length do
      val c = text(at)
      if quoted then
        if c == '"' then
          if at + 1 < text.length && text(at + 1) == '"' then
            value += '"'
            at += 1
          else quoted = false
        else
          if c == '\n' then line += 1
          value += c
      else if c == '"' then
        if value.isEmpty then quoted = true
        else error = Some(MergeTableError(line, "A quote stands inside a value without quotes."))
      else if c == separator then
        row += value.result()
        value.clear()
      else if c == '\r' || c == '\n' then
        if c == '\r' && at + 1 < text.length && text(at + 1) == '\n' then at += 1
        endRow()
        line += 1
        start = line
      else value += c
      at += 1
    error match
      case Some(failed)   => Left(failed)
      case None if quoted =>
        Left(MergeTableError(start, "A quoted value is not closed before the end of the list."))
      case None =>
        if value.nonEmpty || at > 0 && text.last != '\n' && text.last != '\r' then endRow()
        Right(result.result())
