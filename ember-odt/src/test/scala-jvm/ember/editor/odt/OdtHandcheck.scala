package ember.editor.odt

import ember.editor.core.*
import ember.editor.docx.*
import ember.editor.document.{PictureCrop, PictureRotation}
import ember.editor.image.ImageNode
import ember.editor.list.ListNode
import ember.editor.section.{FirstSectionNode, HeaderFooterNode, SectionNode, Sections}
import ember.editor.table.TableNode

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.{Files, Path, Paths}
import javax.imageio.ImageIO
import scala.concurrent.duration.Duration
import scala.concurrent.{Await, ExecutionContext, Future}
import scala.jdk.CollectionConverters.*

/** ODT files made in Ember, and Ember's reading of what LibreOffice makes of them
  * (docs/WORD-LEVEL-PLAN.md, 5.13; WL10, appendix W).
  *
  * `ember-odtJVM/Test/runMain ember.editor.odt.OdtHandcheck --write <folder> [<docx folder>]`
  * writes the tests' sample as `00-probe.odt` and every DOCX of `<docx folder>`, by default
  * `target/word-handcheck` (the documents Ember made for the check by hand), read by Ember and
  * written as ODT. It prints the losses by kind.
  *
  * `--read <folder>` reads every ODT of the folder with Ember and prints its paragraphs, lists,
  * tables, sections and losses; for a file `<name>.lo.odt` that LibreOffice wrote from `<name>.odt`
  * or `<name>.docx` beside it, it compares the text of the paragraphs with Ember's reading of that
  * file and prints the paragraphs that differ.
  *
  * Only Ember's own documents go through it: the files it prints text of are the ones it made.
  */
