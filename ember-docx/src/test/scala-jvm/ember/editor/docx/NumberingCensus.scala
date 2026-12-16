package ember.editor.docx

import java.nio.file.{Files, Path, Paths}
import scala.collection.mutable
import scala.concurrent.duration.Duration
import scala.concurrent.{Await, ExecutionContext}
import scala.jdk.CollectionConverters.*

/** What the numbering of a corpus looks like (docs/WORD-LEVEL-PLAN.md, appendix Q): counts of
  * definitions, instances, overrides and numbered paragraphs, to weigh the mapping of DX2 against.
  *
  * `ember-docxJVM/Test/runMain ember.editor.docx.NumberingCensus <folder>...`
  *
  * Every file is read with Ember's own bounded reader and nothing else. What it prints is counts
  * only, never a name or a word of a file.
  */
object NumberingCensus:

  private given ExecutionContext = ExecutionContext.global

  private val counts = mutable.TreeMap.empty[String, Int]
  private val files  = mutable.TreeMap.empty[String, Int]

  private def add(key: String, n: Int = 1): Unit = counts(key) = counts.getOrElse(key, 0) + n

  private def await[A](future: scala.concurrent.Future[A]): A = Await.result(future, Duration.Inf)

  private def w(local: String): XName = Wml.w(local)

  private def value(element: XElem): Option[String] = element.attr(w("val"))

  private def target(rels: Vector[Relationship], kind: String): Option[PartName] =
    rels.find(r => Wml.relationshipKind(r.kind) == kind).flatMap(_.target.toOption)

  private def optional(pkg: OpcPackage, part: Option[PartName]): Step[Option[XElem]] =
    part.filter(pkg.contains) match
      case Some(found) => pkg.readXml(found).map(Some(_))
      case None        => Step.pure(None)

  /** One file: its keys, each counted once per file in [[files]]. */
  private def census(bytes: Array[Byte]): Set[String] =
    val seen                          = mutable.HashSet.empty[String]
    def once(key: String, n: Int = 1) =
      add(key, n)
      seen += key
    val step = for
      pkg       <- OpcPackage.open(bytes)
      main      <- pkg.mainDocument
      rels      <- pkg.relationships(Some(main))
      doc       <- pkg.readXml(main)
      numbering <- optional(pkg, target(rels, Wml.NumberingRel))
      styles    <- optional(pkg, target(rels, Wml.StylesRel))
      others    <- Step.traverse(
        rels
          .filter(r =>
            Set("header", "footer", "footnotes", "endnotes", "comments")
              .exists(k => Wml.relationshipKind(r.kind).endsWith("/" + k))
          )
          .flatMap(_.target.toOption)
          .filter(pkg.contains)
      )(pkg.readXml)
    yield (doc, numbering, styles, others)
    await(step.run) match
      case Left(error) =>
        once(s"refused ${error.kind}")
      case Right((doc, numbering, styles, others)) =>
        val abstracts = mutable.LinkedHashMap.empty[String, XElem]
        val nums      = mutable.LinkedHashMap.empty[String, XElem]
        numbering.foreach { part =>
          once("part numbering")
          part.elements.foreach { child =>
            child.name.local match
              case "abstractNum" =>
                once("abstractNum")
                val id = child.attr(w("abstractNumId")).getOrElse("")
                if abstracts.contains(id) then once("abstractNum duplicate id")
                else abstracts(id) = child
                val lvls = child.childrenNamed(w("lvl"))
                once(s"abstractNum levels ${lvls.length}")
                val ilvls = lvls.flatMap(_.attr(w("ilvl")))
                if ilvls != ilvls.indices.map(_.toString) then once("abstractNum levels not 0..n")
                if child.child(w("numStyleLink")).isDefined then once("abstractNum numStyleLink")
                if child.child(w("styleLink")).isDefined then once("abstractNum styleLink")
                if child.child(w("name")).isDefined then once("abstractNum name")
                child.elements.foreach(e => once(s"abstractNum child ${e.name.local}"))
                lvls.foreach { lvl =>
                  lvl.elements.foreach(e => add(s"lvl child ${e.name.local}"))
                  lvl.attributes.foreach(a => add(s"lvl attribute ${a.name.local}"))
                  lvl.child(w("numFmt")).flatMap(value).foreach(v => once(s"lvl numFmt $v"))
                  lvl.child(w("suff")).flatMap(value).foreach(v => once(s"lvl suff $v"))
                  lvl.child(w("lvlRestart")).flatMap(value).foreach(v => once(s"lvl lvlRestart $v"))
                  lvl.child(w("lvlJc")).flatMap(value).foreach(v => add(s"lvl lvlJc $v"))
                  if lvl.child(w("numFmt")).isEmpty then once("lvl without numFmt")
                  if lvl.child(w("lvlText")).isEmpty then once("lvl without lvlText")
                  if lvl.child(w("start")).isEmpty then once("lvl without start")
                  lvl.child(w("lvlText")).foreach { text =>
                    if text.attr(w("null")).isDefined then once("lvlText null")
                    if value(text).isEmpty then once("lvlText without val")
                  }
                  lvl.child(w("pStyle")).foreach(_ => once("lvl pStyle"))
                  lvl
                    .child(w("pPr"))
                    .foreach(p => p.elements.foreach(e => add(s"lvl pPr ${e.name.local}")))
                  lvl
                    .child(w("rPr"))
                    .foreach(r => r.elements.foreach(e => add(s"lvl rPr ${e.name.local}")))
                }
              case "num" =>
                once("num")
                val id = child.attr(w("numId")).getOrElse("")
                if nums.contains(id) then once("num duplicate id") else nums(id) = child
                if id == "0" then once("num id 0")
                val overrides = child.childrenNamed(w("lvlOverride"))
                if overrides.nonEmpty then once("num with lvlOverride")
                val starts = overrides.count(_.child(w("startOverride")).isDefined)
                val lvls   = overrides.count(_.child(w("lvl")).isDefined)
                if starts > 0 then once(s"num startOverrides $starts")
                if lvls > 0 then once(s"num lvl overrides $lvls")
                if lvls > 0 && starts > 0 then once("num lvl and start overrides")
                overrides.foreach { o =>
                  if o.child(w("lvl")).isDefined && o.child(w("startOverride")).isDefined then
                    once("lvlOverride with lvl and startOverride")
                  o.child(w("lvl")).foreach { lvl =>
                    val names = lvl.elements.map(_.name.local).toSet
                    if !Set("numFmt", "lvlText").subsetOf(names) then once("lvl override partial")
                    if lvl.attr(w("ilvl")) != o.attr(w("ilvl")) then once("lvl override ilvl other")
                  }
                }
                val target = child.child(w("abstractNumId")).flatMap(value)
                if target.isEmpty then once("num without abstractNumId")
                child.elements
                  .filterNot(e => Set("abstractNumId", "lvlOverride").contains(e.name.local))
                  .foreach(e => once(s"num child ${e.name.local}"))
              case "numPicBullet" => once("numPicBullet")
              case other          => once(s"numbering child $other")
          }
          nums.values.foreach { num =>
            val target = num.child(w("abstractNumId")).flatMap(value)
            if target.exists(t => !abstracts.contains(t)) then once("num to missing abstract")
          }
          val byAbstract = nums.values.groupBy(_.child(w("abstractNumId")).flatMap(value))
          byAbstract.values.foreach { group =>
            if group.size > 1 then once("abstract with several nums")
            if group.forall(_.child(w("lvlOverride")).isDefined) then
              once("abstract with no plain num")
          }
          abstracts.values.foreach { a =>
            a.child(w("numStyleLink")).flatMap(value).foreach { link =>
              val target =
                abstracts.values.exists(_.child(w("styleLink")).flatMap(value).contains(link))
              if !target then once("numStyleLink without styleLink abstract")
            }
          }
        }
        // Paragraphs of the main part, in document order.
        val used      = mutable.HashSet.empty[(String, String)]
        var restartOf = Map.empty[String, String] // abstract -> restart num last used
        doc.descendants.filter(_.name == w("p")).foreach { p =>
          p.child(w("pPr")).flatMap(_.child(w("numPr"))).foreach { numPr =>
            val numId = numPr.child(w("numId")).flatMap(value)
            val ilvl  = numPr.child(w("ilvl")).flatMap(value)
            once("p numPr")
            numPr.elements.foreach(e => once(s"p numPr child ${e.name.local}"))
            (numId, ilvl) match
              case (None, Some(_))   => once("p numPr ilvl only")
              case (Some("0"), _)    => once("p numId 0")
              case (None, None)      => once("p numPr empty")
              case (Some(id), level) =>
                once("p numbered")
                val l = level.getOrElse("0")
                if level.isEmpty then once("p numbered without ilvl")
                if !l.forall(_.isDigit) || l.isEmpty || l.toInt > 8 then once("p ilvl odd")
                nums.get(id) match
                  case None      => once("p numId missing")
                  case Some(num) =>
                    val owner = num.child(w("abstractNumId")).flatMap(value).getOrElse("")
                    if !abstracts.contains(owner) then once("p num to missing abstract")
                    val overrides = num.childrenNamed(w("lvlOverride"))
                    val start     = overrides.exists(o =>
                      o.attr(w("ilvl")).contains(l) && o.child(w("startOverride")).isDefined
                    )
                    if overrides.exists(_.child(w("lvl")).isDefined) then once("p num lvl override")
                    if start && used.add(id -> l) then
                      once("p restart")
                      restartOf += owner -> id
                    else if overrides.isEmpty && restartOf.get(owner).exists(_ != id) then
                      once("p plain num after a restart of its abstract")
                    used += id -> l
                    if abstracts.get(owner).exists(_.child(w("numStyleLink")).isDefined) then
                      once("p num through numStyleLink")
          }
        }
        // Styles.
        styles.foreach { part =>
          part.childrenNamed(w("style")).foreach { style =>
            val kind = style.attr(w("type")).getOrElse("paragraph")
            style.child(w("pPr")).flatMap(_.child(w("numPr"))).foreach { numPr =>
              once(s"style $kind numPr")
              val numId = numPr.child(w("numId")).flatMap(value)
              if numPr.child(w("ilvl")).isDefined then once(s"style $kind numPr ilvl")
              if numId.contains("0") then once(s"style $kind numId 0")
              if numId.exists(id => id != "0" && !nums.contains(id)) then
                once(s"style $kind numId missing")
              val styleId = style.attr(w("styleId")).getOrElse("")
              val linked  = abstracts.values.exists(
                _.childrenNamed(w("lvl"))
                  .exists(_.child(w("pStyle")).flatMap(value).contains(styleId))
              )
              if kind == "paragraph" && !linked then once("style paragraph numPr no lvl links it")
            }
          }
        }
        // Numbered paragraphs of other parts, which name the same instances.
        others.foreach { part =>
          if part.descendants.exists(_.name == w("numPr")) then once("other part numPr")
        }
    seen.toSet

  def main(args: Array[String]): Unit =
    val all = args.toVector.map(Paths.get(_)).flatMap { folder =>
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
    all.foreach { file =>
      val keys =
        try census(Files.readAllBytes(file))
        catch case e: Throwable => Set(s"crashed ${e.getClass.getSimpleName}")
      keys.foreach(key => files(key) = files.getOrElse(key, 0) + 1)
    }
    println(s"files ${all.length}")
    println("key\tfiles\toccurrences")
    counts.foreach((key, n) => println(s"$key\t${files.getOrElse(key, 0)}\t$n"))
