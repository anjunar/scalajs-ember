package ember.editor.ribbon

/** Something a key tip reaches: a tab, a control, an option of a choice. */
final case class TipTarget(id: String, label: String)

/** Names of one or two keys for the controls of a tab (docs/RIBBON-PLAN.md, 9.5): a pure function
  * of the controls in their visual order and of the tips a language fixes by hand.
  *
  * No tip is the beginning of another, so a tip fires on its last key, without a pause and without
  * Enter. A tip depends neither on the width nor on the state: it is assigned over the tab's widest
  * layout.
  */
object KeyTips:

  private val Letters = ('A' to 'Z').toVector
  private val Second  = ('1' to '9').toVector ++ Letters

  /** The keys in a label: its letters and digits in capitals, without their accents. */
  def keysOf(label: String): Vector[Char] =
    RibbonLabels
      .plain(label)
      .flatMap(letter => folded(letter))
      .filter(letter => letter.isDigit && letter < 128 || letter >= 'A' && letter <= 'Z')
      .toVector

  // The letters of the languages that ship and their neighbours; a letter of another alphabet has
  // no key on a Latin keyboard and is passed over.
  private def folded(letter: Char): String = letter.toLower match
    case 'ä' | 'á' | 'à' | 'â' | 'ã' | 'å' => "A"
    case 'ö' | 'ó' | 'ò' | 'ô' | 'õ' | 'ø' => "O"
    case 'ü' | 'ú' | 'ù' | 'û'             => "U"
    case 'é' | 'è' | 'ê' | 'ë'             => "E"
    case 'í' | 'ì' | 'î' | 'ï'             => "I"
    case 'ç'                               => "C"
    case 'ñ'                               => "N"
    case 'ß'                               => "SS"
    case other                             => other.toUpper.toString

  /** A tip for every target. A fixed tip of a target is taken as it is; a fixed tip of something
    * that is not among the targets keeps its keys free, so that a tip is the same where a module is
    * missing.
    */
  def assign(
      targets: Vector[TipTarget],
      fixed: Map[String, String] = Map.empty
  ): Map[String, String] =
    val wanted   = targets.distinctBy(_.id)
    val open     = wanted.filterNot(target => fixed.contains(target.id))
    val own      = wanted.flatMap(target => fixed.get(target.id).map(target.id -> _)).toMap
    val singles  = fixed.values.filter(_.length == 1).map(_.head).toSet
    val prefixes = fixed.values.filter(_.length > 1).map(_.head).toSet
    if open.size + singles.size <= Letters.size && prefixes.isEmpty then
      // Enough letters for a key each: the first free one of the label.
      open
        .foldLeft((own, singles)) { case ((tips, taken), target) =>
          val letter = keysOf(target.label)
            .find(key => key.isLetter && !taken(key))
            .orElse(Letters.find(!taken(_)))
            .get
          (tips + (target.id -> letter.toString), taken + letter)
        }
        ._1
    else
      // By the first free letter of the label; those that share it get a second key. A letter whose
      // second keys are all taken passes its next target on.
      def reserved(letter: Char): Set[Char] =
        fixed.values.filter(tip => tip.length == 2 && tip.head == letter).map(_.last).toSet
      val first = open.foldLeft(Vector.empty[(TipTarget, Char)]) { (known, target) =>
        def room(letter: Char): Boolean =
          !singles(letter) && known.count(_._2 == letter) + reserved(letter).size < Second.size
        val letter = keysOf(target.label)
          .find(key => key.isLetter && room(key))
          .orElse(Letters.find(room))
          .getOrElse('A')
        known :+ (target -> letter)
      }
      first.map(_._2).distinct.foldLeft(own) { (tips, letter) =>
        val members = first.filter(_._2 == letter).map(_._1)
        if members.sizeIs == 1 && !prefixes(letter) then tips + (members.head.id -> letter.toString)
        else
          members
            .foldLeft((tips, reserved(letter))) { case ((known, used), target) =>
              val keys   = keysOf(target.label)
              val rest   = keys.drop(keys.indexOf(letter) + 1)
              val second = rest.find(!used(_)).orElse(Second.find(!used(_))).getOrElse('0')
              (known + (target.id -> s"$letter$second"), used + second)
            }
            ._1
      }

  /** Whether no tip is the beginning of another, and none is there twice. */
  def isPrefixFree(tips: Iterable[String]): Boolean =
    val all = tips.toVector
    all.distinct.size == all.size &&
    !all.exists(tip => all.exists(other => other != tip && other.startsWith(tip)))

  /** The targets of a tab in their visual order: each control of the widest layouts, each option of
    * a choice drawn as buttons, and the launchers, under their group's name.
    */
  def targets(tab: ResolvedTab): Vector[TipTarget] =
    tab.groups
      .flatMap(group =>
        group.layouts.head.controls.filter(_.focusable).flatMap(targetsOf) ++
          group.launcher.map(launcher => TipTarget(launcher.id, group.name))
      )
      .distinctBy(_.id)

  /** What a control's tips name: itself, or its options. */
  def targetsOf(control: BoundControl): Vector[TipTarget] = control match
    case choice: BoundControl.Choice
        if choice.form == ChoiceForm.Segmented || choice.form == ChoiceForm.RadioLarge =>
      choice.choice.options.zipWithIndex.map((option, index) =>
        TipTarget(s"${choice.id}:$index", option.name)
      )
    case other => Vector(TipTarget(other.id, other.name))