object OdtHandcheck:

  private given ExecutionContext = ExecutionContext.parasitic

  private def await[A](future: Future[A]): A = Await.result(future, Duration.Inf)

  private def files(folder: Path, suffix: String): Vector[Path] =
    Files
      .list(folder)
      .iterator
      .asScala
      .filter(_.getFileName.toString.toLowerCase.endsWith(suffix))
      .toVector
      .sorted

  def main(args: Array[String]): Unit =
    args.toList match
      case "--write" :: out :: rest =>
        write(Paths.get(out), Paths.get(rest.headOption.getOrElse("target/word-handcheck")))
      case "--read" :: folder :: Nil => read(Paths.get(folder))
      case _ => println("--write <folder> [<docx folder>] | --read <folder>")

  private def losses(found: Vector[DocxLoss]): String =
    found
      .groupBy(_.kind)
      .toVector
      .sortBy(_._1.toString)
      .map((kind, all) => s"$kind ${all.map(_.count).sum}")
      .mkString(", ")

  /** Where the blocks of the body are: each block of the root by kind and text, each section with
    * its headers and footers.
    */
  private def outline(document: DocumentRead): Vector[String] =
    def texts(children: Vector[NodeId]): String =
      children
        .flatMap(document.node)
        .map {
          case block: ember.editor.richtext.ParagraphNode =>
            s"p[${OdtTesting.textOf(document, block.children).take(30)}]"
          case block: ember.editor.richtext.HeadingNode =>
            s"h[${OdtTesting.textOf(document, block.children).take(30)}]"
          case other => other.getClass.getSimpleName
        }
        .mkString(" ")
    val head = FirstSectionNode
      .of(document)
      .toVector
      .flatMap(first =>
        first.children.flatMap(document.node).collect { case story: HeaderFooterNode =>
          s"first ${story.role}/${story.variant}: ${texts(story.children)}"
        }
      )
    head ++ document.childrenOf(document.rootId).flatMap(document.node).flatMap {
      case section: SectionNode =>
        s"section" +: section.children.flatMap(document.node).collect {
          case story: HeaderFooterNode =>
            s"  ${story.role}/${story.variant}: ${texts(story.children)}"
        }
      case other => Vector(texts(Vector(other.id)))
    }

  private def detail(found: Vector[DocxLoss]): Unit =
    found.foreach(loss => println(s"      ${loss.kind} ${loss.count}x ${loss.what}"))

  private def picture: Array[Byte] =
    val image    = new BufferedImage(160, 80, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics()
    graphics.setColor(new java.awt.Color(0x2f5597))
    graphics.fillRect(0, 0, 160, 80)
    graphics.setColor(java.awt.Color.WHITE)
    graphics.fillOval(50, 10, 60, 60)
    graphics.dispose()
    val out = new ByteArrayOutputStream
    ImageIO.write(image, "png", out)
    out.toByteArray

  private def write(out: Path, docx: Path): Unit =
    Files.createDirectories(out)
    val media   = DocxMediaStore.inMemory()
    val sample  = await(media.store(picture, "image/png", "probe.png")).toOption.get
    val written = await(OdtTesting.write(OdtTesting.sample(sample), media))
    Files.write(out.resolve("00-probe.odt"), written.bytes)
    println(f"${"00-probe.odt"}%-40s export: ${losses(written.losses)}")
    files(docx, ".docx").filterNot(_.getFileName.toString.endsWith(".lo.docx")).foreach { path =>
      val name     = path.getFileName.toString.stripSuffix(".docx")
      val store    = DocxMediaStore.inMemory()
      val imported = await(
        DocxImport
          .read(Files.readAllBytes(path), OdtTesting.schema, store, NodeIdGenerator.sequential("d"))
      )
      imported match
        case Left(error)  => println(f"$name%-40s DOCX import failed: ${error.kind}")
        case Right(found) =>
          await(OdtExport.write(found.document, store)) match
            case Left(error) => println(f"$name%-40s ODT export failed: ${error.kind}")
            case Right(odt)  =>
              Files.write(out.resolve(s"$name.odt"), odt.bytes)
              val again = await(OdtTesting.read(odt.bytes, store))
              val same  =
                OdtTesting.paragraphs(again.document) == OdtTesting.paragraphs(found.document)
              println(
                f"$name%-40s export: ${losses(odt.losses)}; read back: ${losses(
                    again.losses
                  )}; text ${if same then "same" else "DIFFERS"}"
              )
              detail(odt.losses)
              if !same then
                val wanted = OdtTesting.paragraphs(found.document)
                val got    = OdtTesting.paragraphs(again.document)
                println(s"      ${wanted.length} against ${got.length} paragraphs")
                wanted
                  .diff(got)
                  .take(6)
                  .foreach(text => println(s"      only before: [${text.take(90)}]"))
                got
                  .diff(wanted)
                  .take(6)
                  .foreach(text => println(s"      only after:  [${text.take(90)}]"))
                val before = outline(found.document)
                val after  = outline(again.document)
                before.diff(after).foreach(line => println(s"      outline before: $line"))
                after.diff(before).foreach(line => println(s"      outline after:  $line"))
    }

  private def read(folder: Path): Unit =
    files(folder, ".odt").foreach { path =>
      val name   = path.getFileName.toString
      val result = await(
        OdtImport.read(
          Files.readAllBytes(path),
          OdtTesting.schema,
          DocxMediaStore.inMemory(),
          NodeIdGenerator.sequential("o")
        )
      )
      result match
        case Left(error)  => println(f"$name%-44s NOT READ: $error")
        case Right(found) =>
          val document = found.document
          val texts    = OdtTesting.paragraphs(document)
          val lists    = document.nodes.count(_.isInstanceOf[ListNode])
          val tables   = document.nodes.count(_.isInstanceOf[TableNode])
          println(
            f"$name%-44s paragraphs ${texts.length}%4d  lists $lists%3d  tables $tables%3d  sections ${Sections.of(document).length}%2d  losses: ${losses(found.losses)}"
          )
          detail(found.losses)
          if name.endsWith(".lo.odt") then
            val base   = name.stripSuffix(".lo.odt")
            val source = Vector(folder.resolve(s"$base.odt"), folder.resolve(s"$base.docx"))
              .find(Files.exists(_))
            source.foreach { original =>
              val bytes  = Files.readAllBytes(original)
              val before =
                if original.toString.endsWith(".odt") then await(OdtTesting.read(bytes)).document
                else
                  await(
                    DocxImport.read(
                      bytes,
                      OdtTesting.schema,
                      DocxMediaStore.inMemory(),
                      NodeIdGenerator.sequential("d")
                    )
                  )
                    .fold(error => throw new IllegalStateException(error.kind), _.document)
              val wanted = OdtTesting.paragraphs(before).map(_.trim).filter(_.nonEmpty)
              val got    = texts.map(_.trim).filter(_.nonEmpty)
              if wanted == got then println(s"    text as in ${original.getFileName}")
              else
                println(
                  s"    text differs from ${original.getFileName}: ${wanted.length} against ${got.length} paragraphs"
                )
                wanted
                  .diff(got)
                  .take(5)
                  .foreach(text => println(s"      only before: ${text.take(80)}"))
                got
                  .diff(wanted)
                  .take(5)
                  .foreach(text => println(s"      only after:  ${text.take(80)}"))
              // The pictures: their size, turn in degrees and crop in percent (WL11).
              val (shown, read) = (pictures(before), pictures(document))
              if shown == read then
                println(s"    pictures as in ${original.getFileName}: ${shown.length}")
              else
                println(s"    pictures differ from ${original.getFileName}:")
                println(s"      before: ${shown.mkString("; ")}")
                println(s"      after:  ${read.mkString("; ")}")
            }
    }

  private def pictures(document: DocumentRead): Vector[String] =
    document.subtreeOf(document.rootId).flatMap(document.node).toVector.collect {
      case image: ImageNode =>
        val turn = image.format
          .get(PictureRotation)
          .fold("")(found => s" turned ${math.round(found.degrees)}")
        val crop = image.format
          .get(PictureCrop)
          .fold("")(found =>
            " cropped " + Vector(found.left, found.top, found.right, found.bottom)
              .map(side => math.round(side / 1000.0))
              .mkString("/")
          )
        s"${image.width.fold("?")(_.value.toString)}x${image.height.fold("?")(_.value.toString)}$turn$crop"
    }
