package ember.editor.docx

import ember.editor.core.*

import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.{Callable, Executors, TimeUnit}
import scala.concurrent.duration.Duration
import scala.concurrent.{Await, ExecutionContext}
import scala.jdk.CollectionConverters.*

/** The corpus round trip of docs/WORD-LEVEL-PLAN.md, 5.10, over files that stay outside the
  * repository: import, export, import again, export and import a third time.
  *
  * `ember-docxJVM/Test/runMain ember.editor.docx.CorpusRun <folder>... [--details <file>]
  * [--threads <n>]`
  *
  * Every file is read with Ember's own bounded reader and nothing else. What it prints is counts
  * only: kinds of errors and losses, never a name or a word of a file. `--details` writes one line
  * per file, with its name, for a public corpus; never give it for private documents. Nothing is
  * written back to the folders.
  */
object CorpusRun:

  /** `--review`: the Word level with the review (DX4), comments and changes mapped. */
  @volatile private var review = false

  private def schema: Schema = if review then DocxReviewSpec.schema else DocxRoundTripSpec.schema

  private def withoutParts(document: Document): String =
    if review then DocxReviewSpec.withoutParts(document)
    else DocxRoundTripSpec.withoutParts(document)

  private def comparable(document: Document): String =
    if review then DocxReviewSpec.comparable(document) else DocxRoundTripSpec.comparable(document)

  /** What one file did. */
  final case class Outcome(
      file: Path,
      stage: String,
      error: String = "",
      losses: Vector[DocxLoss] = Vector.empty,
      exportLosses: Vector[DocxLoss] = Vector.empty,
      modelEqual: Boolean = false,
      carriersEqual: Boolean = false,
      difference: String = "",
      millis: Long = 0,
      mapped: Map[String, Int] = Map.empty
  )

  /** What the first import mapped, by kind: node types, styles by their kind, and the regions of
    * table styles. Counts only.
    */
  def mapped(document: DocumentRead): Map[String, Int] =
    document.nodes.toVector
      .flatMap {
        case style: ember.editor.format.StyleNode =>
          Vector(s"style ${style.kind}") ++ style.regions.keys.map(region => s"region $region") ++
            style.format.block
              .get(ember.editor.format.Numbering)
              .map(numbering => s"style ${numbering.getClass.getSimpleName.stripSuffix("$")}")
        case formatted: FormattedNode =>
          document.typeOf(formatted.id).map(_.typeId.value).toVector ++
            formatted.format.properties
              .filter(property => ember.editor.review.ReviewProperties.ids(property.propertyId))
              .map(property => s"property ${property.propertyId.value}") ++
            formatted.format
              .get(ember.editor.format.Numbering)
              .map(numbering =>
                s"paragraph ${numbering.getClass.getSimpleName.stripSuffix("$")}"
              ) ++
            formatted.format
              .get(ember.editor.format.NumberingRestart)
              .map(_ => "paragraph NumberingRestart")
        case text: TextNode =>
          document.typeOf(text.id).map(_.typeId.value).toVector ++
            text.marks.marks
              .filter(mark => ember.editor.review.ReviewMarks.ids(mark.markId))
              .map(mark => s"mark ${mark.markId.value}")
        case node => document.typeOf(node.id).map(_.typeId.value).toVector
      }
      .groupMapReduce(identity)(_ => 1)(_ + _)

  /** `--show <file> <folder>...`: the main part of a public file, and its model after the first
    * import and after one export, into `<folder>`, read with Ember's own reader.
    */
  private def show(file: Path, folder: Path): Unit =
    val bytes = Files.readAllBytes(file)
    val media = DocxMediaStore.inMemory()
    val main  = await(
      OpcPackage.open(bytes).flatMap(pkg => pkg.mainDocument.flatMap(pkg.readText)).run
    )
    Files.createDirectories(folder)
    main.foreach(text => Files.write(folder.resolve("main.xml"), text.getBytes("UTF-8")))
    val first = await(
      DocxImport.read(bytes, schema, media, NodeIdGenerator.sequential("n"))
    ).fold(e => throw new IllegalStateException(e.kind), identity)
    val out = await(DocxExport.write(first.document, media))
      .fold(e => throw new IllegalStateException(e.kind), identity)
    val again  = DocxMediaStore.inMemory()
    val second = await(
      DocxImport.read(out.bytes, schema, again, NodeIdGenerator.sequential("n"))
    ).fold(e => throw new IllegalStateException(e.kind), identity)
    val exported = await(
      OpcPackage.open(out.bytes).flatMap(pkg => pkg.mainDocument.flatMap(pkg.readText)).run
    )
    exported.foreach(text => Files.write(folder.resolve("exported.xml"), text.getBytes("UTF-8")))
    def pretty(json: String) = json.replace(",{\"id\"", ",\n{\"id\"")
    Files.write(
      folder.resolve("first.json"),
      pretty(withoutParts(first.document)).getBytes("UTF-8")
    )
    Files.write(
      folder.resolve("second.json"),
      pretty(withoutParts(second.document)).getBytes("UTF-8")
    )

  private def write(out: Path, every: Int, folders: Vector[Path]): Unit =
    Files.createDirectories(out)
    def exported(document: Document, media: DocxMediaStore) =
      await(DocxExport.write(document, media))
        .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    val empty = DocxRoundTripSpec.profile
      .emptyDocument(DocxRoundTripSpec.schema, NodeIdGenerator.sequential("e"))
      .fold(e => throw new IllegalStateException(e.toString), identity)
    Files.write(out.resolve("new.docx"), exported(empty, DocxMediaStore.inMemory()))
    def roundTrip(bytes: Array[Byte]): Option[Array[Byte]] =
      val media = DocxMediaStore.inMemory()
      await(
        DocxImport.read(bytes, schema, media, NodeIdGenerator.sequential("n"))
      ).toOption
        .flatMap(imported =>
          await(DocxExport.write(imported.document, media)).toOption.map(_.bytes)
        )
    roundTrip(Fixtures.docx()).foreach(bytes => Files.write(out.resolve("fixture.docx"), bytes))
    val files = folders.flatMap(folder =>
      Files
        .walk(folder)
        .iterator
        .asScala
        .filter(path =>
          Files.isRegularFile(path) && path.getFileName.toString.toLowerCase.endsWith(".docx")
        )
        .toVector
        .sortBy(_.toString)
    )
    files.zipWithIndex.filter(_._2 % every == 0).foreach { (file, index) =>
      roundTrip(Files.readAllBytes(file))
        .foreach(bytes => Files.write(out.resolve(f"corpus-$index%04d.docx"), bytes))
    }

  /** `--dx3 <out> <folder>...`: for LibreOffice (appendix T), the documents with sections, fields,
    * a table of contents and a note made in Ember, and every public file whose model has one of
    * them after a round trip, numbered. A file is held back where it names an external target that
    * is no link or has a field that loads something: nothing is to be fetched online. Prints
    * counts.
    */
  private def dx3(out: Path, folders: Vector[Path]): Unit =
    val kinds = Set(
      "ember.section.section/1",
      "ember.section.header-footer/1",
      "ember.field.field/1",
      "ember.field.toc/1",
      "ember.note.note/1"
    )
    checked(
      out,
      "dx3",
      Vector(
        "made-sections" -> DocxSectionSpec.made,
        "made-fields"   -> DocxFieldSpec.made,
        "made-toc"      -> DocxFieldSpec.madeToc,
        "made-note"     -> DocxNoteSpec.made
      ),
      document =>
        document.nodes.exists(node =>
          document.typeOf(node.id).exists(found => kinds(found.typeId.value))
        ),
      folders
    )

  /** `--dx4 <out> <folder>...`: the same for the review (appendix U), with the review's schema: the
    * document with comments and changes made in Ember, the test file of every kind of revision
    * after a round trip, and every public file whose model has a comment or a change.
    */
  private def dx4(out: Path, folders: Vector[Path]): Unit =
    val imported = await(
      DocxImport.read(
        DocxReviewSpec.reviewed(),
        schema,
        DocxMediaStore.inMemory(),
        NodeIdGenerator.sequential("n")
      )
    ).fold(e => throw new IllegalStateException(e.kind), _.document)
    // The test file itself beside its export, so that what a program sees in both can be compared.
    Files.createDirectories(out)
    Files.write(out.resolve("original-review.docx"), DocxReviewSpec.reviewed())
    checked(
      out,
      "dx4",
      Vector("made-review" -> DocxReviewSpec.made, "fixture-review" -> imported),
      document => mapped(document).keysIterator.exists(_.contains(".review.")),
      folders
    )

  /** `--wl9 <out> <folder>...`: the same for WL9 (appendix V): the hand-check's document with line
    * numbers, hyphenation, a floating picture, a text box and a row across a page, and every public
    * file whose model has a floating picture, a text box, line numbers or hyphenation.
    */
  private def wl9(out: Path, folders: Vector[Path]): Unit =
    Files.createDirectories(out)
    val media = DocxMediaStore.inMemory()
    Files.write(
      out.resolve("made-objects.docx"),
      await(DocxExport.write(WordHandcheck.objects(media), media))
        .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    )
    // A picture that floats, line numbers that number, hyphenation that is on.
    def has(format: FormatSet) = format.properties.exists {
      case _: ember.editor.section.Floating              => true
      case numbering: ember.editor.section.LineNumbering => numbering.on
      case hyphenation: ember.editor.section.Hyphenation => hyphenation.auto
      case _                                             => false
    }
    checked(
      out,
      "wl9",
      Vector.empty,
      document =>
        document.nodes.exists {
          case _: ember.editor.section.TextBoxNode          => true
          case setup: ember.editor.section.SectionSetupNode => has(setup.setup)
          case formatted: FormattedNode                     => has(formatted.format)
          case _                                            => false
        },
      folders
    )

  private def checked(
      out: Path,
      prefix: String,
      made: Vector[(String, DocumentRead)],
      keep: DocumentRead => Boolean,
      folders: Vector[Path]
  ): Unit =
    Files.createDirectories(out)
    def exported(document: DocumentRead, media: DocxMediaStore) =
      await(DocxExport.write(document, media))
        .fold(e => throw new IllegalStateException(e.kind), _.bytes)
    made.foreach((name, document) =>
      Files.write(out.resolve(s"$name.docx"), exported(document, DocxMediaStore.inMemory()))
    )
    val loading = "(?i)\\b(INCLUDEPICTURE|INCLUDETEXT|LINK|DDE|DDEAUTO|IMPORT|DATABASE)\\b".r
    val codes   = "<w:instrText[^>]*>([^<]*)<|w:instr=\"([^\"]*)\"".r
    def heldBack(bytes: Array[Byte]): Boolean =
      await(OpcPackage.open(bytes).run).fold(
        _ => true,
        pkg =>
          (None +: pkg.parts.map(Some(_))).exists(source =>
            await(pkg.relationships(source).run).toOption.exists(
              _.exists(found => found.external && !found.kind.endsWith("/hyperlink"))
            )
          ) || pkg.parts.exists { part =>
            await(pkg.readText(part).run).toOption.exists(text =>
              codes
                .findAllMatchIn(text)
                .exists(m =>
                  loading.findFirstIn(Option(m.group(1)).getOrElse(m.group(2))).isDefined
                )
            )
          }
      )
    val files = folders.flatMap(folder =>
      Files
        .walk(folder)
        .iterator
        .asScala
        .filter(path =>
          Files.isRegularFile(path) && path.getFileName.toString.toLowerCase.endsWith(".docx")
        )
        .toVector
        .sortBy(_.toString)
    )
    var written = 0
    var held    = 0
    files.zipWithIndex.foreach { (file, index) =>
      val media = DocxMediaStore.inMemory()
      await(
        DocxImport.read(Files.readAllBytes(file), schema, media, NodeIdGenerator.sequential("n"))
      ).toOption
        .filter(imported => keep(imported.document))
        .flatMap(imported => await(DocxExport.write(imported.document, media)).toOption)
        .foreach { result =>
          if heldBack(result.bytes) then held += 1
          else
            written += 1
            Files.write(out.resolve(f"$prefix-$index%04d.docx"), result.bytes)
        }
    }
    println(s"written $written, held back $held")

  def main(args: Array[String]): Unit =
    var folders = Vector.empty[Path]
    var details = Option.empty[Path]
    var threads = math.max(1, Runtime.getRuntime.availableProcessors / 2)
    var rest    = args.toList
    while rest.nonEmpty do
      rest match
        case "--show" :: tail =>
          // One or more pairs of a file and its folder.
          tail.grouped(2).foreach {
            case List(file, folder) => show(Paths.get(file), Paths.get(folder))
            case _                  => ()
          }
          return
        case "--write" :: out :: every :: tail =>
          // Exports for a check in another program: a new document, the fixture after a round
          // trip, and every n-th file of the folders that follows, numbered, without its name.
          write(Paths.get(out), every.toInt, tail.map(Paths.get(_)).toVector)
          return
        case "--review" :: tail =>
          review = true; rest = tail
        case "--dx4" :: out :: tail =>
          review = true
          dx4(Paths.get(out), tail.map(Paths.get(_)).toVector)
          return
        case "--dx3" :: out :: tail =>
          dx3(Paths.get(out), tail.map(Paths.get(_)).toVector)
          return
        case "--wl9" :: out :: tail =>
          wl9(Paths.get(out), tail.map(Paths.get(_)).toVector)
          return
        case "--details" :: file :: tail =>
          details = Some(Paths.get(file)); rest = tail
        case "--threads" :: n :: tail =>
          threads = n.toInt; rest = tail
        case folder :: tail =>
          folders :+= Paths.get(folder); rest = tail
        case Nil => ()
    val files = folders.flatMap { folder =>
      Files
        .walk(folder)
        .iterator
        .asScala
        .filter(path =>
          Files.isRegularFile(path) && path.getFileName.toString.toLowerCase.endsWith(".docx")
        )
        .toVector
        .sortBy(_.toString)
    }
    val pool     = Executors.newFixedThreadPool(threads)
    val start    = System.nanoTime()
    val outcomes =
      try
        files
          .map(file => pool.submit(new Callable[Outcome] { def call(): Outcome = run(file) }))
          .map(_.get())
      finally
        pool.shutdown()
        pool.awaitTermination(1, TimeUnit.MINUTES)
    val seconds = (System.nanoTime() - start) / 1e9
    summary(outcomes, seconds).foreach(println)
    details.foreach { file =>
      val lines = outcomes.map { outcome =>
        Vector(
          outcome.file.toString,
          outcome.stage,
          outcome.error,
          outcome.modelEqual.toString,
          outcome.carriersEqual.toString,
          outcome.millis.toString,
          outcome.losses.map(loss => s"${loss.kind}:${loss.what}x${loss.count}").mkString(" "),
          outcome.exportLosses
            .map(loss => s"${loss.kind}:${loss.what}x${loss.count}")
            .mkString(" "),
          outcome.difference.replace('\t', ' ').replace('\n', ' ')
        ).mkString("\t")
      }
      Files.write(file, (lines.mkString("\n") + "\n").getBytes("UTF-8"))
    }

  private given ExecutionContext = ExecutionContext.parasitic

  private def await[A](future: scala.concurrent.Future[A]): A = Await.result(future, Duration.Inf)

  /** One file through the round trip. */
  def run(file: Path): Outcome =
    val begun                  = System.nanoTime()
    def done(outcome: Outcome) =
      outcome.copy(millis = (System.nanoTime() - begun) / 1000000)
    try
      val bytes = Files.readAllBytes(file)
      val media = DocxMediaStore.inMemory()
      await(
        DocxImport.read(bytes, schema, media, NodeIdGenerator.sequential("n"))
      ) match
        case Left(error)  => done(Outcome(file, "import", error.kind))
        case Right(first) =>
          await(DocxExport.write(first.document, media)) match
            case Left(error) =>
              done(Outcome(file, "export", error.kind, first.losses))
            case Right(exported) =>
              val again = DocxMediaStore.inMemory()
              await(
                DocxImport.read(
                  exported.bytes,
                  schema,
                  again,
                  NodeIdGenerator.sequential("n")
                )
              ) match
                case Left(error) =>
                  done(Outcome(file, "reimport", error.kind, first.losses, exported.losses))
                case Right(second) =>
                  val third = await(DocxExport.write(second.document, again)) match
                    case Left(error) => Left(error.kind)
                    case Right(out)  =>
                      val last = DocxMediaStore.inMemory()
                      await(
                        DocxImport.read(
                          out.bytes,
                          schema,
                          last,
                          NodeIdGenerator.sequential("n")
                        )
                      ).left.map(_.kind)
                  val before   = withoutParts(first.document)
                  val after    = withoutParts(second.document)
                  val modelOk  = before == after
                  val carriers = third match
                    case Right(value) =>
                      comparable(value.document) == comparable(second.document)
                    case Left(_) => false
                  val difference =
                    if !modelOk then where(before, after)
                    else
                      third match
                        case Left(kind)   => s"third: $kind"
                        case Right(value) =>
                          if carriers then ""
                          else
                            where(
                              comparable(second.document),
                              comparable(value.document)
                            )
                  done(
                    Outcome(
                      file,
                      "done",
                      "",
                      first.losses,
                      exported.losses,
                      modelOk,
                      carriers,
                      difference,
                      mapped = mapped(first.document)
                    )
                  )
    catch
      case error: Throwable =>
        done(
          Outcome(
            file,
            "crash",
            error.getClass.getName + ": " + String.valueOf(error.getMessage).take(200)
          )
        )

  /** Where two texts first differ, with some of each around it: for a public file's details only.
    */
  private def where(a: String, b: String): String =
    val at   = a.indices.find(i => i >= b.length || a(i) != b(i)).getOrElse(a.length)
    val from = math.max(0, at - 80)
    s"@$at: <<${a.slice(from, at + 120)}>> vs <<${b.slice(from, at + 120)}>>"

  /** Counts only: no name, no text. */
  def summary(outcomes: Vector[Outcome], seconds: Double): Vector[String] =
    val out     = Vector.newBuilder[String]
    val byStage = outcomes.groupBy(_.stage).view.mapValues(_.length).toMap
    out += f"files ${outcomes.length}, ${seconds}%.1f s"
    out += "stages " + byStage.toVector.sorted.map((k, v) => s"$k=$v").mkString(", ")
    val done = outcomes.filter(_.stage == "done")
    out += s"model equal after one export: ${done.count(_.modelEqual)} of ${done.length}"
    out += s"carriers equal from the second export: ${done.count(_.carriersEqual)} of ${done.length}"
    val times = outcomes.map(_.millis).sorted
    if times.nonEmpty then
      out += s"ms per file: median ${times(times.length / 2)}, p95 ${times((times.length * 95) / 100 min (times.length - 1))}, max ${times.last}"
    outcomes
      .filter(o => o.stage != "done")
      .groupBy(o => s"${o.stage}: ${o.error}")
      .toVector
      .sortBy(-_._2.length)
      .foreach((key, group) => out += s"  ${group.length} x $key")
    def losses(name: String, of: Outcome => Vector[DocxLoss]): Unit =
      out += name + " (documents, occurrences):"
      outcomes
        .flatMap(o => of(o).map(loss => (loss.kind, loss.what) -> loss.count))
        .groupBy(_._1)
        .toVector
        .map((key, all) => (key, all.length, all.map(_._2).sum))
        .sortBy(entry => (-entry._2, entry._1.toString))
        .foreach { case ((kind, what), docs, count) => out += s"  $docs, $count: $kind $what" }
    out += "mapped by the first import (documents, occurrences):"
    outcomes
      .flatMap(_.mapped.toVector)
      .groupBy(_._1)
      .toVector
      .map((kind, all) => (kind, all.length, all.map(_._2).sum))
      .sortBy(entry => (-entry._2, entry._1))
      .foreach((kind, docs, count) => out += s"  $docs, $count: $kind")
    losses("import losses", _.losses)
    losses("export losses", _.exportLosses)
    out.result()