/** Where typing key tips stands. */
enum KeyTipState:

  /** No tips are shown. */
  case Idle

  /** The tabs, the quick access items and the strip's menu show theirs. */
  case Tabs(typed: String = "")

  /** The controls of the tab show theirs. */
  case Controls(tab: String, typed: String = "")

/** What a key did while tips are shown. */
enum KeyTipStep:

  /** Nothing matches, or the first of two keys was typed: the tips of `state` are shown. */
  case Show(state: KeyTipState)

  /** The tip of something on the strip was typed: a tab, then its controls' tips are shown, or a
    * quick access item or the menu, which ends the tips.
    */
  case Strip(id: String)

  /** A control's tip was typed, which ends the tips. */
  case Fire(id: String)

  /** Escape on the first level: the tips go and the focus goes back to the document. */
  case Leave

/** The state machine of typing key tips (docs/RIBBON-PLAN.md, 9.5), without a screen: the renderers
  * show the tips of the state and hand it the keys.
  */
object KeyTipSession:

  /** A key typed with the tips `tips` shown. An unavailable control's tip does not fire. */
  def typed(
      state: KeyTipState,
      key: Char,
      tips: Map[String, String],
      available: String => Boolean = _ => true
  ): KeyTipStep =
    def step(typed: String, hit: String => KeyTipStep, show: String => KeyTipState): KeyTipStep =
      val now = typed + KeyTips.keysOf(key.toString).headOption.getOrElse(key).toString
      tips.find(_._2 == now) match
        case Some((id, _)) if available(id)            => hit(id)
        case Some(_)                                   => KeyTipStep.Show(show(""))
        case None if tips.exists(_._2.startsWith(now)) => KeyTipStep.Show(show(now))
        case None                                      => KeyTipStep.Show(show(typed))
    state match
      case KeyTipState.Idle                 => KeyTipStep.Show(KeyTipState.Idle)
      case KeyTipState.Tabs(typed)          => step(typed, KeyTipStep.Strip(_), KeyTipState.Tabs(_))
      case KeyTipState.Controls(tab, typed) =>
        step(typed, KeyTipStep.Fire(_), KeyTipState.Controls(tab, _))

  /** Escape: the typed key goes first, then the level, then the tips.
    *
    * @param strip
    *   whether the ribbon has a strip of tabs, and with it a first level to go back to. One of a
    *   single tab has its controls' tips alone, and Escape leaves from them.
    */
  def escape(state: KeyTipState, strip: Boolean = true): KeyTipStep = state match
    case KeyTipState.Idle                      => KeyTipStep.Show(KeyTipState.Idle)
    case KeyTipState.Tabs("")                  => KeyTipStep.Leave
    case KeyTipState.Tabs(_)                   => KeyTipStep.Show(KeyTipState.Tabs())
    case KeyTipState.Controls(_, "") if !strip => KeyTipStep.Leave
    case KeyTipState.Controls(_, "")           => KeyTipStep.Show(KeyTipState.Tabs())
    case KeyTipState.Controls(tab, _)          => KeyTipStep.Show(KeyTipState.Controls(tab))

  /** Whether a tip stays shown after `typed`: those that cannot follow any more go. */
  def shows(tip: String, typed: String): Boolean = tip.startsWith(typed)
