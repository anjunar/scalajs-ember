package ember.editor.docx

import ember.editor.core.*
import ember.editor.section.{Floating, TextBoxNode}

/** What the import reads of a text box it maps (docs/WORD-LEVEL-PLAN.md, 5.7.10; WL9; D-WL226): the
  * run that holds it as the file wrote it, without the text of the box, its size and where it
  * floats.
  */
private[docx] final case class TextBoxRead(
    carrier: String,
    width: Length,
    height: Length,
    floating: Option[Floating]
)

/** Word's text boxes (WL9, D-WL226): a shape of Word 2010 (`wps:wsp`) with a text box (`wps:txbx`),
  * in a `w:drawing` of its own or in the first choice of an alternative content, whose fallback is
  * the same box in VML.
  *
  * The import maps one whose text is blocks Ember maps there: no notes, no comments, no box in it,
  * no picture floating in it, no section's end, and where the review is mapped no tracked change.
  * It keeps the run that holds it in the box's [[DocxDrawing]], the text of the drawing left out
  * and the fallback as the file wrote it. The export writes that run back with the box's text in
  * the drawing, with its size and its place where they changed, and with the fallback only while
  * the size, the place and the text are the fallback's: a fallback that says something else would
  * tell a reader of VML something else, and the parts it names stay with it. A box made in Ember is
  * written as Word writes a new one: white, a thin black line, Word's inner margins.
  */
