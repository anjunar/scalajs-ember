package ember.editor.docx

import ember.editor.core.*
import ember.editor.format.*

import scala.collection.mutable

/** The numbering part: `w:abstractNum` and `w:num` to Ember's numbering definitions, the `w:numPr`
  * of paragraphs and styles to the `Numbering` property, and back (docs/WORD-LEVEL-PLAN.md, 5.4,
  * DX2 step 2, D-WL145 to D-WL150).
  *
  * An abstract definition is a definition of Ember keyed by its number ("3"). An instance that
  * overrides a level with a `w:lvl` is a definition of its own ("n7", M.9). An instance that
  * overrides start values only names the definition of its abstract one, and the first paragraph
  * that uses it at such a level starts the counter again there ([[NumberingRestart]]).
  *
  * The part is kept whole, as the style part is, and the export writes the definitions into the
  * elements it had: an instance keeps its number, because headers, footers and notes, which Ember
  * keeps as they are, name instances too. A paragraph keeps the instance it named where that still
  * says what the paragraph's properties say; where it is the one the export would choose anyway,
  * the carrier leaves it out (F-DX1-4).
  */
private[docx] object DocxNumbering:

  private def w(local: String): XName = Wml.w(local)

  private def value(element: XElem): Option[String] = element.attr(w("val"))

  private def number(element: XElem, attribute: String): Option[Int] =
    element.attr(w(attribute)).flatMap(Values.int)

  private def isLevel(level: Int): Boolean = level >= 0 && level <= 8

  /** The key of the definition of an abstract definition. */
  def abstractKey(id: Int): NumberingId = NumberingId(id.toString)

  /** The key of the definition of an instance with level overrides. */
  def instanceKey(id: Int): NumberingId = NumberingId(s"n$id")

  private val instanceKeyText = "n([0-9]+)".r
  private val digits          = "([0-9]+)".r

  // -------------------------------------------------------------------------------------------
  // Instances
  // -------------------------------------------------------------------------------------------

  /** A `w:num`: its number, its abstract definition, the start values it overrides and the levels
    * it replaces with a `w:lvl`, each by level.
    */
  final case class Instance(
      id: Int,
      element: XElem,
      abstractId: Option[Int],
      starts: Map[Int, Int],
      levels: Map[Int, XElem]
  ):
    /** Whether it overrides anything: no instance a paragraph names by default. */
    def overrides: Boolean = element.child(w("lvlOverride")).isDefined

  /** The levels of an abstract definition or of an override by level, 0 to 8: the first of each. */
  private def levelsOf(holder: XElem): Map[Int, XElem] =
    holder
      .childrenNamed(w("lvl"))
      .flatMap(lvl => number(lvl, "ilvl").filter(isLevel).map(_ -> lvl))
      .distinctBy(_._1)
      .toMap

  private def instanceOf(num: XElem, id: Int): Instance =
    val overrides = num
      .childrenNamed(w("lvlOverride"))
      .flatMap(element => number(element, "ilvl").filter(isLevel).map(_ -> element))
      .distinctBy(_._1)
    Instance(
      id,
      num,
      num.child(w("abstractNumId")).flatMap(value).flatMap(Values.int),
      overrides.flatMap { (level, element) =>
        element
          .child(w("startOverride"))
          .flatMap(value)
          .flatMap(Values.int)
          .filter(_ >= 0)
          .map(level -> _)
      }.toMap,
      overrides.flatMap((level, element) => element.child(w("lvl")).map(level -> _)).toMap
    )

  /** What a numbering part says of its definitions and instances. The same whether it is read from
    * the file or from the part an export wrote, so that the import and the export agree on which
    * instance names which definition.
    */
  final class Instances(root: Option[XElem]):

    private val children = root.toVector.flatMap(_.elements)

    /** The first abstract definition of each number, in the part's order. */
    val abstracts: Vector[(Int, XElem)] = children
      .filter(_.name == w("abstractNum"))
      .flatMap(element => number(element, "abstractNumId").map(_ -> element))
      .distinctBy(_._1)

    private val abstractById = abstracts.toMap

    /** The first instance of each number, in the part's order. */
    val nums: Vector[Instance] = children
      .filter(_.name == w("num"))
      .flatMap(element => number(element, "numId").map(id => instanceOf(element, id)))
      .distinctBy(_.id)

    private val numById = nums.map(num => num.id -> num).toMap

    /** The abstract definition whose levels an abstract one takes: through `w:numStyleLink` the one
      * whose `w:styleLink` names the same style (17.9.21), otherwise itself.
      */
    val target: Map[Int, Int] = abstracts.map { (id, element) =>
      val linked = element.child(w("numStyleLink")).flatMap(value).flatMap { link =>
        abstracts.collectFirst {
          case (other, holder)
              if other != id && holder.child(w("numStyleLink")).isEmpty &&
                holder.child(w("styleLink")).flatMap(value).contains(link) =>
            other
        }
      }
      id -> linked.getOrElse(id)
    }.toMap

    /** The abstract definitions that are definitions of Ember: their own, with levels. */
    val mapped: Set[Int] = abstracts.collect {
      case (id, element) if target(id) == id && levelsOf(element).nonEmpty => id
    }.toSet

    def abstractElement(id: Int): Option[XElem] = abstractById.get(id)

    def instance(id: Int): Option[Instance] = numById.get(id)

    /** The definition an instance names. */
    def definitionOf(id: Int): Option[NumberingId] =
      numById.get(id).flatMap { num =>
        num.abstractId.flatMap(target.get).filter(mapped).map { found =>
          if num.levels.nonEmpty then instanceKey(num.id) else abstractKey(found)
        }
      }

    /** The abstract definition whose levels an instance's definition starts from. */
    def abstractOf(id: Int): Option[Int] =
      numById.get(id).flatMap(_.abstractId).flatMap(target.get).filter(mapped)

    private val bases: Map[NumberingId, Int] =
      val plain = nums.filterNot(_.overrides).flatMap(num => definitionOf(num.id).map(_ -> num.id))
      val own   = nums
        .filter(_.levels.nonEmpty)
        .flatMap(num => definitionOf(num.id).filter(_ == instanceKey(num.id)).map(_ -> num.id))
      (plain.reverse ++ own).toMap

    /** The instance a definition's paragraphs name where nothing else is said: the first that
      * overrides nothing, or the instance a definition of an instance is.
      */
    def base(definition: NumberingId): Option[Int] = bases.get(definition)

    /** The highest numbers in use. */
    def maxAbstract: Int = (0 +: abstracts.map(_._1)).max
    def maxNum: Int      = (0 +: nums.map(_.id)).max

  // -------------------------------------------------------------------------------------------
  // `w:numPr`
  // -------------------------------------------------------------------------------------------

  private def numIdOf(numPr: XElem): Option[Int] =
    numPr.child(w("numId")).flatMap(value).flatMap(Values.int)

  /** The level a `w:numPr` names: `Some(None)` where it names none, `None` where it names one that
    * is no level 0 to 8.
    */
  private def ilvlOf(numPr: XElem): Option[Option[Int]] =
    numPr.child(w("ilvl")) match
      case None          => Some(None)
      case Some(element) => value(element).flatMap(Values.int).filter(isLevel).map(Some(_))

  /** What a paragraph's `w:numPr` says, with the instance it names. */
  private def paragraphValue(
      numPr: XElem,
      instances: Instances
  ): Option[(Numbering, Option[Int])] =
    (numIdOf(numPr), ilvlOf(numPr)) match
      case (Some(0), _)            => Some(Numbering.Unnumbered -> None)
      case (Some(id), Some(level)) =>
        instances
          .definitionOf(id)
          .map(definition => Numbering.Numbered(definition, level.getOrElse(0)) -> Some(id))
      case _ => None

  /** The level of a definition that names a style (NUM-10). */
  private def linkedLevel(
      definition: Option[NumberingDefinitionNode],
      style: StyleId
  ): Option[Int] =
    definition.map(_.levels.indexWhere(_.linkedStyle.contains(style))).filter(_ >= 0)

  /** What a style's `w:numPr` says: the level is the one of the definition that names the style,
    * otherwise the one written (NUM-10).
    */
  private def styleValue(
      numPr: XElem,
      style: StyleId,
      instances: Instances,
      definitions: NumberingId => Option[NumberingDefinitionNode]
  ): Option[Numbering] =
    numIdOf(numPr) match
      case Some(0)  => Some(Numbering.Unnumbered)
      case Some(id) =>
        instances.definitionOf(id).map { definition =>
          val level = linkedLevel(definitions(definition), style)
            .orElse(ilvlOf(numPr).flatten)
            .getOrElse(0)
          Numbering.Numbered(definition, level)
        }
      case None => None

  /** The `w:numPr` of a level and an instance, as Word writes it. */
  def element(level: Int, num: Int): XElem =
    XElem(
      w("numPr"),
      children = Vector(
        Field.element("ilvl", "val"  -> level.toString),
        Field.element("numId", "val" -> num.toString)
      )
    )

  /** "Not numbered": `numId` 0 (17.9.18). */
  val off: XElem = element(0, 0)

  // -------------------------------------------------------------------------------------------
  // Levels
  // -------------------------------------------------------------------------------------------

  private val formats: Vector[(String, NumberFormat)] = Vector(
    "decimal"     -> NumberFormat.Decimal,
    "decimalZero" -> NumberFormat.DecimalZero,
    "lowerLetter" -> NumberFormat.LowerLetter,
    "upperLetter" -> NumberFormat.UpperLetter,
    "lowerRoman"  -> NumberFormat.LowerRoman,
    "upperRoman"  -> NumberFormat.UpperRoman,
    "bullet"      -> NumberFormat.Bullet,
    "none"        -> NumberFormat.NoNumber
  )

  private val formatOfName = formats.toMap
  private val nameOfFormat = formats.map(_.swap).toMap

  private val suffixes: Vector[(String, LevelSuffix)] = Vector(
    "tab"     -> LevelSuffix.Tab,
    "space"   -> LevelSuffix.Space,
    "nothing" -> LevelSuffix.Nothing
  )

  /** A level that the file leaves out between two it has: no label. */
  val filler: NumberingLevel = NumberingLevel(NumberFormat.NoNumber, "", start = 0)

  private def startOf(element: XElem): Int =
    value(element).flatMap(Values.int).filter(_ >= 0).getOrElse(0)

  private def formatOf(element: XElem): NumberFormat =
    value(element).flatMap(formatOfName.get).getOrElse(NumberFormat.Decimal)

  /** `w:lvlRestart` (17.9.10): a one-based level above, or 0 for never. The level just above is
    * Word's default; a value that names no level above is read as the default.
    */
  private def restartOf(element: XElem, index: Int): LevelRestart =
    value(element).flatMap(Values.int) match
      case Some(0) if index > 0                               => LevelRestart.Never
      case Some(above) if above >= 1 && above - 1 < index - 1 => LevelRestart.AfterLevel(above - 1)
      case _                                                  => LevelRestart.AfterHigher

  private def suffixOf(element: XElem): LevelSuffix =
    value(element).flatMap(text => suffixes.find(_._1 == text)).fold(LevelSuffix.Tab)(_._2)

  private def textOf(element: XElem): String = value(element).getOrElse("")

  private def styleOf(element: XElem, rename: String => String): Option[StyleId] =
    value(element).map(rename).flatMap(StyleId.parse)

  /** A `w:lvl` as a level of Ember. Absent elements take the standard's defaults: a start of 0
    * (17.9.25), a decimal counter, a tab behind the label (17.9.28).
    */
  private def levelOf(
      lvl: XElem,
      index: Int,
      props: Props,
      rename: String => String,
      losses: Option[DocxLoss.Report]
  ): NumberingLevel =
    def find(local: String) = lvl.child(w(local))
    losses.foreach { report =>
      find("numFmt").flatMap(value).filterNot(formatOfName.contains).foreach { name =>
        report.add(DocxLossKind.PreservedOnly, s"w:numFmt ($name)")
      }
      if find("lvlPicBulletId").isDefined then
        report.add(DocxLossKind.PreservedOnly, "w:lvlPicBulletId")
      if find("legacy").isDefined then report.add(DocxLossKind.PreservedOnly, "w:legacy")
      find("lvlJc").flatMap(value).filterNot(Set("left", "start")).foreach { jc =>
        report.add(DocxLossKind.PreservedOnly, s"w:lvlJc ($jc)")
      }
      if lvl.elements.exists(_.name == XName(Wml.Mc, "AlternateContent")) then
        report.add(DocxLossKind.PreservedOnly, "mc:AlternateContent (in a level)")
    }
    NumberingLevel(
      format = find("numFmt").fold(NumberFormat.Decimal)(formatOf),
      pattern = find("lvlText").fold("")(textOf),
      start = find("start").fold(0)(startOf),
      restart = find("lvlRestart").fold(LevelRestart.AfterHigher)(restartOf(_, index)),
      suffix = find("suff").fold(LevelSuffix.Tab)(suffixOf),
      legal = find("isLgl").exists(element => Values.onOff(value(element))),
      labelMarks = MarkSet.from(props.marks(find("rPr"))),
      block = FormatSet.from(
        props.format(find("pPr")).filterNot(_.propertyId == ParagraphStyle.propertyId)
      ),
      linkedStyle = find("pStyle").flatMap(styleOf(_, rename))
    )

  /** Levels 0 to the last the file has, a [[filler]] where it skips one. */
  private def levels(
      found: Map[Int, XElem],
      props: Props,
      rename: String => String,
      report: Int => Option[DocxLoss.Report]
  ): Vector[NumberingLevel] =
    if found.isEmpty then Vector.empty
    else
      Vector.tabulate(found.keys.max + 1) { index =>
        found.get(index).fold(filler)(levelOf(_, index, props, rename, report(index)))
      }

  // -------------------------------------------------------------------------------------------
  // Reading
  // -------------------------------------------------------------------------------------------

  /** The definitions of a numbering part, in its order: the abstract ones, then the instances with
    * level overrides; and the instances, which the paragraphs and styles read through.
    */
  final case class Read(definitions: Vector[NumberingDefinitionNode], instances: Instances)

  def read(
      root: Option[XElem],
      props: Props,
      rename: String => String,
      losses: DocxLoss.Report
  ): Read =
    val instances      = new Instances(root)
    val abstractLevels = instances.abstracts.collect {
      case (id, element) if instances.mapped(id) => id -> levelsOf(element)
    }.toMap
    val fromAbstracts = instances.abstracts.collect {
      case (id, element) if instances.mapped(id) =>
        NumberingDefinitionNode.of(
          abstractKey(id),
          levels(abstractLevels(id), props, rename, _ => Some(losses)),
          element.child(w("name")).flatMap(value).getOrElse("")
        )
    }
    val fromInstances = instances.nums.flatMap { num =>
      instances.definitionOf(num.id).filter(_ == instanceKey(num.id)).map { key =>
        val own = instances.abstractOf(num.id).flatMap(abstractLevels.get).getOrElse(Map.empty)
        NumberingDefinitionNode.of(
          key,
          levels(
            own ++ num.levels,
            props,
            rename,
            index => Option.when(num.levels.contains(index))(losses)
          ),
          ""
        )
      }
    }
    val definitions = fromAbstracts ++ fromInstances
    val byKey       = definitions.map(node => node.definition -> node).toMap
    // A start override of a deeper level also gives the value the level starts at again after a
    // level above it (17.9.27); Ember restarts it once, where the instance is first used.
    instances.nums.foreach { num =>
      instances.definitionOf(num.id).flatMap(byKey.get).foreach { definition =>
        num.starts.foreach { (level, start) =>
          if level > 0 && definition.level(level).exists(_.start != start) then
            losses.add(DocxLossKind.PreservedOnly, "w:startOverride (of a deeper level)")
        }
      }
    }
    Read(definitions, instances)

  /** The numbering of the paragraphs as the import reads them, in document order: which paragraph
    * is the first to use an instance at a level, and so starts its counter again.
    */
  final class Uses(
      instances: Instances,
      definitions: Map[NumberingId, NumberingDefinitionNode],
      losses: DocxLoss.Report
  ):
    private val tracker = new Tracker(instances)

    /** The properties a paragraph's `w:numPr` gives, and whether its extras keep the element. */
    def paragraph(numPr: XElem): (Vector[FormatProperty], Boolean) =
      paragraphValue(numPr, instances) match
        case Some((Numbering.Unnumbered, _)) =>
          (Vector(Numbering.Unnumbered), !numPr.same(off))
        case Some((numbered @ Numbering.Numbered(definition, level), Some(id))) =>
          val restart = instances
            .instance(id)
            .flatMap(_.starts.get(level))
            .filter(_ => !tracker.used(id, level))
          val chosen = if restart.isDefined then None else tracker.chosen(definition, level)
          restart.foreach(_ => tracker.current(definition) = id)
          tracker.use(id, level)
          val keep = !chosen.exists(num => numPr.same(element(level, num)))
          (Vector(numbered) ++ restart.map(NumberingRestart(_)), keep)
        case _ =>
          losses.add(DocxLossKind.PreservedOnly, "w:numPr (no definition)")
          (Vector.empty, true)

    /** The numbering a paragraph style's `w:numPr` gives. */
    def style(style: StyleId, numPr: XElem): Option[Numbering] =
      val found = styleValue(numPr, style, instances, definitions.get)
      if found.isEmpty then losses.add(DocxLossKind.PreservedOnly, "w:numPr (no definition)")
      found

  /** Which instance each paragraph names, shared by the import and the export so that both choose
    * the same: the one a definition's paragraphs name now (its last restart, otherwise its base)
    * and the levels of instances used so far.
    */
  private final class Tracker(instances: Instances):
    private val usedLevels = mutable.HashSet.empty[(Int, Int)]
    val current            = mutable.HashMap.empty[NumberingId, Int]

    def used(num: Int, level: Int): Boolean = usedLevels((num, level))
    def use(num: Int, level: Int): Unit     = usedLevels += ((num, level))

    /** Whether naming `num` at `level` would start its counter again (17.9.27). */
    def restarts(num: Int, level: Int): Boolean =
      instances.instance(num).exists(_.starts.contains(level)) && !used(num, level)

    /** The instance a paragraph of the definition names when nothing else is said: the current one
      * unless it would restart, otherwise the base.
      */
    def chosen(definition: NumberingId, level: Int): Option[Int] =
      current
        .get(definition)
        .orElse(instances.base(definition))
        .filterNot(restarts(_, level))
        .orElse(instances.base(definition))

  // -------------------------------------------------------------------------------------------
  // Writing
  // -------------------------------------------------------------------------------------------

  /** CT_Lvl: the order of a level's elements. */
  private val levelOrder: Map[String, Int] = Props.ranks(
    "start numFmt lvlRestart pStyle isLgl suff lvlText lvlPicBulletId legacy lvlJc pPr rPr"
  )

  /** CT_AbstractNum: the order of an abstract definition's elements. */
  private val abstractOrder: Map[String, Int] =
    Props.ranks("nsid multiLevelType tmpl name styleLink numStyleLink lvl")

  /** CT_Numbering: the order of the part's elements. */
  private val partOrder: Map[String, Int] =
    Props.ranks("numPicBullet abstractNum num numIdMacAtCleanup")

  /** The elements of a level Ember writes from its values. */
  private val levelOwned =
    Set("start", "numFmt", "lvlRestart", "pStyle", "isLgl", "suff", "lvlText", "pPr", "rPr")

  private def sortedElements(children: Vector[XElem], order: Map[String, Int]): Vector[XElem] =
    Props.sorted(children, order).collect { case element: XElem => element }

  /** One element of a level: the one the level had while it says the same, otherwise the value's
    * element; a new element only where the value is not what the element's absence says, or in a
    * new level for the elements every level writes.
    */
  private def aspect[V](
      original: Option[XElem],
      read: XElem => V,
      now: V,
      absent: V,
      write: V => Option[XElem],
      always: Boolean
  ): Option[XElem] =
    original match
      case Some(element) if read(element) == now => Some(element)
      case Some(_)                               => write(now)
      case None => if always || now != absent then write(now) else None

  private def own(local: String, text: String): Option[XElem] =
    Some(Field.element(local, "val" -> text))

  /** A level into the `w:lvl` the file had. */
  private def levelElement(
      level: NumberingLevel,
      index: Int,
      shell: Option[XElem],
      props: Props,
      losses: DocxLoss.Report
  ): XElem =
    val original            = shell.toVector.flatMap(_.elements)
    def find(local: String) = original.find(_.name == w(local))
    val fresh               = shell.isEmpty
    val aspects             = Vector(
      aspect(find("start"), startOf, level.start, 0, n => own("start", n.toString), fresh),
      aspect(
        find("numFmt"),
        formatOf,
        level.format,
        NumberFormat.Decimal,
        format => own("numFmt", nameOfFormat(format)),
        fresh
      ),
      aspect(
        find("lvlRestart"),
        restartOf(_, index),
        level.restart,
        LevelRestart.AfterHigher,
        (restart: LevelRestart) =>
          restart match
            case LevelRestart.Never             => own("lvlRestart", "0")
            case LevelRestart.AfterLevel(after) => own("lvlRestart", (after + 1).toString)
            case LevelRestart.AfterHigher       => None
        ,
        false
      ),
      aspect(
        find("pStyle"),
        styleOf(_, identity),
        level.linkedStyle,
        None,
        (style: Option[StyleId]) => style.flatMap(id => own("pStyle", id.value)),
        false
      ),
      aspect(
        find("isLgl"),
        element => Values.onOff(value(element)),
        level.legal,
        false,
        legal =>
          Some(if legal then Field.element("isLgl") else Field.element("isLgl", "val" -> "0")),
        false
      ),
      aspect(
        find("suff"),
        suffixOf,
        level.suffix,
        LevelSuffix.Tab,
        suffix => suffixes.find(_._2 == suffix).flatMap(found => own("suff", found._1)),
        false
      ),
      aspect(find("lvlText"), textOf, level.pattern, "", own("lvlText", _), fresh)
    ).flatten
    val (pPr, lostBlock) = props.paragraphProperties(level.block.properties, find("pPr"))
    val (rPr, lostMarks) = props.runProperties(level.labelMarks.marks, find("rPr"))
    (lostBlock ++ lostMarks).foreach(value =>
      losses.add(DocxLossKind.DroppedProperty, Exports.nameOf(value))
    )
    val kept =
      original.filterNot(child => child.name.namespace == Wml.W && levelOwned(child.name.local))
    XElem(
      w("lvl"),
      shell.fold(Vector(XAttr(w("ilvl"), index.toString)))(_.attributes),
      sortedElements(aspects ++ pPr ++ rPr ++ kept, levelOrder)
    )

  /** A definition into the `w:abstractNum` the file had. */
  private def abstractElement(
      definition: NumberingDefinitionNode,
      id: Int,
      shell: Option[XElem],
      props: Props,
      losses: DocxLoss.Report
  ): XElem =
    val original = shell.toVector.flatMap(_.elements)
    val shells   = shell.fold(Map.empty[Int, XElem])(levelsOf)
    val name     = original.find(_.name == w("name")) match
      case Some(element) if value(element).getOrElse("") == definition.name => Some(element)
      case _                                                                =>
        Option.when(definition.name.nonEmpty)(Field.element("name", "val" -> definition.name))
    val kept = original.filterNot(child =>
      child.name == w("name") ||
        (child.name == w("lvl") && number(child, "ilvl").exists(isLevel))
    )
    val written = definition.levels.zipWithIndex.map((level, index) =>
      levelElement(level, index, shells.get(index), props, losses)
    )
    XElem(
      w("abstractNum"),
      shell.fold(Vector(XAttr(w("abstractNumId"), id.toString)))(_.attributes),
      sortedElements(kept ++ name ++ written, abstractOrder)
    )

  /** The definition of an instance into the `w:num` the file had: a level override for each level
    * it overrode, and for each level that is no longer its abstract definition's.
    */
  private def instanceElement(
      definition: NumberingDefinitionNode,
      num: XElem,
      base: Option[NumberingDefinitionNode],
      startAt: Option[(Int, Int)],
      props: Props,
      losses: DocxLoss.Report
  ): XElem =
    val overrides = num
      .childrenNamed(w("lvlOverride"))
      .flatMap(element => number(element, "ilvl").filter(isLevel).map(_ -> element))
      .distinctBy(_._1)
      .toMap
    val replaced = definition.levels.indices.filter { index =>
      overrides.get(index).exists(_.child(w("lvl")).isDefined) ||
      base.flatMap(_.level(index)) != definition.level(index)
    }.toSet
    def overrideOf(index: Int, holder: Option[XElem]): XElem =
      val inner  = holder.toVector.flatMap(_.elements)
      val shell  = inner.find(_.name == w("lvl"))
      val level  = definition.level(index).map(levelElement(_, index, shell, props, losses))
      val starts = startAt.filter(_._1 == index).map { (_, start) =>
        Field.element("startOverride", "val" -> start.toString)
      }
      val rest = inner.filterNot(child =>
        child.name == w("lvl") || (starts.isDefined && child.name == w("startOverride"))
      )
      XElem(
        w("lvlOverride"),
        holder.fold(Vector(XAttr(w("ilvl"), index.toString)))(_.attributes),
        sortedElements(starts.toVector ++ rest ++ level, Props.ranks("startOverride lvl"))
      )
    val done     = mutable.HashSet.empty[Int]
    val children = num.children.flatMap {
      case element: XElem if element.name == w("lvlOverride") =>
        number(element, "ilvl").filter(isLevel) match
          case Some(index) if !done(index) && replaced(index) =>
            done += index
            Some(overrideOf(index, Some(element)))
          case Some(index) if !done(index) && startAt.exists(_._1 == index) =>
            done += index
            Some(overrideOf(index, Some(element)))
          case _ => Some(element)
      case other => Some(other)
    }
    val added =
      (replaced ++ startAt.map(_._1)).toVector.sorted.filterNot(done).map(overrideOf(_, None))
    num.copy(children = children ++ added)

  /** The export's side: the instance each paragraph and style names, and the part.
    *
    * @param definitions
    *   the document's definitions in the order of its numbering sheet
    */
  final class Writer(
      residue: Option[XElem],
      definitions: Vector[NumberingDefinitionNode],
      props: Props,
      losses: DocxLoss.Report
  ):
    private val instances    = new Instances(residue)
    private val tracker      = new Tracker(instances)
    private val byKey        = mutable.LinkedHashMap.from(definitions.map(d => d.definition -> d))
    private val needed       = mutable.LinkedHashSet.empty[NumberingId]
    private val newAbstracts = mutable.LinkedHashMap.empty[NumberingId, Int]
    private val newNums      = mutable.ArrayBuffer.empty[(Int, NumberingId, Option[(Int, Int)])]
    private val bases        = mutable.HashMap.empty[NumberingId, Int]
    private var nextAbstract =
      (instances.maxAbstract +: definitions.flatMap(d => digitsOf(d.definition))).max + 1
    private var nextNum = instances.maxNum + 1

    // The counters as Ember counts them (NumberingIndex): whether a list must say where it starts.
    private val counters = mutable.HashMap.empty[NumberingId, Array[Int]]
    private val Unset    = Int.MinValue

    private def digitsOf(key: NumberingId): Option[Int] = key.value match
      case digits(text) => text.toIntOption
      case _            => None

    /** A definition of the document, or of the template where the document lacks one it names. */
    def definition(key: NumberingId): Option[NumberingDefinitionNode] =
      byKey.get(key).orElse {
        DefaultTemplate.definitions.find(_.definition == key).map { found =>
          byKey(key) = found
          found
        }
      }

    /** Whether the file's part holds the definition: as an abstract definition or an instance. */
    private def inFile(key: NumberingId): Boolean = key.value match
      case digits(text)          => text.toIntOption.exists(instances.mapped)
      case instanceKeyText(text) =>
        text.toIntOption.exists(id => instances.definitionOf(id).contains(key))
      case _ => false

    /** The abstract definition a definition is written as. */
    private def abstractIdOf(key: NumberingId): Int = key.value match
      case digits(text) if text.toIntOption.exists(instances.mapped) => text.toInt
      case instanceKeyText(text)
          if text.toIntOption.exists(id => instances.definitionOf(id).contains(key)) =>
        instances.abstractOf(text.toInt).get
      case _ =>
        newAbstracts.getOrElseUpdate(
          key, {
            val wanted = digitsOf(key).filter(id =>
              instances.abstractElement(id).isEmpty && !newAbstracts.values.exists(_ == id)
            )
            wanted.getOrElse {
              while instances.abstractElement(nextAbstract).isDefined ||
                newAbstracts.values.exists(_ == nextAbstract)
              do nextAbstract += 1
              val id = nextAbstract
              nextAbstract += 1
              id
            }
          }
        )

    private def newNum(key: NumberingId, startAt: Option[(Int, Int)]): Int =
      val id = nextNum
      nextNum += 1
      abstractIdOf(key)
      newNums += ((id, key, startAt))
      id

    private def base(key: NumberingId): Int =
      bases.getOrElseUpdate(key, instances.base(key).getOrElse(newNum(key, None)))

    private def advance(key: NumberingId, level: Int, restartAt: Option[Int]): Unit =
      definition(key).filter(level < _.levels.length).foreach { found =>
        val values = counters.getOrElseUpdate(key, Array.fill(9)(Unset))
        values(level) = restartAt.getOrElse(
          if values(level) == Unset then found.levels(level).start else values(level) + 1
        )
        (level + 1 until 9).foreach { deeper =>
          found.levels.lift(deeper).fold(LevelRestart.AfterHigher)(_.restart) match
            case LevelRestart.AfterHigher                         => values(deeper) = Unset
            case LevelRestart.AfterLevel(after) if level <= after => values(deeper) = Unset
            case _                                                => ()
        }
      }

    /** The value the next paragraph of a definition at a level counts, as Ember counts. */
    def next(key: NumberingId, level: Int): Option[Int] =
      definition(key).flatMap(_.level(level)).map { found =>
        counters.get(key).map(_(level)).filter(_ != Unset).fold(found.start)(_ + 1)
      }

    /** Where the instance a paragraph's `w:numPr` names starts the counter of a definition's level
      * again, if naming it there would (17.9.27): the first paragraph of a list that came from such
      * a paragraph restarts through it, also where Word would count to the same value (D-WL151).
      */
    def restartNamed(key: NumberingId, level: Int, carrier: Option[XElem]): Option[Int] =
      carrier
        .flatMap(paragraphValue(_, instances))
        .collect { case (Numbering.Numbered(found, _), Some(id)) if found == key => id }
        .filter(tracker.restarts(_, level))
        .flatMap(id => instances.instance(id).flatMap(_.starts.get(level)))

    /** A paragraph that its style numbers: it counts, though it writes no `w:numPr`. */
    def counted(numbering: Numbering): Unit = numbering match
      case Numbering.Numbered(key, level) => advance(key, level, None)
      case Numbering.Unnumbered           => ()

    /** The `w:numPr` of a paragraph: its numbering, where its counter starts again, and the one it
      * had. An instance the paragraph named stays while it names the definition and does not start
      * the counter where the paragraph does not.
      */
    def paragraph(
        numbering: Option[Numbering],
        restart: Option[Int],
        carrier: Option[XElem]
    ): Option[XElem] =
      val said = carrier.flatMap(paragraphValue(_, instances))
      numbering match
        case None                       => carrier.filter(_ => said.isEmpty)
        case Some(Numbering.Unnumbered) =>
          carrier.filter(_ => said.exists(_._1 == Numbering.Unnumbered)).orElse(Some(off))
        case Some(Numbering.Numbered(key, level)) =>
          if definition(key).isEmpty then
            losses.add(DocxLossKind.BrokenReference, "a numbering definition the document lacks")
            carrier.filter(_ => said.isEmpty)
          else
            needed += key
            val named = said.collect {
              case (Numbering.Numbered(found, _), Some(id)) if found == key => id
            }
            val num = restart match
              case Some(start) =>
                val id = named
                  .filter(id =>
                    instances.instance(id).flatMap(_.starts.get(level)).contains(start) &&
                      !tracker.used(id, level)
                  )
                  .getOrElse(newNum(key, Some(level -> start)))
                tracker.current(key) = id
                id
              case None =>
                named
                  .filterNot(tracker.restarts(_, level))
                  .orElse(tracker.chosen(key, level))
                  .getOrElse(base(key))
            tracker.use(num, level)
            advance(key, level, restart)
            // The element the paragraph had stays where it says the same, also without a level
            // where the level is the first (17.9.3).
            carrier
              .filter(element =>
                numIdOf(element).contains(num) &&
                  ilvlOf(element).exists(_.getOrElse(0) == level)
              )
              .orElse(Some(element(level, num)))

    /** The `w:numPr` of a paragraph style. */
    def style(style: StyleId, numbering: Option[Numbering], carrier: Option[XElem]): Option[XElem] =
      val said = carrier.flatMap(styleValue(_, style, instances, definition))
      numbering match
        case None                       => carrier.filter(_ => said.isEmpty)
        case Some(Numbering.Unnumbered) =>
          carrier
            .filter(_ => said.contains(Numbering.Unnumbered))
            .orElse(
              Some(XElem(w("numPr"), children = Vector(Field.element("numId", "val" -> "0"))))
            )
        case Some(numbered @ Numbering.Numbered(key, level)) =>
          if definition(key).isEmpty then
            losses.add(DocxLossKind.BrokenReference, "a numbering definition the document lacks")
            carrier.filter(_ => said.isEmpty)
          else
            needed += key
            if said.contains(numbered) then carrier
            else
              val num = carrier
                .flatMap(numIdOf)
                .filter(id => instances.definitionOf(id).contains(key))
                .getOrElse(base(key))
              val linked = linkedLevel(definition(key), style).contains(level)
              val ilvl   =
                Option.unless(linked)(Field.element("ilvl", "val" -> level.toString)).toVector
              Some(
                XElem(w("numPr"), children = ilvl :+ Field.element("numId", "val" -> num.toString))
              )

    /** The numbering part: the one the file had with the definitions written into it, and the new
      * definitions and instances behind its own; `None` where neither the file nor the document has
      * one to write. A definition of the template that nothing names is left out: every import of
      * the Word profile brings it again (D-WL147).
      */
    def part(): Option[XElem] =
      val template = DefaultTemplate.definitions.map(d => d.definition -> d).toMap
      val written  = byKey.values.toVector.filter { found =>
        inFile(found.definition) || needed(found.definition) ||
        !template.get(found.definition).contains(found)
      }
      written.foreach(found => if !inFile(found.definition) then abstractIdOf(found.definition))
      val keys = written.map(_.definition).toSet
      if residue.isEmpty && newAbstracts.isEmpty && newNums.isEmpty then None
      else
        val root = residue.getOrElse(
          XElem(w("numbering"), declared = Vector("w" -> Wml.W))
        )
        val seenAbstracts = mutable.HashSet.empty[Int]
        val seenNums      = mutable.HashSet.empty[Int]
        val body          = root.children.flatMap {
          case element: XElem if element.name == w("abstractNum") =>
            number(element, "abstractNumId") match
              case Some(id) if seenAbstracts.add(id) && instances.mapped(id) =>
                byKey.get(abstractKey(id)) match
                  case Some(found) => Some(abstractElement(found, id, Some(element), props, losses))
                  case None        =>
                    losses.add(DocxLossKind.DroppedContent, "a numbering definition")
                    None
              case _ => Some(element)
          case element: XElem if element.name == w("num") =>
            number(element, "numId") match
              case Some(id) if seenNums.add(id) =>
                val key = instanceKey(id)
                byKey.get(key).filter(_ => instances.definitionOf(id).contains(key)) match
                  case Some(found) =>
                    val base = instances.abstractOf(id).flatMap(a => byKey.get(abstractKey(a)))
                    Some(instanceElement(found, element, base, None, props, losses))
                  case None => Some(element)
              case _ => Some(element)
          case other => Some(other)
        }
        val addedAbstracts = newAbstracts.toVector.flatMap { (key, id) =>
          byKey
            .get(key)
            .filter(found => keys(found.definition))
            .map(abstractElement(_, id, None, props, losses))
        }
        val addedNums = newNums.toVector.map { (id, key, startAt) =>
          val shell = XElem(
            w("num"),
            Vector(XAttr(w("numId"), id.toString)),
            Vector(Field.element("abstractNumId", "val" -> abstractIdOf(key).toString))
          )
          key.value match
            case instanceKeyText(text) if inFile(key) =>
              val own    = instances.instance(text.toInt).get.element
              val base   = instances.abstractOf(text.toInt).flatMap(a => byKey.get(abstractKey(a)))
              val copied = shell.copy(children =
                shell.children ++ own
                  .childrenNamed(w("lvlOverride"))
                  .filter(_.child(w("lvl")).isDefined)
                  .map(o =>
                    o.copy(children = o.children.filterNot {
                      case child: XElem => child.name == w("startOverride")
                      case _            => false
                    })
                  )
              )
              instanceElement(byKey(key), copied, base, startAt, props, losses)
            case _ =>
              startAt.fold(shell) { (level, start) =>
                shell.copy(children =
                  shell.children :+ XElem(
                    w("lvlOverride"),
                    Vector(XAttr(w("ilvl"), level.toString)),
                    Vector(Field.element("startOverride", "val" -> start.toString))
                  )
                )
              }
        }
        val all = body.collect { case element: XElem => element } ++ addedAbstracts ++ addedNums
        Some(root.copy(children = sortedElements(all, partOrder)))
