package ember.editor.templates

import ember.editor.core.*
import ember.editor.document.DocumentProfile
import ember.editor.docx.*
import ember.editor.odt.OdtExport

import java.nio.file.{Files, Path, Paths}
import scala.concurrent.Await
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.duration.*

/** Writes Ember's templates for a look in LibreOffice (docs/WORD-LEVEL-PLAN.md, appendix W): each
  * in each language as `.docx`, `.dotx` and `.odt` into the folder given, and prints the losses by
  * kind.
  *
  * {{{
  * sbt "ember-templatesJVM/Test/runMain ember.editor.templates.TemplateHandcheck <folder>"
  * }}}
  */
object TemplateHandcheck:

  def main(args: Array[String]): Unit =
    val out = Paths.get(args.headOption.getOrElse("target/template-handcheck"))
    Files.createDirectories(out)
    val schema = ExtensionResolver
      .resolve(
        new DocumentProfile(additions = Vector(DocxFormat.addition()))
          .extensions(NodeIdGenerator.sequential("n"))
      )
      .fold(
        errors => throw new IllegalStateException(errors.map(_.render).mkString("; ")),
        _.schema
      )
    for
      language <- Vector("de", "en")
      template <- BuiltInTemplates.all(language)
    do
      val document = template
        .document(schema, NodeIdGenerator.sequential("t"))
        .fold(error => throw new IllegalStateException(error.render), identity)
      val name = s"${template.id}-$language"
      def save(file: String, bytes: Array[Byte], losses: Vector[DocxLoss]): Unit =
        Files.write(out.resolve(file), bytes): Unit
        val shown = losses.map(loss => s"${loss.count}x ${loss.what}").mkString("; ")
        println(
          f"$file%-24s ${bytes.length}%7d bytes  ${if shown.isEmpty then "no loss" else shown}"
        )
      val docx =
        Await.result(DocxExport.write(document, DocxMediaStore.inMemory()), 1.minute).toOption.get
      save(s"$name.docx", docx.bytes, docx.losses)
      val dotx = Await
        .result(DocxTemplates.write(document, DocxMediaStore.inMemory()), 1.minute)
        .toOption
        .get
      save(s"$name.dotx", dotx.bytes, dotx.losses)
      val odt =
        Await.result(OdtExport.write(document, DocxMediaStore.inMemory()), 1.minute).toOption.get
      save(s"$name.odt", odt.bytes, odt.losses)