private[docx] object TextBoxes:

  val Wps = "http://schemas.microsoft.com/office/word/2010/wordprocessingShape"

  private def wps(local: String): XName = XName(Wps, local)
  private def wp(local: String): XName  = XName(Wml.WP, local)
  private def a(local: String): XName   = XName(Wml.A, local)
  private def plain(local: String)      = XName("", local)
  private val Content                   = Wml.w("txbxContent")
  private val Alternate                 = XName(Wml.Mc, "AlternateContent")

  /** What in a box's text keeps the box foreign. */
  private val foreign = Set(
    "txbxContent",
    "footnoteReference",
    "endnoteReference",
    "commentReference",
    "commentRangeStart",
    "commentRangeEnd",
    "sectPr"
  )

  /** The tracked changes, which keep it foreign where the review is mapped. */
  private val revisions = Set(
    "ins",
    "del",
    "moveFrom",
    "moveTo",
    "moveFromRangeStart",
    "moveToRangeStart",
    "rPrChange",
    "pPrChange",
    "tblPrChange",
    "trPrChange",
    "tcPrChange",
    "tblGridChange",
    "sectPrChange",
    "numberingChange",
    "cellIns",
    "cellDel",
    "cellMerge",
    "customXmlInsRangeStart",
    "customXmlDelRangeStart",
    "customXmlMoveFromRangeStart",
    "customXmlMoveToRangeStart"
  )

  /** The drawing of a run's piece that may be a text box: itself, or the only element of the first
    * choice of an alternative content where that choice requires Word 2010's shapes.
    */
  def drawingOf(element: XElem): Option[XElem] =
    if element.name == Wml.w("drawing") then Some(element)
    else if element.name == Alternate then
      element
        .childrenNamed(XmlTree.Choice)
        .headOption
        .filter(_.attr(plain("Requires")).exists(XmlTree.namespacesOf(_).contains(Wps)))
        .map(_.elements)
        .collect { case Vector(only) if only.name == Wml.w("drawing") => only }
    else None

  private def shape(drawing: XElem): Option[XElem] =
    for
      frame <- Drawings.frame(drawing)
      data  <- frame.child(a("graphic")).flatMap(_.child(a("graphicData")))
      if data.attr(plain("uri")).contains(Wps)
      shape <- data.child(wps("wsp"))
    yield shape

  private def extent(drawing: XElem): Option[(Long, Long)] =
    for
      frame  <- Drawings.frame(drawing)
      extent <- frame.child(wp("extent"))
      cx     <- extent.attr(plain("cx")).flatMap(_.trim.toLongOption)
      cy     <- extent.attr(plain("cy")).flatMap(_.trim.toLongOption)
      if cx > 0 && cy > 0 && cx <= Int.MaxValue && cy <= Int.MaxValue
    yield (cx, cy)

  /** A text box the import maps: its drawing and its text, or none. */
  def find(element: XElem, review: Boolean): Option[(XElem, XElem)] =
    for
      drawing <- drawingOf(element)
      shape   <- shape(drawing)
      content <- shape.child(wps("txbx")).flatMap(_.child(Content))
      _       <- extent(drawing)
      if !content.elements.iterator.flatMap(_.descendants).exists { found =>
        (found.name.namespace == Wml.W &&
          (foreign(found.name.local) || review && revisions(found.name.local))) ||
        found.name == wp("anchor") || found.name == XName(Wml.V, "textbox")
      }
    yield (drawing, content)

  /** What the import keeps of a text box: `run`, the run as the file wrote it with the box alone in
    * it, without the text of the box.
    */
  def read(run: XElem, drawing: XElem, fragment: XElem => String): TextBoxRead =
    val (cx, cy) = extent(drawing).get
    TextBoxRead(
      fragment(run.copy(children = run.children.map {
        case element: XElem if drawingOf(element).exists(_ eq drawing) =>
          withDrawing(element, emptied(drawing))
        case other => other
      })),
      Length.emu(cx.toInt),
      Length.emu(cy.toInt),
      Drawings.floating(drawing)
    )

  /** The tree with the text of every text box left out. */
  def emptied(element: XElem): XElem =
    if element.name == Content then element.copy(children = Vector.empty)
    else if !element.children.exists(_.isInstanceOf[XElem]) then element
    else
      element.copy(children = element.children.map {
        case child: XElem => emptied(child)
        case other        => other
      })

  // A run's piece with `drawing` in place of its drawing: itself, or its first choice's.
  private def withDrawing(element: XElem, drawing: XElem): XElem =
    if element.name == Wml.w("drawing") then drawing
    else
      val choice = element.childrenNamed(XmlTree.Choice).head
      element.copy(children = element.children.map {
        case found: XElem if found eq choice =>
          found.copy(children = found.children.map {
            case inner: XElem if inner.name == Wml.w("drawing") => drawing
            case other                                          => other
          })
        case other => other
      })

  /** The text of blocks, a line for each paragraph: what tells whether a fallback says the same. */
  private def plainText(blocks: Vector[XElem]): String =
    blocks.iterator
      .flatMap(_.descendants)
      .filter(_.name == Wml.w("p"))
      .map(_.descendants.filter(_.name == Wml.w("t")).map(_.text).mkString)
      .mkString("\n")

  /** The tree with `content` as the text of every text box. */
  private def filled(element: XElem, content: Vector[XElem]): XElem =
    if element.name == Content then element.copy(children = content)
    else if !element.children.exists(_.isInstanceOf[XElem]) then element
    else
      element.copy(children = element.children.map {
        case child: XElem => filled(child, content)
        case other        => other
      })

  private def within(element: XElem, name: XName)(change: XElem => XElem): XElem =
    element.copy(children = element.children.map {
      case child: XElem if child.name == name => change(child)
      case other                              => other
    })

  // The drawing at the box's size: its extent and its shape's.
  private def sized(drawing: XElem, box: TextBoxNode): XElem =
    def size(element: XElem): XElem =
      Drawings.set(
        Drawings.set(element, plain("cx"), box.width.toEmu.toString),
        plain("cy"),
        box.height.toEmu.toString
      )
    drawing.copy(children = drawing.children.map {
      case frame: XElem if Drawings.frame(drawing).exists(_ eq frame) =>
        within(within(frame, wp("extent"))(size), a("graphic"))(graphic =>
          within(graphic, a("graphicData"))(data =>
            within(data, wps("wsp"))(shape =>
              within(shape, wps("spPr"))(properties =>
                within(properties, a("xfrm"))(xfrm => within(xfrm, a("ext"))(size))
              )
            )
          )
        )
      case other => other
    })

  /** The run of a text box: the one the file had, or a new one, with the box's text, `content`. */
  def run(box: TextBoxNode, content: Vector[XElem], carrier: Option[XElem]): XElem =
    val text = if content.nonEmpty then content else Vector(XElem(Wml.w("p")))
    val kept = carrier.filter(_.name == Wml.w("r")).flatMap { run =>
      run.elements.find(element => drawingOf(element).exists(shape(_).isDefined)).map(run -> _)
    }
    kept match
      case Some((run, element)) =>
        val drawing = drawingOf(element).get
        val same    =
          extent(drawing).contains((box.width.toEmu.toLong, box.height.toEmu.toLong)) &&
            Drawings.floating(drawing) == box.floating
        val written =
          filled(if same then drawing else Drawings.placed(sized(drawing, box), box.floating), text)
        // The fallback as the file wrote it, while it says what the drawing says: the same size, the
        // same place, the same text. It may name parts of its own, which stay with it.
        val fallback = element.child(XName(Wml.Mc, "Fallback"))
        val keep     = same && fallback.exists { found =>
          found.descendants
            .find(_.name == Content)
            .exists(inner => plainText(inner.elements) == plainText(text))
        }
        val replaced = withDrawing(element, written) match
          case alternate if alternate.name == Alternate && !keep =>
            alternate.copy(children = alternate.children.filter {
              case found: XElem => found.name != XName(Wml.Mc, "Fallback")
              case _            => true
            })
          case other => other
        run.copy(children = run.children.map {
          case found: XElem if found eq element => replaced
          case other                            => other
        })
      case None =>
        val drawing = Drawings.placed(fresh(box, text), box.floating)
        XElem.of(Wml.w("r"))(
          XElem.of(Alternate)(
            XElem.of(XmlTree.Choice, plain("Requires") -> s"{$Wps}")(drawing)
          )
        )

  // A new text box's drawing, in the line: Word's new text box.
  private def fresh(box: TextBoxNode, content: Vector[XElem]): XElem =
    val cx                           = box.width.toEmu.toString
    val cy                           = box.height.toEmu.toString
    def ext(name: XName)             = XElem.of(name, plain("cx") -> cx, plain("cy") -> cy)()
    def colour(value: String): XElem =
      XElem.of(a("solidFill"))(XElem.of(a("srgbClr"), plain("val") -> value)())
    def zeros(name: XName, sides: String*): Vector[XAttr] =
      sides.map(side => XAttr(plain(side), "0")).toVector
    XElem.of(Wml.w("drawing"))(
      XElem(
        wp("inline"),
        zeros(wp("inline"), "distT", "distB", "distL", "distR"),
        Vector(
          ext(wp("extent")),
          XElem(wp("effectExtent"), zeros(wp("effectExtent"), "l", "t", "r", "b")),
          // The id is given by `Drawings.unique`, past every id of the part.
          XElem.of(wp("docPr"), plain("id") -> "", plain("name") -> "Text Box")(),
          XElem.of(wp("cNvGraphicFramePr"))(),
          XElem.of(a("graphic"))(
            XElem.of(a("graphicData"), plain("uri") -> Wps)(
              XElem.of(wps("wsp"))(
                XElem.of(wps("cNvSpPr"), plain("txBox") -> "1")(),
                XElem.of(wps("spPr"))(
                  XElem.of(a("xfrm"))(
                    XElem.of(a("off"), plain("x") -> "0", plain("y") -> "0")(),
                    ext(a("ext"))
                  ),
                  XElem.of(a("prstGeom"), plain("prst") -> "rect")(XElem.of(a("avLst"))()),
                  colour("FFFFFF"),
                  XElem.of(a("ln"), plain("w") -> "9525")(colour("000000"))
                ),
                XElem.of(wps("txbx"))(XElem(Content, children = content)),
                XElem.of(
                  wps("bodyPr"),
                  plain("rot")       -> "0",
                  plain("vert")      -> "horz",
                  plain("wrap")      -> "square",
                  plain("lIns")      -> "91440",
                  plain("tIns")      -> "45720",
                  plain("rIns")      -> "91440",
                  plain("bIns")      -> "45720",
                  plain("anchor")    -> "t",
                  plain("anchorCtr") -> "0"
                )(XElem.of(a("noAutofit"))())
              )
            )
          )
        )
      )
    )
