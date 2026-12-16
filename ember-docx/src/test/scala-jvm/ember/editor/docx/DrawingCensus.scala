package ember.editor.docx

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.concurrent.duration.Duration
import scala.concurrent.{Await, ExecutionContext}
import scala.jdk.CollectionConverters.*

/** What the drawings, pictures, alternative content and foreign objects of a corpus look like
  * (docs/WORD-LEVEL-PLAN.md, appendix Q): counts of the shapes a `w:drawing`, a `w:pict`, a
  * `w:object` and an `mc:AlternateContent` take in the main part, to weigh the mapping of DX2
  * against.
  *
  * `ember-docxJVM/Test/runMain ember.editor.docx.DrawingCensus <folder>...`
  *
  * Every file is read with Ember's own bounded reader and nothing else. What it prints is counts
  * only, never a name or a word of a file.
  */
object DrawingCensus:

  private given ExecutionContext = ExecutionContext.global

  private val counts = mutable.TreeMap.empty[String, Int]
  private val files  = mutable.TreeMap.empty[String, Int]

  private def add(key: String, n: Int = 1): Unit = counts(key) = counts.getOrElse(key, 0) + n

  private def await[A](future: scala.concurrent.Future[A]): A = Await.result(future, Duration.Inf)

  private val Wps = "http://schemas.microsoft.com/office/word/2010/wordprocessingShape"
  private val Wpg = "http://schemas.microsoft.com/office/word/2010/wordprocessingGroup"
  private val Wpc = "http://schemas.microsoft.com/office/word/2010/wordprocessingCanvas"
  private val C   = "http://schemas.openxmlformats.org/drawingml/2006/chart"
  private val Dgm = "http://schemas.openxmlformats.org/drawingml/2006/diagram"

  private def uriName(uri: String): String = uri match
    case Wml.Pic => "pic"
    case C       => "chart"
    case Dgm     => "diagram"
    case Wps     => "wps"
    case Wpg     => "wpg"
    case Wpc     => "wpc"
    case other   =>
      val slash = other.lastIndexOf('/')
      "other " + (if slash >= 0 then other.substring(slash + 1) else other)

  /** One file: its keys, each counted once per file in [[files]]. */
  private def census(bytes: Array[Byte]): Set[String] =
    val seen                          = mutable.HashSet.empty[String]
    def once(key: String, n: Int = 1) =
      add(key, n)
      seen += key
    val step = for
      pkg  <- OpcPackage.open(bytes)
      main <- pkg.mainDocument
      rels <- pkg.relationships(Some(main))
      doc  <- pkg.readXml(main)
    yield (pkg, rels, doc)
    await(step.run) match
      case Left(error)             => once(s"refused ${error.kind}")
      case Right((pkg, rels, doc)) =>
        val byId                                     = rels.map(r => r.id -> r).toMap
        def target(id: String, prefix: String): Unit =
          byId.get(id) match
            case None                  => once(s"$prefix id missing")
            case Some(r) if r.external => once(s"$prefix external")
            case Some(r)               =>
              r.target.toOption match
                case None       => once(s"$prefix target odd")
                case Some(part) =>
                  if !pkg.contains(part) then once(s"$prefix part missing")
                  else once(s"$prefix type ${pkg.contentType(part).getOrElse("none")}")
        def drawing(d: XElem, where: String): Unit =
          once(s"$where drawing")
          d.elements.foreach { frame =>
            val kind = frame.name.local
            once(s"$where drawing $kind")
            frame.child(XName(Wml.WP, "docPr")).foreach { docPr =>
              if docPr.attr(XName("", "descr")).exists(_.nonEmpty) then
                once(s"$where drawing $kind descr")
              if docPr.attr(XName("", "title")).exists(_.nonEmpty) then
                once(s"$where drawing $kind title")
              if docPr.attr(XName("", "hidden")).exists(v => v == "1" || v == "true") then
                once(s"$where drawing $kind hidden")
              if docPr.child(XName(Wml.A, "hlinkClick")).isDefined then
                once(s"$where drawing $kind hlinkClick")
            }
            if frame.child(XName(Wml.WP, "extent")).isEmpty then
              once(s"$where drawing $kind no extent")
            frame.child(XName(Wml.WP, "effectExtent")).foreach { e =>
              if e.attributes.exists(_.value != "0") then once(s"$where drawing $kind effectExtent")
            }
            if kind == "anchor" then
              frame.elements
                .map(_.name.local)
                .filter(_.startsWith("wrap"))
                .foreach(w => once(s"$where drawing anchor $w"))
              if frame.attr(XName("", "behindDoc")).exists(v => v == "1" || v == "true") then
                once(s"$where drawing anchor behindDoc")
            val data = frame
              .child(XName(Wml.A, "graphic"))
              .flatMap(_.child(XName(Wml.A, "graphicData")))
            data match
              case None    => once(s"$where drawing $kind no graphicData")
              case Some(g) =>
                val uri = uriName(g.attr(XName("", "uri")).getOrElse(""))
                once(s"$where drawing $kind $uri")
                if uri == "pic" then
                  g.child(XName(Wml.Pic, "pic")).foreach { pic =>
                    val fill = pic.child(XName(Wml.Pic, "blipFill"))
                    val blip = fill.flatMap(_.child(XName(Wml.A, "blip")))
                    blip match
                      case None    => once(s"$where pic no blip")
                      case Some(b) =>
                        b.attr(Wml.r("embed")) match
                          case Some(id) => target(id, s"$where pic embed")
                          case None     => once(s"$where pic no embed")
                        if b.attr(Wml.r("link")).isDefined then once(s"$where pic link")
                        b.child(XName(Wml.A, "extLst")).foreach { ext =>
                          ext.elements.flatMap(_.elements).foreach { e =>
                            once(s"$where pic blip ext ${e.name.local}")
                          }
                        }
                        b.elements
                          .filterNot(_.name.local == "extLst")
                          .foreach(e => once(s"$where pic blip effect ${e.name.local}"))
                    fill.foreach { f =>
                      f.child(XName(Wml.A, "srcRect")).foreach { rect =>
                        if rect.attributes.exists(_.value != "0") then once(s"$where pic crop")
                      }
                      if f.child(XName(Wml.A, "tile")).isDefined then once(s"$where pic tile")
                    }
                    pic.child(XName(Wml.Pic, "spPr")).foreach { sp =>
                      sp.child(XName(Wml.A, "xfrm")).foreach { x =>
                        if x.attr(XName("", "rot")).exists(_ != "0") then once(s"$where pic rot")
                        if x.attr(XName("", "flipH")).exists(v => v == "1" || v == "true") then
                          once(s"$where pic flipH")
                        if x.attr(XName("", "flipV")).exists(v => v == "1" || v == "true") then
                          once(s"$where pic flipV")
                      }
                      sp.child(XName(Wml.A, "prstGeom"))
                        .flatMap(_.attr(XName("", "prst")))
                        .filter(_ != "rect")
                        .foreach(p => once(s"$where pic geometry $p"))
                      if sp.child(XName(Wml.A, "ln")).isDefined then once(s"$where pic line")
                      if sp.child(XName(Wml.A, "effectLst")).exists(_.elements.nonEmpty) then
                        once(s"$where pic effects")
                    }
                  }
                else if uri == "wps" then
                  if g.descendants.exists(_.name == XName(Wps, "txbx")) then
                    once(s"$where wps textbox")
          }
        def pict(p: XElem, where: String, tag: String): Unit =
          once(s"$where $tag")
          val images = p.descendants.filter(_.name == XName(Wml.V, "imagedata")).toVector
          if images.nonEmpty then once(s"$where $tag imagedata")
          images.foreach { i =>
            i.attr(Wml.r("id")) match
              case Some(id) => target(id, s"$where $tag imagedata")
              case None     =>
                if i.attr(XName(Wml.O, "relid")).isDefined then once(s"$where $tag imagedata relid")
                else once(s"$where $tag imagedata no id")
          }
          if p.descendants.exists(_.name == XName(Wml.V, "textbox")) then
            once(s"$where $tag textbox")
          p.elements.foreach(e => once(s"$where $tag child ${e.name.local}"))
          p.descendants
            .filter(_.name == XName(Wml.O, "OLEObject"))
            .foreach { o =>
              once(s"$where $tag OLEObject ${o.attr(XName("", "Type")).getOrElse("none")}")
              o.attr(XName("", "ProgID"))
                .map(_.takeWhile(_ != '.'))
                .foreach(id => once(s"$where $tag ProgID $id"))
            }
        def content(e: XElem, where: String): Unit =
          e.name match
            case XName(Wml.W, "drawing")           => drawing(e, where)
            case XName(Wml.W, "pict")              => pict(e, where, "pict")
            case XName(Wml.W, "object")            => pict(e, where, "object")
            case XName(Wml.Mc, "AlternateContent") => alternate(e, where)
            case XName(Wml.M, local)               => once(s"$where math $local")
            case _                                 => ()
        def alternate(a: XElem, where: String): Unit =
          once(s"$where AlternateContent")
          val choices = a.childrenNamed(XName(Wml.Mc, "Choice"))
          once(s"$where AlternateContent choices ${choices.length}")
          choices.foreach { c =>
            once(s"AlternateContent Requires ${c.attr(XName("", "Requires")).getOrElse("none")}")
            c.elements.foreach(e => once(s"AlternateContent choice ${e.name.local}"))
            c.elements.foreach(content(_, "choice"))
          }
          a.child(XName(Wml.Mc, "Fallback")) match
            case None    => once(s"$where AlternateContent no fallback")
            case Some(f) =>
              f.elements.foreach(e => once(s"AlternateContent fallback ${e.name.local}"))
              f.elements.foreach(content(_, "fallback"))
        val ids = doc.descendants
          .filter(_.name == XName(Wml.WP, "docPr"))
          .map(_.attr(XName("", "id")))
          .toVector
        if ids.exists(_.forall(id => id.isEmpty || !id.forall(_.isDigit))) then once("docPr id odd")
        if ids.flatten.distinct.length < ids.flatten.length then
          once("docPr id repeated", ids.flatten.length - ids.flatten.distinct.length)
        // Runs and what stands beside the runs, in the main part.
        doc.descendants.foreach { e =>
          e.name match
            case XName(Wml.W, "r") =>
              val inner = e.elements.filter(c =>
                c.name == Wml.w("drawing") || c.name == Wml.w("pict") ||
                  c.name == Wml.w("object") || c.name == XName(Wml.Mc, "AlternateContent")
              )
              inner.foreach(content(_, "run"))
              if inner.nonEmpty && e.elements.exists(c => c.name == Wml.w("t")) then
                once("run with drawing and text")
              if inner.length > 1 then once("run with several drawings")
            case XName(Wml.W, "p") =>
              e.elements
                .filter(_.name == XName(Wml.Mc, "AlternateContent"))
                .foreach(alternate(_, "paragraph"))
              e.elements
                .filter(c => c.name.namespace == Wml.M)
                .foreach(c => once(s"paragraph math ${c.name.local}"))
            case XName(Wml.W, "body") | XName(Wml.W, "tc") | XName(Wml.W, "sdtContent") =>
              e.elements
                .filter(_.name == XName(Wml.Mc, "AlternateContent"))
                .foreach(alternate(_, "block"))
            case _ => ()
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
